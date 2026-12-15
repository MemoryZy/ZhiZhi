package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONObject

/**
 * 用户给应用改的显示别名：自定义名称 + 内置图标。
 * 两个字段都空就是「没改」，界面回落到应用原来的名称与图标。
 */
data class AppAlias(
    val name: String = "",
    val icon: String = ""
) {
    val isEmpty: Boolean get() = name.isBlank() && icon.isBlank()
}

/** 别名按「包名@用户」存，主应用和分身可以各自起名 */
class AliasStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("zhizhi_alias", Context.MODE_PRIVATE)

    private val lock = Any()

    fun all(): Map<String, AppAlias> = synchronized(lock) {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { key ->
                    val node = obj.optJSONObject(key) ?: return@forEach
                    val alias = AppAlias(
                        name = node.optString("name"),
                        icon = node.optString("icon")
                    )
                    if (!alias.isEmpty) put(key, alias)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun get(packageName: String, userId: Int): AppAlias? = all()["$packageName@$userId"]

    fun set(packageName: String, userId: Int, alias: AppAlias) = synchronized(lock) {
        val current = all().toMutableMap()
        val key = "$packageName@$userId"
        if (alias.isEmpty) current.remove(key) else current[key] = alias
        write(current)
    }

    /** 合并导入：已有别名不覆盖，返回新增条数 */
    fun restore(aliases: Map<String, AppAlias>): Int = synchronized(lock) {
        if (aliases.isEmpty()) return 0
        val current = all().toMutableMap()
        var added = 0
        aliases.forEach { (key, alias) ->
            if (alias.isEmpty || key in current) return@forEach
            current[key] = alias
            added++
        }
        if (added > 0) write(current)
        added
    }

    private fun write(aliases: Map<String, AppAlias>) {
        val obj = JSONObject()
        aliases.forEach { (k, v) ->
            obj.put(
                k,
                JSONObject().apply {
                    put("name", v.name)
                    put("icon", v.icon)
                }
            )
        }
        prefs.edit().putString(KEY, obj.toString()).apply()
    }

    fun clear() = synchronized(lock) { prefs.edit().remove(KEY).apply() }

    private companion object {
        const val KEY = "aliases"
    }
}