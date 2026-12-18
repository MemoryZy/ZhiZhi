package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 白名单：命中白名单的包不允许被冻结。
 *
 * 以「包名」为键，主应用与它的分身共用同一条白名单记录 ——
 * 否则会出现「主应用加白了、分身还能冻」这种半吊子状态，反而更难理解。
 */
class WhitelistStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_whitelist", Context.MODE_PRIVATE)

    private val lock = Any()

    /** 包名 -> 显示名，按加入先后排列；设置页要靠它展示，不必再扫一遍应用列表 */
    fun all(): LinkedHashMap<String, String> = synchronized(lock) { read() }

    fun packages(): Set<String> = all().keys

    fun contains(packageName: String): Boolean = all().containsKey(packageName)

    fun add(packageName: String, label: String) = synchronized(lock) {
        val map = read()
        map[packageName] = label.ifBlank { packageName }
        write(map)
    }

    fun remove(packageName: String) = synchronized(lock) {
        val map = read()
        if (map.remove(packageName) != null) write(map)
    }

    /** 合并导入：已在白名单里的包不覆盖，新增的追加到队尾，返回新增条数 */
    fun restore(apps: Map<String, String>): Int = synchronized(lock) {
        if (apps.isEmpty()) return 0
        val map = read()
        var added = 0
        apps.forEach { (pkg, label) ->
            if (pkg.isBlank() || pkg in map) return@forEach
            map[pkg] = label.ifBlank { pkg }
            added++
        }
        if (added > 0) write(map)
        added
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).remove(LEGACY_KEY).apply() }

    private fun read(): LinkedHashMap<String, String> {
        val result = LinkedHashMap<String, String>()
        val raw = prefs.getString(KEY, null)
        if (raw != null) {
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) {
                    val node = array.optJSONObject(i) ?: continue
                    val pkg = node.optString("pkg")
                    if (pkg.isNotBlank()) result[pkg] = node.optString("label", pkg)
                }
            }
            return result
        }
        val legacy = prefs.getString(LEGACY_KEY, null) ?: return result
        runCatching {
            val obj = JSONObject(legacy)
            obj.keys().forEach { pkg ->
                result[pkg] = obj.optString(pkg, pkg)
            }
        }
        if (result.isNotEmpty()) write(result)
        prefs.edit().remove(LEGACY_KEY).apply()
        return result
    }

    private fun write(map: Map<String, String>) {
        val array = JSONArray()
        map.forEach { (pkg, label) ->
            array.put(
                JSONObject().apply {
                    put("pkg", pkg)
                    put("label", label)
                }
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "entries"
        const val LEGACY_KEY = "apps"
    }
}