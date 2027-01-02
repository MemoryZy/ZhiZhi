package cn.memoryzy.zhizhi.core

import android.content.Context
import android.content.pm.ApplicationInfo
import cn.memoryzy.zhizhi.service.ReFreezeService

/**
 * 对外接口：其他应用以 VIEW Intent 打开 zhizhi:// 开头的一次性链接即可调用冻结、解冻、
 * 启动与白名单操作。整条动作同步执行，返回一句给人看的结果，调用方提示完即结束。
 */
object SchemeHandler {

    const val SCHEME = "zhizhi"

    private const val LAUNCH_TRIES = 3
    private const val READY_TRIES = 6

    private const val ACTION_FREEZE = "freeze"
    private const val ACTION_UNFREEZE = "unfreeze"
    private const val ACTION_OPEN = "open"
    private const val ACTION_WHITELIST_ADD = "whitelist-add"
    private const val ACTION_WHITELIST_REMOVE = "whitelist-remove"
    private const val ACTION_HIDE = "hide"

    fun handle(
        context: Context,
        scheme: String?,
        host: String?,
        packageName: String?,
        userId: Int
    ): String {
        if (scheme != SCHEME) return "链接格式不正确"
        val action = host?.trim()?.lowercase().orEmpty()
        if (action.isEmpty()) return "链接格式不正确"
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return "缺少 package 参数"
        if (!ensureReady()) return "Shizuku 未就绪，请先打开知止完成授权"

        val item = itemFor(context, pkg, userId)
        return when (action) {
            ACTION_FREEZE -> freeze(context, item)
            ACTION_UNFREEZE -> unfreeze(context, item)
            ACTION_OPEN -> open(context, item)
            ACTION_WHITELIST_ADD -> whitelistAdd(context, item)
            ACTION_WHITELIST_REMOVE -> whitelistRemove(context, item)
            ACTION_HIDE -> hide(context, item)
            else -> "不支持的操作：$action"
        }
    }

    private fun freeze(context: Context, item: AppItem): String {
        if (!checkTarget(context, item)) {
            return if (WhitelistStore(context).contains(item.packageName)) {
                "${item.label} 在白名单中，不会被冻结"
            } else {
                "${item.label} 属于系统关键应用，已阻止冻结"
            }
        }
        if (!AppScanner.installedFor(item.packageName, item.userId)) {
            return "未找到 ${item.label}，请核对包名与用户 ID"
        }
        if (!Freezer.freezeIn(context, item.packageName, item.userId)) {
            return "冻结失败，请确认 Shizuku 仍在运行"
        }
        FrozenStore(context).add(item.copy(enabled = false))
        val monitor = MonitorStore(context)
        monitor.remove(item.packageName, item.userId)
        ShellDaemon.sync(context, monitor.all())
        return "已冻结 ${item.label}"
    }

    private fun unfreeze(context: Context, item: AppItem): String {
        if (!Freezer.unfreeze(item.packageName, item.userId)) {
            return "解冻失败，请确认 Shizuku 仍在运行"
        }
        FrozenStore(context).remove(item.packageName, item.userId)
        return "已解冻 ${item.label}"
    }

    private fun open(context: Context, item: AppItem): String {
        val wasFrozen = FrozenStore(context).all().any { it.key == item.key }
        val monitor = MonitorStore(context)
        // 冻结过的应用先登记保护窗再解冻，守护脚本才不会在冷启动的空档里把它冻回去
        if (wasFrozen) LaunchProtect.arm(context, monitor, item.packageName, item.userId, item.label)
        var unfrozen = false
        var launched = false
        for (attempt in 0 until LAUNCH_TRIES) {
            if (!unfrozen) unfrozen = Freezer.unfreezeForLaunch(item.packageName, item.userId)
            if (unfrozen && AppLauncher.launch(item.packageName, item.userId)) {
                launched = true
                break
            }
            runCatching { Thread.sleep(400) }
        }
        if (!launched) {
            if (wasFrozen) LaunchProtect.disarm(context, monitor, item.packageName, item.userId)
            ShellDaemon.appendLog(
                "scheme open fail ${item.packageName}: unfrozen=$unfrozen launched=$launched"
            )
            return if (unfrozen) "打开 ${item.label} 失败" else "启动失败，请确认 Shizuku 仍在运行"
        }
        // 冻结过的应用启动后要回到「临时解冻」的看守里，关闭即回冻；
        // 本来就没冻结的直接启动，不必留下守护任务。
        if (wasFrozen) {
            monitor.upsert(
                MonitorTask(
                    packageName = item.packageName,
                    userId = item.userId,
                    label = item.label,
                    protectUntil = System.currentTimeMillis() + LaunchProtect.INITIAL_MS
                )
            )
            ShellDaemon.sync(context, monitor.all())
            ReFreezeService.start(context)
            Thread { runCatching { LaunchProtect.watch(context, item.packageName, item.userId) } }
                .apply { isDaemon = true }
                .start()
        }
        return "已启动 ${item.label}"
    }

