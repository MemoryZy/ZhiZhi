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

    /**
     * 真正会出现在最近任务里的包名。
     *
     * 启动时带了「不进最近任务」标志的任务（后台隐藏）在转储里带着 isExcluded=true，
     * 划掉之后它仍会留在转储里。只按包名判断就会一直认为卡片还在，
     * 应用永远等不到回冻。
     */
    fun visiblePackages(): Set<String>? {
        val out = ShizukuShell.exec("dumpsys activity recents 2>/dev/null").out
        if (out.isBlank()) return null
        val excluded = excludedIds(out)

        val found = HashSet<String>()
        out.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith("Task{")) return@forEach
            val id = TASK_ID.find(line)?.groupValues?.get(1)
            if (id != null && id in excluded) return@forEach
            packagesOf(line).forEach { found += it }
        }
        return found.ifEmpty { null }
    }

    /**
     * 只有「不进最近任务」任务、没有任何可见卡片的包名。
     *
     * 这类应用本来就没有卡片可划，不能因为「最近任务里看不到」就当成已经被关掉，
     * 否则临时解冻十几秒后就会被误冻回去。判断回冻要另找依据（进程是否还在、是否前台）。
     */
    fun excludedOnlyPackages(): Set<String> {
        val out = ShizukuShell.exec("dumpsys activity recents 2>/dev/null").out
        if (out.isBlank()) return emptySet()
        val excluded = excludedIds(out)
        val onlyExcluded = HashMap<String, Boolean>()
        out.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith("Task{")) return@forEach
            val id = TASK_ID.find(line)?.groupValues?.get(1)
            val isExcluded = id != null && id in excluded
            packagesOf(line).forEach { pkg ->
                onlyExcluded[pkg] = (onlyExcluded[pkg] ?: true) && isExcluded
            }
        }
        return onlyExcluded.filterValues { it }.keys
    }

    /** 转储里被排除在最近任务之外的任务 id */
    private fun excludedIds(out: String): Set<String> {
        val excluded = HashSet<String>()
        var pending: String? = null
        out.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("* RecentTaskInfo") -> pending = null
                line.startsWith("id=") -> if (pending == null) {
                    pending = line.removePrefix("id=").substringBefore(' ').trim()
                }
                line.contains("isExcluded=true") -> {
                    pending?.let { excluded += it }
                    pending = null
                }
            }
        }
        return excluded
    }

    private fun packagesOf(taskLine: String): List<String> =
        ACTIVITY.findAll(taskLine).map { it.groupValues[1] }.toList() +
            UID_PKG.findAll(taskLine).map { it.groupValues[1] }.toList()

    /** 当前前台应用的包名；拿不到时返回 null */
    fun topPackage(): String? {
        val focus = ShizukuShell.exec(
            "dumpsys window 2>/dev/null | grep -m1 -E 'mCurrentFocus'"
        ).out
        ACTIVITY.find(focus)?.let { return it.groupValues[1] }
        val top = ShizukuShell.exec(
            "dumpsys activity activities 2>/dev/null | grep -m1 -E 'topResumedActivity'"
        ).out
        if (top.isBlank()) return null
        return ACTIVITY.find(top)?.groupValues?.get(1)
    }

    private val ACTIVITY = Regex("(?:realActivity=|cmp=)?([A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+)/")
    private val UID_PKG = Regex("A=\\d+:([A-Za-z0-9_.]+)")
    private val TASK_ID = Regex("Task\\{[0-9a-f]+ #(\\d+)")
}