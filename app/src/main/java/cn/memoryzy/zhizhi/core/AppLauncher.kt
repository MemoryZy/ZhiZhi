package cn.memoryzy.zhizhi.core

/**
 * 以指定用户身份启动应用（分身需要 --user）。
 */
object AppLauncher {

    fun launch(packageName: String, userId: Int): Boolean {
        // 先在目标用户下确认包还在：分身卸载后 if 直接调 monkey/am，系统会落到主用户上，
        // 表现成「点分身的快捷方式却打开了主应用」。
        if (!AppScanner.installedFor(packageName, userId)) return false
        repeat(2) { attempt ->
            val component = resolveLauncher(packageName, userId)
            if (component != null) {
                val result = ShizukuShell.exec("am start --user $userId -n $component")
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

    private fun resolveLauncher(packageName: String, userId: Int): String? {
        val result = ShizukuShell.exec(
            "cmd package resolve-activity --brief --user $userId -c android.intent.category.LAUNCHER $packageName"
        )
        return result.out.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains("/") && !it.contains(" ") }
    }
}
