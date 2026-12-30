package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class MonitorTask(
    val packageName: String,
    val userId: Int,
    val label: String,
    val protectUntil: Long
) {
    val key: String get() = "$packageName@$userId"
}

/**
 * 待回冻任务，落盘到 SharedPreferences，App 进程重启后可恢复。
 */
class MonitorStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_monitor", Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): List<MonitorTask> = synchronized(lock) {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        MonitorTask(
                            packageName = obj.optString("pkg"),
                            userId = obj.optInt("uid", 0),
                            label = obj.optString("label"),
                            protectUntil = obj.optLong("protectUntil", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun upsert(task: MonitorTask) = synchronized(lock) {
        val current = all().toMutableList()
        current.removeAll { it.key == task.key }
        current += task
        save(current)
    }

    fun remove(packageName: String, userId: Int) = synchronized(lock) {
        val current = all().toMutableList()
        current.removeAll { it.packageName == packageName && it.userId == userId }
        save(current)
    }

    /**
     * 只改保护期。启动中的保护给得宽一点，等目标应用真的起来之后再收紧，
     * 免得冷启动比保护期慢时被守护当成「进程已结束」冻回去。
     */
    fun touch(packageName: String, userId: Int, protectUntil: Long) = synchronized(lock) {
        val current = all().toMutableList()
        val index = current.indexOfFirst { it.packageName == packageName && it.userId == userId }
        if (index < 0) return
        current[index] = current[index].copy(protectUntil = protectUntil)
        save(current)
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).apply() }

    fun isEmpty(): Boolean = all().isEmpty()

    private fun save(tasks: List<MonitorTask>) {
        val array = JSONArray()
        tasks.forEach { task ->
            array.put(
                JSONObject().apply {
                    put("pkg", task.packageName)
                    put("uid", task.userId)
                    put("label", task.label)
                    put("protectUntil", task.protectUntil)
                }
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "tasks"
    }
}