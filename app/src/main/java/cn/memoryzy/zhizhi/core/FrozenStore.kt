package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class FrozenRecord(
    val packageName: String,
    val userId: Int,
    val label: String,
    val isClone: Boolean,
    val isSystem: Boolean,
    val hasLauncher: Boolean,
    /** 知止自己动手冻结的时间戳；0 表示来源不明的老记录，自检不再据此补冻 */
    val frozenAt: Long = 0L
) {
    val key: String get() = "$packageName@$userId"

    fun toItem(): AppItem = AppItem(
        packageName = packageName,
        userId = userId,
        label = baseLabel(label),
        enabled = false,
        isClone = isClone,
        isSystem = isSystem,
        hasLauncher = hasLauncher
    )
}

/**
 * 记录被知止冻结过的应用。
 * 部分 ROM 冻结后会把这个包从 pm 列表里隐藏，靠这份记录保证它仍然出现在列表中，可以正常解冻。
 */
class FrozenStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_frozen", Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): List<FrozenRecord> = synchronized(lock) {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        FrozenRecord(
                            packageName = obj.optString("pkg"),
                            userId = obj.optInt("uid", 0),
                            label = obj.optString("label"),
                            isClone = obj.optBoolean("clone", false),
                            isSystem = obj.optBoolean("system", false),
                            hasLauncher = obj.optBoolean("launcher", true),
                            frozenAt = obj.optLong("at", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(item: AppItem) = synchronized(lock) {
        val current = all().toMutableList()
        current.removeAll { it.key == item.key }
        current += FrozenRecord(
            packageName = item.packageName,
            userId = item.userId,
            label = baseLabel(item.label),
            isClone = item.isClone,
            isSystem = item.isSystem,
            hasLauncher = item.hasLauncher,
            frozenAt = System.currentTimeMillis()
        )
        save(current)
    }

    fun add(task: MonitorTask, isSystem: Boolean = false) = synchronized(lock) {
        val current = all().toMutableList()
        current.removeAll { it.key == task.key }
        current += FrozenRecord(
            packageName = task.packageName,
            userId = task.userId,
            label = baseLabel(task.label),
            isClone = task.userId != 0,
            isSystem = isSystem,
            hasLauncher = true,
            frozenAt = System.currentTimeMillis()
        )
        save(current)
    }

    /** 合并导入：已存在的记录保持原样，只补缺，返回新增条数 */
    fun restore(records: List<FrozenRecord>): Int = synchronized(lock) {
        if (records.isEmpty()) return 0
        val current = all().toMutableList()
        val existing = current.map { it.key }.toHashSet()
        var added = 0
        records.forEach { record ->
            if (record.packageName.isBlank() || record.key in existing) return@forEach
            current += record
            existing += record.key
            added++
        }
        if (added > 0) save(current)
        added
    }

    fun remove(packageName: String, userId: Int) = synchronized(lock) {
        val current = all().toMutableList()
        current.removeAll { it.packageName == packageName && it.userId == userId }
        save(current)
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).apply() }

    private fun save(records: List<FrozenRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject().apply {
                    put("pkg", record.packageName)
                    put("uid", record.userId)
                    put("label", record.label)
                    put("clone", record.isClone)
                    put("system", record.isSystem)
                    put("launcher", record.hasLauncher)
                    put("at", record.frozenAt)
                }
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "records"
    }
}