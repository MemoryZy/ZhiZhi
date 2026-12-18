package cn.memoryzy.zhizhi.core

import android.content.Context

class HiddenStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_hidden", Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): Set<String> = synchronized(lock) {
        prefs.getStringSet(KEY, emptySet())?.toSet() ?: emptySet()
    }

    fun add(key: String) = synchronized(lock) {
        prefs.edit().putStringSet(KEY, all() + key).apply()
    }

    fun remove(key: String) = synchronized(lock) {
        prefs.edit().putStringSet(KEY, all() - key).apply()
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).apply() }

    private companion object {
        const val KEY = "keys"
    }
}