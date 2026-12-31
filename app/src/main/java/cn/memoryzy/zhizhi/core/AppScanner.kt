package cn.memoryzy.zhizhi.core

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

data class UserAccount(
    val id: Int,
    val name: String
) {
    val isClone: Boolean get() = id != 0
}

data class AppItem(
    val packageName: String,
    val userId: Int,
    val label: String,
    val enabled: Boolean,
    val isClone: Boolean,
    val isSystem: Boolean,
    val hasLauncher: Boolean,
    /** 用户自定义的显示名称，空则用应用原名 */
    val aliasName: String = "",
    /** 用户选择的内置图标 key，空则用应用原图标 */
    val aliasIcon: String = ""
) {
    val key: String get() = "$packageName@$userId"

    val displayLabel: String
        get() = when {
            aliasName.isNotBlank() -> aliasName
            isClone -> "${baseLabel(label)}（分身）"
            else -> baseLabel(label)
        }
}

/**
 * 记录/任务/快捷方式里可能已经带过「（分身）」后缀，显示前统一剥掉，
 * 否则会渲染成「闲鱼（分身）（分身）」。
 */
fun baseLabel(raw: String): String {
    var out = raw.trim()
    val suffixes = listOf("（分身）", "(分身)", "· 分身", "·分身")
    var changed = true
    while (changed) {
        changed = false
        for (suffix in suffixes) {
            if (out.endsWith(suffix)) {
                out = out.removeSuffix(suffix).trim()
                changed = true
            }
        }
    }
    return out.ifBlank { raw.trim() }
}

/**
 * 枚举所有用户（含厂商应用分身的克隆用户）下已安装的应用。
 * 主用户列表同时取 PackageManager 与 pm 列表的并集，避免个别 ROM 隐藏某个条目导致应用消失。
 */
object AppScanner {

    @Volatile
    private var userCache: List<UserAccount>? = null

    @Volatile
    private var userCacheAt = 0L

    /** 用户列表短时间内不变，刷新和扫描各要一次时只跑一遍 shell */
    fun users(force: Boolean = false): List<UserAccount> {
        val now = System.currentTimeMillis()
        userCache?.let { cached -> if (!force && now - userCacheAt < 10_000L) return cached }
        val result = ShizukuShell.exec("pm list users")
        val found = Regex("UserInfo\\{(\\d+):([^:}]*)").findAll(result.out).map {
            UserAccount(it.groupValues[1].toInt(), it.groupValues[2].trim())
        }.toList()
        val value = if (found.isEmpty()) listOf(UserAccount(0, "机主")) else found
        userCache = value
        userCacheAt = now
        return value
    }

    fun scan(context: Context, includeSystem: Boolean = false): List<AppItem> {
        val pm = context.packageManager
        val self = context.packageName
        val items = ArrayList<AppItem>()

        val accounts = users()
        // 不要 GET_META_DATA：为了拿图标资源读一遍元数据，装的应用多时明显拖慢
        val installed = runCatching {
            pm.getInstalledApplications(0)
        }.getOrDefault(emptyList())
        val infoMap = HashMap<String, ApplicationInfo>(installed.size)
        installed.forEach { infoMap[it.packageName] = it }

        // 一次查询拿到所有带启动图标的包，替代逐包 queryIntentActivities 的上百次往返
        val launcherPackages = launcherPackages(pm)

        val zero = packagesFor(0, withSystem = true)
        val zeroEnabled = zero.enabled
        val zeroDisabled = zero.disabled
        val systemPackages = zero.system
        val shellReady = zeroEnabled.isNotEmpty() || zeroDisabled.isNotEmpty()

        val zeroPackages = LinkedHashSet<String>()
        zeroPackages.addAll(infoMap.keys)
        zeroPackages.addAll(zeroEnabled)
        zeroPackages.addAll(zeroDisabled)

        zeroPackages.forEach { pkg ->
            if (pkg == self) return@forEach
            val info = infoMap[pkg]
            val isSystem = info?.let { isSystemApp(it) } ?: systemPackages.contains(pkg)
            val enabled = if (shellReady) zeroEnabled.contains(pkg) else (info?.enabled ?: true)
            val hasLauncher = launcherPackages.isEmpty() || pkg in launcherPackages
            // 默认只关心用户自己安装的应用，系统应用（设置、电话、GMS 之类）不展示；
            // 侧边栏开启「显示系统应用」时按原样纳入。
            // 唯一的例外是「已经处于禁用状态」的系统应用：那可能是被本应用冻住的，
            // 必须留在列表里，否则就没有入口把它解冻回来。
            if (!includeSystem && isSystem && enabled) return@forEach
            // 系统应用里有大量没有桌面图标的内部组件（com.oplus.nas.* 之类），
            // 打开「显示系统应用」时也只列出能启动的，已禁用的仍保留以便解冻
            if (includeSystem && isSystem && enabled && !hasLauncher) return@forEach
            items.add(
                AppItem(
                    packageName = pkg,
                    userId = 0,
                    label = labelOf(pm, pkg, info),
                    enabled = enabled,
                    isClone = false,
                    isSystem = isSystem,
                    hasLauncher = hasLauncher
                )
            )
        }

        accounts.forEach { account ->
            if (account.id == 0) return@forEach
            val packs = packagesFor(account.id, withSystem = false)
            val enabledPackages = packs.enabled
            val disabledPackages = packs.disabled
            (enabledPackages + disabledPackages).forEach { pkg ->
                if (pkg == self) return@forEach
                val info = infoMap[pkg]
                val isSystem = info?.let { isSystemApp(it) } ?: systemPackages.contains(pkg)
                val hasLauncher = launcherPackages.isEmpty() || pkg in launcherPackages
                val enabled = enabledPackages.contains(pkg)
                // 分身同理：系统应用分身出来的副本（例如 Google Play 服务分身）默认也不展示
                if (!includeSystem && isSystem && enabled) return@forEach
                // 无桌面图标的系统组件同样不展示，已禁用的保留以便解冻
                if (includeSystem && isSystem && enabled && !hasLauncher) return@forEach
                items.add(
                    AppItem(
                        packageName = pkg,
                        userId = account.id,
                        label = labelOf(pm, pkg, info),
                        enabled = enabled,
                        isClone = true,
                        isSystem = isSystem,
                        hasLauncher = hasLauncher
                    )
                )
            }
        }

        // 冻结过的应用可能被 ROM 从 pm 列表中隐藏，用本地记录补回来。
        // 注意：这里绝不能因为「当前是启用状态」就删记录 —— 临时解冻期间它本来就是启用的，
        // 删了记录「已冻结」页就会丢条目。记录只由用户显式解冻来删除。
        val frozenStore = FrozenStore(context)
        val existing = items.associateBy { it.key }
        frozenStore.all().forEach { record ->
            val current = existing[record.key]
            if (current == null) {
                // 记录里的应用如果在该用户下已经不存在，就把这条记录清掉，避免留幽灵条目。
                // 注意必须按用户判断：分身被卸载后主用户里同一个包还在，只看全局会误判成「还装着」。
                if (installedFor(record.packageName, record.userId)) items.add(record.toItem())
                else frozenStore.remove(record.packageName, record.userId)
            }
        }

        // 用户改过的名称与图标：统一在这里合进去，扫描到哪里都是同一份显示
        val aliases = runCatching { AliasStore(context).all() }.getOrDefault(emptyMap())

        return items
            .map { item ->
                val alias = aliases[item.key] ?: return@map item
                item.copy(aliasName = alias.name, aliasIcon = alias.icon)
            }
            .sortedWith(
                compareBy({ !it.hasLauncher }, { it.isSystem }, { it.label.lowercase() }, { it.packageName }, { it.userId })
            )
    }

