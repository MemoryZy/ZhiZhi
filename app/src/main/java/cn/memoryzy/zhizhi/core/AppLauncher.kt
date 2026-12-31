package cn.memoryzy.zhizhi.core

import android.content.Context

/**
 * 以指定用户身份启动应用（分身需要 --user）。
 */
object AppLauncher {

    /** Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS，am 里按十六进制传 */
    private const val FLAG_EXCLUDE_FROM_RECENTS = "0x00800000"

    fun launch(packageName: String, userId: Int, excludeFromRecents: Boolean = false): Boolean {
        // 先在目标用户下确认包还在：分身卸载后 if 直接调 monkey/am，系统会落到主用户上，
        // 表现成「点分身的快捷方式却打开了主应用」。
        if (!AppScanner.installedFor(packageName, userId)) return false
        // 后台隐藏：隐藏应用启动时带上「不进最近任务」的标志，任务卡片从源头就不产生
        val flags = if (excludeFromRecents) " -f ${FLAG_EXCLUDE_FROM_RECENTS}" else ""
        repeat(2) { attempt ->
            val component = resolveLauncher(packageName, userId)
            if (component != null) {
                val result = ShizukuShell.exec("am start$flags --user $userId -n $component")
                val bad = result.failedWith("Error") || result.failedWith("Exception")
                if (!bad) return true
            }
            if (attempt == 0) runCatching { Thread.sleep(400) }
        }
        val monkey = ShizukuShell.exec(
            "monkey -p $packageName -c android.intent.category.LAUNCHER 1 --user $userId"
        )
        return monkey.ok && !monkey.failedWith("No activities found")
    }

    /** 隐藏应用在「后台隐藏」开启时，启动要带上不进最近任务的标志 */
    fun excludeFromRecents(context: Context, packageName: String): Boolean =
        FreezePrefs.backgroundHidden(context) && HiddenStore(context).all().any { it.startsWith("$packageName@") }

    private fun resolveLauncher(packageName: String, userId: Int): String? {
        val result = ShizukuShell.exec(
            "cmd package resolve-activity --brief --user $userId -c android.intent.category.LAUNCHER $packageName"
        )
        return result.out.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains("/") && !it.contains(" ") }
    }
}