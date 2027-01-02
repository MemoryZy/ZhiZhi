package cn.memoryzy.zhizhi.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.memoryzy.zhizhi.core.AppCache
import cn.memoryzy.zhizhi.core.AppGuard
import cn.memoryzy.zhizhi.core.AppItem
import cn.memoryzy.zhizhi.core.AppLauncher
import cn.memoryzy.zhizhi.core.AppAlias
import cn.memoryzy.zhizhi.core.AliasStore
import cn.memoryzy.zhizhi.core.AppScanner
import cn.memoryzy.zhizhi.core.UserAccount
import cn.memoryzy.zhizhi.core.Freezer
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.FrozenAudit
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.HiddenStore
import cn.memoryzy.zhizhi.core.LaunchProtect
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.MonitorTask
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.core.ShortcutHelper
import cn.memoryzy.zhizhi.core.WhitelistStore
import cn.memoryzy.zhizhi.core.baseLabel
import cn.memoryzy.zhizhi.service.ReFreezeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    enum class Filter(val label: String) {
        ALL("全部"),
        FROZEN("已冻结")
    }

    data class UiState(
        val loading: Boolean = true,
        /** 本轮是否已经扫完一次；没扫完之前各路刷新都不算「重新加载」 */
        val scanned: Boolean = false,
        val apps: List<AppItem> = emptyList(),
        val tasks: List<MonitorTask> = emptyList(),
        val query: String = "",
        val filter: Filter = Filter.ALL,
        val busyKey: String? = null,
        val userCount: Int = 1,
        val message: String? = null,
        /** 正在下拉刷新的页面；每页独立显示刷新状态 */
        val refreshing: Filter? = null,
        /** 被「知止」自己冻结过的应用（key = 包名@用户），冻结页只认这些 */
        val frozenKeys: Set<String> = emptySet(),
        /** 白名单里的包名（主应用与分身共用），这些应用不会被冻结 */
        val whitelist: Set<String> = emptySet(),
        /** 列表里是否显示白名单应用 */
        val showWhitelist: Boolean = true,
        /** 列表里是否显示系统应用 */
        val showSystem: Boolean = false,
        val hiddenKeys: Set<String> = emptySet()
    ) {
        /** 正在临时解冻（有守护任务盯着）的应用 */
        val thawedKeys: Set<String> get() = tasks.map { it.key }.toSet()

        /** 按标签页过滤后的列表（同时受搜索词影响） */
        fun appsFor(value: Filter): List<AppItem> {
            val keyword = query.trim()
            return apps.filter { item ->
                val matchFilter = when (value) {
                    // 应用页只放「当前可用」的：被知止冻结过的（含临时解冻中）统一挪到冻结页，
                    // 两个页面不重复出现同一个应用
                    Filter.ALL -> item.key !in frozenKeys
                    // 冻结页只显示本应用冻结的；临时解冻中的也留着，只是恢复彩色并标注状态
                    Filter.FROZEN -> item.key in frozenKeys && item.key !in hiddenKeys
                }
                val matchQuery = keyword.isEmpty() ||
                    item.label.contains(keyword, ignoreCase = true) ||
                    item.aliasName.contains(keyword, ignoreCase = true) ||
                    item.packageName.contains(keyword, ignoreCase = true)
                // 关闭「显示白名单应用」时，白名单里的应用整体退出列表
                val matchWhitelist = showWhitelist || item.packageName !in whitelist
                // 关闭「显示系统应用」时系统应用整体退出；已冻结的仍留着，否则没地方解冻
                val matchSystem = showSystem || !item.isSystem || item.key in frozenKeys
                matchFilter && matchQuery && matchWhitelist && matchSystem
            }.sortedWith(
                compareBy({ it.displayLabel.lowercase() }, { it.packageName }, { it.userId })
            )
        }

        /** 与冻结页口径一致：只统计本应用冻结过的 */
        val frozenCount: Int get() = apps.count { !it.enabled && it.key in frozenKeys && it.key !in hiddenKeys }

        val hiddenApps: List<AppItem>
            get() {
                val order = hiddenKeys.withIndex().associate { it.value to it.index }
                return apps.filter { it.key in order }.sortedBy { order[it.key] }
            }
    }

    private val store = MonitorStore(application)
    private val frozenStore = FrozenStore(application)
    private val whitelistStore = WhitelistStore(application)
    private val hiddenStore = HiddenStore(application)

    private data class Snapshot(
        val users: List<UserAccount>,
        val apps: List<AppItem>,
        val frozenKeys: Set<String>,
        val whitelist: Set<String>,
        val hiddenKeys: Set<String>
    )

    private var lastAuditAt = 0L

    private companion object {
        const val LAUNCH_TRIES = 3
        const val READY_TRIES = 6
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        primeFrozen()
        refresh()
        pollTasks()
        // 自检要连跑一串 shell，等首轮扫描结束再排队，别和列表加载抢 Shizuku 通道
        viewModelScope.launch {
            delay(500)
            val deadline = System.currentTimeMillis() + 10_000
            while (state.value.refreshing != null && System.currentTimeMillis() < deadline) delay(150)
            auditOnOpen()
        }
    }

    /**
     * 冻结页只认本地冻结记录，先把它铺出来（纯读本地，不经过 Shizuku），
     * 应用页仍然等整轮扫描完成后一次性出现。
     */
    private fun primeFrozen() {
        viewModelScope.launch {
            val records = withContext(Dispatchers.IO) {
                runCatching { frozenStore.all() }.getOrDefault(emptyList())
            }
            val whitelist = withContext(Dispatchers.IO) {
                runCatching { whitelistStore.packages() }.getOrDefault(emptySet())
            }
            // 别名要在这一步就合进来，否则冻结页会先闪一下原名称和原图标
            val aliases = withContext(Dispatchers.IO) {
                runCatching { AliasStore(getApplication()).all() }.getOrDefault(emptyMap())
            }
            val hidden = withContext(Dispatchers.IO) {
                runCatching { hiddenStore.all() }.getOrElse { LinkedHashSet() }
            }
            val keys = records.mapTo(HashSet()) { it.key }
            _state.update { current ->
                current.copy(
                    apps = records.map { record ->
                        val item = record.toItem()
                        val alias = aliases[item.key] ?: return@map item
                        item.copy(aliasName = alias.name, aliasIcon = alias.icon)
                    },
                    frozenKeys = current.frozenKeys + keys,
                    whitelist = whitelist,
                    hiddenKeys = hidden,
                    showWhitelist = FreezePrefs.showWhitelist(getApplication())
                )
            }
        }
    }

    /**
     * 打开应用时异步自检：把「应该冻结、实际却没冻结且进程已停止」的应用补冻回去。
     * 15 秒内重复调用会被忽略，避免来回切前台时反复跑 shell。
     */
    fun auditOnOpen(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastAuditAt < 15_000L) return
        lastAuditAt = now
        viewModelScope.launch {
            // 先修复「只冻了分身、却把主用户里的同一个应用也禁用了」的误伤
            val repaired = withContext(Dispatchers.IO) {
                runCatching { FrozenAudit.repairMisFreeze(getApplication()) }.getOrDefault(emptyList())
            }
            val refrozen = withContext(Dispatchers.IO) {
                runCatching { FrozenAudit.audit(getApplication()) }.getOrDefault(emptyList())
            }
            if (repaired.isNotEmpty()) refresh()
            if (refrozen.isEmpty()) {
                if (repaired.isNotEmpty()) {
                    _state.update {
                        it.copy(message = "已恢复被误冻结的 ${repaired.first()}（主应用）")
                    }
                    return@launch
                }
                return@launch
            }
            val keys = refrozen.map { it.key }.toSet()
            _state.update { current ->
                current.copy(
                    apps = current.apps.map {
                        if (it.key in keys) it.copy(enabled = false) else it
                    },
                    busyKey = current.busyKey,
                    message = if (refrozen.size == 1) {
                        "${refrozen.first().label} 未处于冻结状态，已重新冻结"
                    } else {
                        "已重新冻结 ${refrozen.size} 个失效的应用"
                    }
                )
            }
        }
    }

    private fun pollTasks() {
        viewModelScope.launch {
            while (isActive) {
                val tasks = withContext(Dispatchers.IO) { store.all() }
                val previous = _state.value.tasks
                if (tasks != previous) {
                    _state.update { it.copy(tasks = tasks) }
                    // 守护刚完成回冻（任务清空）：收掉结果并刷新，让列表立刻变回冻结态
                    if (tasks.isEmpty() && previous.isNotEmpty()) refresh()
                }
                delay(700)
            }
        }
    }

    /**
     * 刷新列表。[scope] 只用来标记哪个页面触发的刷新（各自转自己的菊花），
     * 数据本身是一次完整重扫：所有用户（含分身）+ 启用/冻结状态 + 守护结果。
     */
    fun refresh(scope: Filter = Filter.ALL) {
        if (_state.value.refreshing != null) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _state.update { it.copy(loading = !it.scanned, refreshing = scope) }

            // App 可能在守护运行期间被杀掉，这里先把 shell 守护的结果收掉
            val refrozen = withContext(Dispatchers.IO) { reconcile() }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (!ShizukuState.ready()) ShizukuState.refresh()
                    val snapshot = Snapshot(
                        users = AppScanner.users(),
                        // 系统应用一并扫进来，是否展示交给 appsFor 按开关过滤，切换开关时无需重扫
                        apps = AppScanner.scan(getApplication(), includeSystem = true),
                        frozenKeys = loadFrozenKeys(),
                        whitelist = WhitelistStore(getApplication()).packages(),
                        hiddenKeys = hiddenStore.all()
                    )
                    // 顺手存一份，下次冷启动直接铺出来
                    AppCache.save(getApplication(), snapshot.apps)
                    snapshot
                }
            }

            // 下拉刷新太快会闪一下，留一点过渡时间
            val elapsed = System.currentTimeMillis() - startedAt
            if (elapsed < 350) delay(350 - elapsed)

            result.onSuccess { snapshot ->
                _state.update {
                    it.copy(
                        loading = false,
                        scanned = true,
                        refreshing = null,
                        apps = snapshot.apps,
                        frozenKeys = snapshot.frozenKeys,
                        whitelist = snapshot.whitelist,
                        hiddenKeys = snapshot.hiddenKeys,
                        showWhitelist = FreezePrefs.showWhitelist(getApplication()),
                        showSystem = FreezePrefs.showSystem(getApplication()),
                        userCount = snapshot.users.size.coerceAtLeast(1),
                        message = refrozen ?: it.message
                    )
                }
            }.onFailure { error ->
                _state.update { current ->
                    // 扫描失败（通常是 Shizuku 断了）时退回上次的快照，总比空白页强
                    val fallback = if (current.apps.isEmpty()) {
                        runCatching { AppCache.load(getApplication()) }.getOrDefault(emptyList())
                            .map { item ->
                                if (item.key in current.frozenKeys) item.copy(enabled = false) else item
                            }
                    } else {
                        current.apps
                    }
                    current.copy(
                        loading = false,
                        refreshing = null,
                        apps = fallback,
                        message = "刷新失败：${error.message ?: "未知错误"}"
                    )
                }
            }
        }
    }

    /** 读取守护进程的回冻结果，清掉已完成的任务 */
    private fun reconcile(): String? {
        val results = ShellDaemon.drain()
        if (results.isEmpty()) return null
        val tasks = store.all()
        var last: String? = null
        results.forEach { (packageName, userId, ok) ->
            val task = tasks.firstOrNull { it.packageName == packageName && it.userId == userId }
                ?: return@forEach
            if (!ok) {
                // 回冻失败时不能撤任务：撤了之后就再没人盯它，应用会一直开着
                last = "${task.label} 回冻失败"
                return@forEach
            }
            store.remove(packageName, userId)
            frozenStore.add(task)
            // 冻分身时顺手确认主用户没被连累（没有主用户记录却变成禁用 = 误伤）
            if (userId != 0 &&
                frozenStore.all().none { it.packageName == packageName && it.userId == 0 } &&
                Freezer.isEnabled(packageName, 0) == false
            ) {
                Freezer.unfreeze(packageName, 0)
            }
            last = "${task.label} 已关闭，已重新冻结"
        }
        return last
    }

    /** 冻结页的数据来源：只有这份记录里的应用才算「被知止冻结」 */
    private fun loadFrozenKeys(): Set<String> =
        runCatching { frozenStore.all().map { it.key }.toSet() }.getOrDefault(emptySet())

    fun setQuery(value: String) = _state.update { it.copy(query = value) }

    fun setFilter(value: Filter) = _state.update { it.copy(filter = value) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun toggleFreeze(item: AppItem) {
        val enable = !item.enabled
        if (!enable && item.packageName in _state.value.whitelist) {
            _state.update { it.copy(message = "${item.label} 在白名单中，不会被冻结") }
            return
        }
        if (!enable && isProtected(item.packageName)) {
            _state.update { it.copy(message = "${item.label} 属于系统关键应用，已阻止冻结") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyKey = item.key) }
            val ok = withContext(Dispatchers.IO) {
                if (enable) Freezer.unfreeze(item.packageName, item.userId)
                else Freezer.freezeIn(getApplication(), item.packageName, item.userId)
            }
            val actual = withContext(Dispatchers.IO) {
                Freezer.isEnabled(item.packageName, item.userId)
            } ?: enable

            if (!enable) {
                withContext(Dispatchers.IO) {
                    store.remove(item.packageName, item.userId)
                    if (ok) frozenStore.add(item.copy(enabled = false))
                    // 手动冻结时把守护任务一起撤掉，否则守护还会继续盯着这个包
                    ShellDaemon.sync(getApplication(), store.all())
                }
            } else if (ok) {
                withContext(Dispatchers.IO) { frozenStore.remove(item.packageName, item.userId) }
            }

            val keys = withContext(Dispatchers.IO) { loadFrozenKeys() }
            _state.update { current ->
                current.copy(
                    busyKey = null,
                    frozenKeys = keys,
                    apps = current.apps.map {
                        if (it.key == item.key) it.copy(enabled = actual) else it
                    },
                    message = when {
                        !ok -> "操作失败，请确认 Shizuku 仍在运行"
                        enable -> "已解冻 ${item.label}"
                        else -> "已冻结 ${item.label}"
                    }
                )
            }
            // 快照跟着更新，下次冷启动不会把刚改的状态显示错
            withContext(Dispatchers.IO) { AppCache.save(getApplication(), _state.value.apps) }
        }
    }

    /**
     * 是否在列表里显示白名单应用。只影响展示，不改动白名单本身。
     */
    fun setShowWhitelist(show: Boolean) {
        FreezePrefs.setShowWhitelist(getApplication(), show)
        _state.update { it.copy(showWhitelist = show) }
    }

    /**
     * 是否在列表里显示系统应用。系统应用已在扫描结果里，切换后无需重扫。
     */
    fun setShowSystem(show: Boolean) {
        FreezePrefs.setShowSystem(getApplication(), show)
        _state.update { it.copy(showSystem = show) }
    }

    /**
     * 加入 / 移出白名单。白名单按包名生效，主应用和分身一起保护。
     * 加入时顺手把既有冻结撤掉——白名单的应用必须是真的可用，否则会出现
     * 「列表标着白名单，实际却被冻着」的矛盾状态。这一步属于收尾处理，
     * 提示里只讲加入白名单本身，不提解冻。
     */
    fun toggleWhitelist(item: AppItem) {
        viewModelScope.launch {
            _state.update { it.copy(busyKey = item.key) }
            val adding = withContext(Dispatchers.IO) { !whitelistStore.contains(item.packageName) }
            withContext(Dispatchers.IO) {
                if (!adding) {
                    whitelistStore.remove(item.packageName)
                } else {
                    whitelistStore.add(item.packageName, baseLabel(item.label))
                    frozenStore.all()
                        .filter { it.packageName == item.packageName }
                        .forEach { frozenStore.remove(it.packageName, it.userId) }
                    AppScanner.users().forEach { user ->
                        if (Freezer.isEnabled(item.packageName, user.id) == false) {
                            Freezer.unfreeze(item.packageName, user.id)
                        }
                    }
                    store.all()
                        .filter { it.packageName == item.packageName }
                        .forEach { store.remove(it.packageName, it.userId) }
                    ShellDaemon.sync(getApplication(), store.all())
                }
            }
            val whitelist = withContext(Dispatchers.IO) { whitelistStore.packages() }
            _state.update { it.copy(busyKey = null, whitelist = whitelist) }
            refresh()
            _state.update {
                it.copy(
                    message = if (adding) {
                        "已将 ${baseLabel(item.label)} 加入白名单"
                    } else {
                        "已将 ${baseLabel(item.label)} 移出白名单"
                    }
                )
            }
        }
    }

    /**
     * 从白名单页面直接移出一条。白名单按包名存，页面只有包名和显示名。
     */
    fun removeWhitelist(packageName: String, label: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { whitelistStore.remove(packageName) }
            val whitelist = withContext(Dispatchers.IO) { whitelistStore.packages() }
            _state.update { it.copy(whitelist = whitelist) }
            refresh()
            _state.update { it.copy(message = "已将 $label 移出白名单") }
        }
    }

    fun hideApp(item: AppItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { hiddenStore.add(item.key) }
            _state.update { it.copy(hiddenKeys = it.hiddenKeys + item.key) }
            // 保冻清单跟着变：隐藏后守护要接手盯着它
            withContext(Dispatchers.IO) {
                runCatching { ShellDaemon.sync(getApplication(), store.all()) }
            }
        }
    }

    fun unhideApp(item: AppItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { hiddenStore.remove(item.key) }
            _state.update { it.copy(hiddenKeys = it.hiddenKeys - item.key) }
            // 保冻清单跟着变：取消隐藏后守护不该再盯着它
            withContext(Dispatchers.IO) {
                runCatching { ShellDaemon.sync(getApplication(), store.all()) }
            }
        }
    }

    fun tempOpen(item: AppItem) {
        viewModelScope.launch {
            _state.update { it.copy(busyKey = item.key) }
            var error: String? = null
            var thawed = false
            withContext(Dispatchers.IO) {
                if (!readyWithRetry()) {
                    error = "Shizuku 未连接，请先启动 Shizuku"
                    ShellDaemon.appendLog("temp-open fail ${item.packageName}: shizuku 未连接")
                    return@withContext
                }
                val app = getApplication<android.app.Application>()
                LaunchProtect.arm(app, store, item.packageName, item.userId, item.displayLabel)
                var unfrozen = false
                var launched = false
                for (attempt in 0 until LAUNCH_TRIES) {
                    if (!unfrozen) {
                        unfrozen = Freezer.unfreezeForLaunch(item.packageName, item.userId)
                    }
                    if (unfrozen && AppLauncher.launch(item.packageName, item.userId)) {
                        launched = true
                        break
                    }
                    runCatching { Thread.sleep(400) }
                }
                if (!launched) {
                    LaunchProtect.disarm(app, store, item.packageName, item.userId)
                    error = if (unfrozen) "已解冻，但未能打开" else "解冻未完成，请重试"
                    ShellDaemon.appendLog(
                        "temp-open fail ${item.packageName}: unfrozen=$unfrozen launched=$launched"
                    )
                    return@withContext
                }
                thawed = true
                store.upsert(
                    MonitorTask(
                        packageName = item.packageName,
                        userId = item.userId,
                        label = item.displayLabel,
                        protectUntil = System.currentTimeMillis() + LaunchProtect.INITIAL_MS
                    )
                )
                ShellDaemon.sync(app, store.all())
                ReFreezeService.start(app)
                Thread { runCatching { LaunchProtect.watch(app, item.packageName, item.userId) } }
                    .apply { isDaemon = true }
                    .start()
            }
            val keys = withContext(Dispatchers.IO) { loadFrozenKeys() }
            _state.update { current ->
                current.copy(
                    busyKey = null,
                    frozenKeys = keys,
                    apps = if (thawed) current.apps.map {
                        if (it.key == item.key) it.copy(enabled = true) else it
                    } else current.apps,
                    message = error ?: "已临时解冻 ${item.displayLabel}，关闭后会自动冻结"
                )
            }
        }
    }

    /** Shizuku 连接有时在刚回到知止的瞬间还没好，给它几次重试的机会 */
    private fun readyWithRetry(): Boolean {
        if (ShizukuState.ready()) return true
        repeat(READY_TRIES) {
            ShizukuState.refresh()
            if (ShizukuState.ready()) return true
            runCatching { Thread.sleep(400) }
        }
        return ShizukuState.ready()
    }

    /** 保存自定义名称与内置图标；两个都空就是恢复原样 */
    fun setAlias(item: AppItem, name: String, iconKey: String) {
        val clean = name.trim().take(20)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    AliasStore(getApplication()).set(
                        item.packageName,
                        item.userId,
                        AppAlias(name = clean, icon = iconKey)
                    )
                }
            }
            _state.update { current ->
                current.copy(
                    apps = current.apps.map {
                        if (it.key == item.key) {
                            it.copy(aliasName = clean, aliasIcon = iconKey)
                        } else {
                            it
                        }
                    },
                    message = when {
                        clean.isEmpty() && iconKey.isEmpty() -> "已恢复原名称与图标"
                        clean.isEmpty() -> "已更换图标"
                        iconKey.isEmpty() -> "已改名为 ${clean}"
                        else -> "已改名为 ${clean}"
                    }
                )
            }
        }
    }

    fun createShortcut(item: AppItem) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                ShortcutHelper.requestPin(getApplication(), item)
            }
            val message = when (result) {
                ShortcutHelper.Result.PINNED -> "已提交快捷方式，请确认添加到桌面"
                ShortcutHelper.Result.UNSUPPORTED -> "当前桌面不支持快捷方式，请换用支持该功能的桌面"
                ShortcutHelper.Result.FAILED -> "创建快捷方式失败，请先删除桌面上的旧图标再试"
            }
            _state.update { it.copy(message = message) }
        }
    }

    /** 系统关键应用不允许冻结，避免把桌面、输入法冻结后无法操作 */
    private fun isProtected(packageName: String): Boolean =
        AppGuard.isProtected(getApplication(), packageName)

    fun freezeTask(task: MonitorTask) {
        if (task.packageName in _state.value.whitelist) {
            _state.update { it.copy(message = "${baseLabel(task.label)} 在白名单中，不会被冻结") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyKey = task.key) }
            val ok = withContext(Dispatchers.IO) {
                val result = Freezer.freezeIn(getApplication(), task.packageName, task.userId)
                if (result) {
                    store.remove(task.packageName, task.userId)
                    frozenStore.add(task)
                    ShellDaemon.sync(getApplication(), store.all())
                }
                result
            }
            val remaining = withContext(Dispatchers.IO) { store.all() }
            val keys = withContext(Dispatchers.IO) { loadFrozenKeys() }
            _state.update {
                it.copy(
                    busyKey = null,
                    tasks = remaining,
                    frozenKeys = keys,
                    apps = if (ok) it.apps.map { app ->
                        if (app.packageName == task.packageName && app.userId == task.userId) {
                            app.copy(enabled = false)
                        } else {
                            app
                        }
                    } else it.apps,
                    message = if (ok) "已冻结 ${task.label}" else "冻结失败，请确认 Shizuku 状态"
                )
            }
        }
    }
}