    private fun whitelistAdd(context: Context, item: AppItem): String {
        val whitelist = WhitelistStore(context)
        whitelist.add(item.packageName, item.label)

        val frozen = FrozenStore(context)
        frozen.all()
            .filter { it.packageName == item.packageName }
            .forEach { frozen.remove(it.packageName, it.userId) }
        // 白名单的应用必须真的可用：顺手把各用户的冻结状态解开
        AppScanner.users().forEach { user ->
            if (Freezer.isEnabled(item.packageName, user.id) == false) {
                Freezer.unfreeze(item.packageName, user.id)
            }
        }

        val monitor = MonitorStore(context)
        monitor.all()
            .filter { it.packageName == item.packageName }
            .forEach { monitor.remove(it.packageName, it.userId) }
        ShellDaemon.sync(context, monitor.all())
        return "已将 ${item.label} 加入白名单"
    }

    private fun whitelistRemove(context: Context, item: AppItem): String {
        WhitelistStore(context).remove(item.packageName)
        return "已将 ${item.label} 移出白名单"
    }

    /**
     * 冻结并隐藏：先确保目标处于冻结状态，再把它从列表里隐去。
     * 隐藏页只认冻结记录，所以冻结记录必须写进去，否则条目会凭空消失。
     */
    private fun hide(context: Context, item: AppItem): String {
        if (!checkTarget(context, item)) {
            return if (WhitelistStore(context).contains(item.packageName)) {
                "${item.label} 在白名单中，不会被隐藏"
            } else {
                "${item.label} 属于系统关键应用，已阻止隐藏"
            }
        }
        if (!AppScanner.installedFor(item.packageName, item.userId)) {
            return "未找到 ${item.label}，请核对包名与用户 ID"
        }
        val frozen = FrozenStore(context)
        if (frozen.all().none { it.key == item.key }) {
            if (!Freezer.freezeIn(context, item.packageName, item.userId)) {
                return "隐藏失败，请确认 Shizuku 仍在运行"
            }
            frozen.add(item.copy(enabled = false))
            val monitor = MonitorStore(context)
            monitor.remove(item.packageName, item.userId)
            ShellDaemon.sync(context, monitor.all())
        }
        HiddenStore(context).add(item.key)
        return "已隐藏 ${item.label}"
    }

    /** 白名单与系统关键应用是两个不动手的理由，先判清楚再执行 */
    private fun checkTarget(context: Context, item: AppItem): Boolean {
        if (WhitelistStore(context).contains(item.packageName)) return false
        if (AppGuard.isProtected(context, item.packageName)) return false
        return true
    }

    private fun ensureReady(): Boolean {
        if (ShizukuState.ready()) return true
        repeat(READY_TRIES) {
            runCatching { ShizukuState.refresh() }
            if (ShizukuState.ready()) return true
            runCatching { Thread.sleep(400) }
        }
        return ShizukuState.ready()
    }

    /** 接口只给包名和用户，展示用的名称、系统应用等信息就地从 PackageManager 补齐 */
    private fun itemFor(context: Context, packageName: String, userId: Int): AppItem {
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(packageName, 0) }.getOrNull()
        val label = info?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: packageName
        val isSystem = info != null &&
            (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        val hasLauncher = runCatching {
            pm.getLaunchIntentForPackage(packageName) != null
        }.getOrDefault(true)
        return AppItem(
            packageName = packageName,
            userId = userId,
            label = baseLabel(label),
            enabled = false,
            isClone = userId != 0,
            isSystem = isSystem,
            hasLauncher = hasLauncher
        )
    }
}
