package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 上一次扫描结果的本机快照。
 *
 * 冷启动时 pm 与 shell 都要来回跑一趟，列表得转圈等。先把上次的结果铺出来，
 * 重扫完成后再整体覆盖，视觉上就是「一进来就有」。
 */
object AppCache {

    private const val PREFS = "zhizhi_app_cache"
    private const val KEY = "items"

    fun load(context: Context): List<AppItem> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val pkg = obj.optString("pkg")
                    if (pkg.isBlank()) continue
                    add(
                        AppItem(
                            packageName = pkg,
                            userId = obj.optInt("uid", 0),
                            label = obj.optString("label").ifBlank { pkg },
                            enabled = obj.optBoolean("enabled", true),
                            isClone = obj.optBoolean("clone", false),
                            isSystem = obj.optBoolean("system", false),
                            hasLauncher = obj.optBoolean("launcher", false),
                            aliasName = obj.optString("aliasName"),
                            aliasIcon = obj.optString("aliasIcon")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, items: List<AppItem>) {
        runCatching {
            val array = JSONArray()
            items.forEach { item ->
                array.put(
                    JSONObject().apply {
                        put("pkg", item.packageName)
                        put("uid", item.userId)
                        put("label", item.label)
                        put("enabled", item.enabled)
                        put("clone", item.isClone)
                        put("system", item.isSystem)
                        put("launcher", item.hasLauncher)
                        put("aliasName", item.aliasName)
                        put("aliasIcon", item.aliasIcon)
                    }
                )
            }
            prefs(context).edit().putString(KEY, array.toString()).apply()
        }
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}