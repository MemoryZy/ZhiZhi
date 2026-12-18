package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONArray

class HiddenStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_hidden", Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): LinkedHashSet<String> = synchronized(lock) { LinkedHashSet(read()) }

    fun add(key: String) = synchronized(lock) {
        val list = read().toMutableList()
        if (key !in list) {
            list.add(key)
            write(list)
        }
    }

    fun remove(key: String) = synchronized(lock) {
        val list = read().toMutableList()
        if (list.remove(key)) write(list)
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).remove(LEGACY_KEY).apply() }

    private fun read(): List<String> {
        val raw = prefs.getString(KEY, null)
        if (raw != null) {
            val parsed = runCatching {
                val array = JSONArray(raw)
                buildList {
                    for (i in 0 until array.length()) {
                        val key = array.optString(i, "")
                        if (key.isNotBlank()) add(key)
                    }
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        val legacy = prefs.getStringSet(LEGACY_KEY, null) ?: return emptyList()
        val list = legacy.toList()
        write(list)
        prefs.edit().remove(LEGACY_KEY).apply()
        return list
    }

    private fun write(keys: List<String>) {
        val array = JSONArray()
        keys.forEach { array.put(it) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "order"
        const val LEGACY_KEY = "keys"
    }
}