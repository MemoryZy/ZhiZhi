package cn.memoryzy.zhizhi.core

import java.util.concurrent.ConcurrentHashMap

/**
 * 判断某个用户下的应用进程是否还在运行。
 * - 主用户的进程名就是包名；
 * - 分身（克隆用户）的进程名是 u<userId>_a<appId>。
 * ps 输出的进程名在部分系统上会被截断，所以再用 pidof 精确确认一次。
 */
object ProcessWatcher {

    /** Android 的 uid 分段：uid = userId * 100000 + appId */
    private const val PER_USER_RANGE = 100_000

    private val appIdCache = ConcurrentHashMap<String, Int>()
    private val uidCache = ConcurrentHashMap<String, Int>()

    /** 一次 ps 快照，可以批量判断多个应用，避免每条任务都起一次 shell */
    class Snapshot internal constructor(
        private val names: List<String>,
        val valid: Boolean
    ) {
        fun isRunning(packageName: String, userId: Int): Boolean {
            if (!valid) return true

            val appId = appIdOf(packageName, userId)
            if (names.any { matches(it, packageName, userId, appId) }) {
                return true
            }

            // 精确确认：主用户用包名，分身用 u<userId>_a<appId>
            if (userId == 0) {
                if (pidof(packageName)) return true
            } else {
                if (appId != null && pidof("u${userId}_a$appId")) return true
                if (pidof(packageName)) return true
            }
            return false
        }
    }

    fun snapshot(): Snapshot {
        val ps = ShizukuShell.exec("ps -A")
        val text = if (ps.ok && ps.out.isNotBlank()) ps.out else ShizukuShell.exec("ps").out
        if (text.isBlank()) return Snapshot(emptyList(), valid = false)

        val names = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { line ->
                val columns = line.split(WHITESPACE)
                columns.lastOrNull()?.takeIf { it.isNotEmpty() }
            }
            .filter { it != "NAME" && it != "CMD" }
            .toList()

        return Snapshot(names, valid = names.isNotEmpty())
    }

    fun isRunning(packageName: String, userId: Int): Boolean =
        snapshot().isRunning(packageName, userId)

    fun appIdOf(packageName: String, userId: Int): Int? =
        uidOf(packageName, userId)?.let { it % PER_USER_RANGE }

    /**
     * 应用在指定用户下的完整 uid（userId * 100000 + appId）。
     * 守护脚本按这个数字直接和 ps 的 UID 列比对，比按进程名推断可靠得多。
     */
    fun uidOf(packageName: String, userId: Int): Int? {
        val key = "$packageName@$userId"
        uidCache[key]?.let { return it }
        val result = ShizukuShell.exec("cmd package list packages -U --user $userId $packageName")
        val raw = Regex("uid:(\\d+)").find(result.out)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val uid = if (raw >= PER_USER_RANGE) raw else userId * PER_USER_RANGE + raw
        uidCache[key] = uid
        return uid
    }

    fun forget(packageName: String, userId: Int) {
        val key = "$packageName@$userId"
        appIdCache.remove(key)
        uidCache.remove(key)
    }

    private fun pidof(name: String): Boolean {
        val result = ShizukuShell.exec("pidof $name")
        return result.out.isNotBlank()
    }

    private fun matches(name: String, packageName: String, userId: Int, appId: Int?): Boolean {
        if (name == packageName || name.startsWith("$packageName:")) return true
        if (appId == null) return false
        val prefix = if (userId == 0) "u0_a$appId" else "u${userId}_a$appId"
        return name == prefix || name.startsWith("$prefix:")
    }

    private val WHITESPACE = Regex("\\s+")
}