    /** 包在某个用户下是否还装着（含「已卸载但保留数据」的情况）；查询失败时按「装着」处理，宁可不删 */
    fun installedFor(packageName: String, userId: Int): Boolean {
        val result = ShizukuShell.exec("pm list packages -u --user $userId $packageName")
        if (!result.ok) return true
        return result.out.lineSequence().any { it.trim() == "package:$packageName" }
    }

    /** 某个包的显示名；查不到时退回包名本身 */
    fun labelOf(context: Context, packageName: String): String =
        labelOf(context.packageManager, packageName, null)

    private fun isSystemApp(info: ApplicationInfo): Boolean =
        (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    private fun labelOf(pm: PackageManager, packageName: String, info: ApplicationInfo?): String {
        info?.let {
            runCatching { it.loadLabel(pm).toString() }
                .getOrNull()
                ?.takeIf { label -> label.isNotBlank() }
                ?.let { label -> return label }
        }
        return runCatching {
            pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
        }.getOrNull() ?: packageName
    }

    /** 所有带启动图标的包，一次查完；查不到时返回空集，调用方按「都有图标」处理 */
    private fun launcherPackages(pm: PackageManager): Set<String> = runCatching {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_DISABLED_COMPONENTS
        ).mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
    }.getOrDefault(emptySet())

    private class Packages(
        val enabled: Set<String> = emptySet(),
        val disabled: Set<String> = emptySet(),
        val system: Set<String> = emptySet()
    )

    /**
     * 一次 shell 里把启用、禁用（以及系统）三份清单一起取回。
     * 分成三次调用要起三个 shell 进程，装的应用多时这部分比解析还慢。
     */
    private fun packagesFor(userId: Int, withSystem: Boolean): Packages {
        val command = buildString {
            append("pm list packages -e --user ").append(userId)
            append("; echo ").append(MARK_DISABLED)
            append("; pm list packages -d --user ").append(userId)
            if (withSystem) {
                append("; echo ").append(MARK_SYSTEM)
                append("; pm list packages -s --user ").append(userId)
            }
        }
        val result = ShizukuShell.exec(command)
        if (!result.ok && result.out.isBlank()) return Packages()

        val enabled = LinkedHashSet<String>()
        val disabled = LinkedHashSet<String>()
        val system = LinkedHashSet<String>()
        var mode = 0
        result.out.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line == MARK_DISABLED -> mode = 1
                line == MARK_SYSTEM -> mode = 2
                line.startsWith("package:") -> {
                    val pkg = line.removePrefix("package:")
                    if (pkg.isEmpty()) return@forEach
                    when (mode) {
                        0 -> enabled += pkg
                        1 -> disabled += pkg
                        else -> system += pkg
                    }
                }
            }
        }
        return Packages(enabled, disabled, system)
    }

    private const val MARK_DISABLED = "##x-disabled"
    private const val MARK_SYSTEM = "##x-system"
}