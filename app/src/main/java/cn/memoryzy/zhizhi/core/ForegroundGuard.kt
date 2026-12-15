package cn.memoryzy.zhizhi.core

/**
 * 冻结前的安全检查：如果目标应用正处在前台，就先不冻结，避免误伤正在使用的应用。
 */
object ForegroundGuard {

    fun isForeground(packageName: String): Boolean {
        val result = ShizukuShell.exec(
            "dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity'"
        )
        if (result.out.isBlank()) return false
        return result.out.contains("$packageName/")
    }
}