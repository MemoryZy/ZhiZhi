package cn.memoryzy.zhizhi.core

/**
 * 以指定用户身份启动应用（分身需要 --user）。
 */
object AppLauncher {

    private const val ATTEMPTS = 3
    private const val MONKEY_ATTEMPTS = 2
    private const val GAP_MS = 500L

    fun launch(packageName: String, userId: Int): Boolean {
        if (!installed(packageName, userId)) return false
        repeat(ATTEMPTS) { attempt ->
            val component = resolveLauncher(packageName, userId)
            if (component != null) {
                val result = ShizukuShell.exec("am start --user $userId -n $component")
                val bad = result.failedWith("Error") || result.failedWith("Exception")
                if (!bad) return true
            }
            if (attempt < ATTEMPTS - 1) sleep(GAP_MS)
        }
        repeat(MONKEY_ATTEMPTS) { attempt ->
            val monkey = ShizukuShell.exec(
                "monkey -p $packageName -c android.intent.category.LAUNCHER 1 --user $userId"
            )
            if (monkey.ok && !monkey.failedWith("No activities found")) return true
            if (attempt < MONKEY_ATTEMPTS - 1) sleep(GAP_MS)
        }
        return false
    }

    private fun installed(packageName: String, userId: Int): Boolean {
        if (AppScanner.installedFor(packageName, userId)) return true
        sleep(GAP_MS)
        return AppScanner.installedFor(packageName, userId)
    }

    private fun resolveLauncher(packageName: String, userId: Int): String? {
        val result = ShizukuShell.exec(
            "cmd package resolve-activity --brief --user $userId -c android.intent.category.LAUNCHER $packageName"
        )
        return result.out.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.contains("/") && !it.contains(" ") }
    }

    private fun sleep(millis: Long) {
        runCatching { Thread.sleep(millis) }
    }
}
