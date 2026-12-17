package cn.memoryzy.zhizhi.core

/**
 * 探查「最近任务」里还剩哪些应用，用来判断卡片是不是被划掉了。
 *
 * 与 guard.sh 里的 has_task 同口径，但由 App 侧直接跑一份：
 * 守护进程被 ROM 掐掉、或者 dumpsys 卡住时，由服务自己补上这一判断，
 * 免得「卡片已经划掉、进程还挂着」的应用一直等不到回冻。
 */
object RecentsProbe {

    /** 最近任务里的包名；拿不到内容时返回 null，调用方应当放弃本轮判断 */
    fun packages(): Set<String>? {
        val out = ShizukuShell.exec("dumpsys activity recents 2>/dev/null").out
        if (out.isBlank()) return null
        val found = HashSet<String>()
        out.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith("Task{")) return@forEach
            // realActivity=<包名>/<活动名>
            ACTIVITY.findAll(line).forEach { found += it.groupValues[1] }
            // A=<uid>:<包名>
            UID_PKG.findAll(line).forEach { found += it.groupValues[1] }
        }
        return found.ifEmpty { null }
    }

    /** 当前前台应用的包名；拿不到时返回 null */
    fun topPackage(): String? {
        val out = ShizukuShell.exec(
            "dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity|mResumedActivity'"
        ).out
        if (out.isBlank()) return null
        return ACTIVITY.find(out)?.groupValues?.get(1)
    }

    private val ACTIVITY = Regex("(?:realActivity=|cmp=)?([A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+)/")
    private val UID_PKG = Regex("A=\\d+:([A-Za-z0-9_.]+)")
}