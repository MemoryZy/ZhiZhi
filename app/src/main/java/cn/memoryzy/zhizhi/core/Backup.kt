package cn.memoryzy.zhizhi.core

import android.content.Context
import org.json.JSONObject

/**
 * 备份与恢复：把冻结记录、别名、白名单打包成一份 JSON。
 *
 * 只备份「知止自己的账」，不打包 APK、不打包图标位图，文件就几 KB。
 * 导入走合并而不是覆盖：已有的记录保持原样，只把缺的补上，
 * 真正的冻结状态由导入后的那次自检去落实。
 */
object Backup {

    private const val FORMAT = "zhizhi-backup"
    private const val VERSION = 1

    data class Summary(
        val frozen: Int = 0,
        val aliases: Int = 0,
        val whitelist: Int = 0
    ) {
        val total: Int get() = frozen + aliases + whitelist
    }

    /** 导出成带缩进的 JSON，方便用户自己打开看一眼 */
    fun export(context: Context): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        val frozen = org.json.JSONArray()
        FrozenStore(context).all().forEach { record ->
            frozen.put(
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
        root.put("frozen", frozen)

        val aliases = JSONObject()
        AliasStore(context).all().forEach { (key, alias) ->
            aliases.put(
                key,
                JSONObject().apply {
                    put("name", alias.name)
                    put("icon", alias.icon)
                }
            )
        }
        root.put("aliases", aliases)

        val whitelist = JSONObject()
        WhitelistStore(context).all().forEach { (pkg, label) -> whitelist.put(pkg, label) }
        root.put("whitelist", whitelist)

        return root.toString(2)
    }

    /**
     * 合并导入。文件不是知止的备份、或者版本比当前新，直接抛异常，
     * 由界面层提示，绝不半截写入。
     */
    fun restore(context: Context, text: String): Summary {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT) { "这不是知止的备份文件" }
        val version = root.optInt("version", 1)
        require(version <= VERSION) { "备份文件版本过新，请先升级知止" }

        val records = buildList {
            val array = root.optJSONArray("frozen") ?: return@buildList
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val pkg = obj.optString("pkg")
                if (pkg.isBlank()) continue
                add(
                    FrozenRecord(
                        packageName = pkg,
                        userId = obj.optInt("uid", 0),
                        label = obj.optString("label", pkg),
                        isClone = obj.optBoolean("clone", false),
                        isSystem = obj.optBoolean("system", false),
                        hasLauncher = obj.optBoolean("launcher", true),
                        frozenAt = obj.optLong("at", 0L)
                    )
                )
            }
        }

        val aliases = buildMap {
            val obj = root.optJSONObject("aliases") ?: return@buildMap
            obj.keys().forEach { key ->
                val node = obj.optJSONObject(key) ?: return@forEach
                put(key, AppAlias(node.optString("name"), node.optString("icon")))
            }
        }

        val whitelist = buildMap {
            val obj = root.optJSONObject("whitelist") ?: return@buildMap
            obj.keys().forEach { pkg ->
                if (pkg.isNotBlank()) put(pkg, obj.optString(pkg, pkg))
            }
        }

        return Summary(
            frozen = FrozenStore(context).restore(records),
            aliases = AliasStore(context).restore(aliases),
            whitelist = WhitelistStore(context).restore(whitelist)
        )
    }

    /** 导出文件名：zhizhi-backup-20261213.json */
    fun fileName(now: Long = System.currentTimeMillis()): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date(now))
        return "zhizhi-backup-$stamp.json"
    }
}