package cn.memoryzy.zhizhi.core

import android.content.Context

/**
 * 冻结相关偏好。目前只有一项：熄屏多少秒后强制把所有临时解冻的应用冻回去。
 *
 * 之所以要这一层：应用「主动退出」不一定真的走 onStop / 进程退出，
 * 屏幕一熄用户也分不清它到底有没有停。到点直接冻，是最省心也最省电的兜底。
 *
 * 分钟与秒各存一份数字：来回切换单位时都还能看到上次自己填的值，不会被换算覆盖。
 */
object FreezePrefs {

    private const val PREFS = "zhizhi_freeze"
    private const val KEY_ENABLED = "screen_off_enabled"
    private const val KEY_SECONDS = "screen_off_seconds"
    private const val KEY_MINUTES_VALUE = "screen_off_minutes_value"
    private const val KEY_SECONDS_VALUE = "screen_off_seconds_value"
    private const val KEY_UNIT_MINUTES = "screen_off_unit_minutes"
    private const val KEY_SHOW_WHITELIST = "show_whitelist_apps"
    private const val KEY_SHOW_SYSTEM = "show_system_apps"
    private const val KEY_BACKGROUND_HIDDEN = "background_hidden"

    const val MIN_SECONDS = 5

    /** 秒单位下最长 60 秒；分钟单位下最长 30 分钟 */
    const val MAX_SECONDS = 60
    const val STEP_SECONDS = 5
    const val DEFAULT_SECONDS = 60

    /** 按分钟调节时的范围与步长：1 - 30 分钟 */
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 30
    const val STEP_MINUTES_SECONDS = 60

    /** 开关状态；旧版本用 0 秒表示关闭，这里顺手兼容一下 */
    fun screenOffEnabled(context: Context): Boolean {
        val raw = prefs(context).getInt(KEY_SECONDS, DEFAULT_SECONDS)
        if (raw <= 0) return false
        return prefs(context).getBoolean(KEY_ENABLED, true)
    }

    fun setScreenOffEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** 分钟单位下记住的数字；没有记录时用旧的秒数换算 */
    fun minutesValue(context: Context): Int {
        val saved = prefs(context).getInt(KEY_MINUTES_VALUE, 0)
        if (saved in MIN_MINUTES..MAX_MINUTES) return saved
        val legacy = prefs(context).getInt(KEY_SECONDS, DEFAULT_SECONDS)
        return ((legacy + STEP_MINUTES_SECONDS - 1) / STEP_MINUTES_SECONDS)
            .coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    /** 秒单位下记住的数字；没有记录时用旧的秒数换算 */
    fun secondsValue(context: Context): Int {
        val saved = prefs(context).getInt(KEY_SECONDS_VALUE, 0)
        if (saved in MIN_SECONDS..MAX_SECONDS) return saved
        val legacy = prefs(context).getInt(KEY_SECONDS, DEFAULT_SECONDS)
        return legacy.coerceIn(MIN_SECONDS, MAX_SECONDS)
    }

    fun setMinutesValue(context: Context, minutes: Int) {
        prefs(context).edit()
            .putInt(KEY_MINUTES_VALUE, minutes.coerceIn(MIN_MINUTES, MAX_MINUTES))
            .apply()
    }

    fun setSecondsValue(context: Context, seconds: Int) {
        prefs(context).edit()
            .putInt(KEY_SECONDS_VALUE, seconds.coerceIn(MIN_SECONDS, MAX_SECONDS))
            .apply()
    }

    /** 当前单位下真正生效的秒数，回冻逻辑只认这个值 */
    fun screenOffSeconds(context: Context): Int =
        if (screenOffInMinutes(context)) minutesValue(context) * STEP_MINUTES_SECONDS
        else secondsValue(context)

    /** 侧边栏右侧的短标签 */
    fun screenOffLabel(context: Context): String = when {
        !screenOffEnabled(context) -> "关闭"
        screenOffInMinutes(context) -> "${minutesValue(context)} 分钟"
        else -> "${secondsValue(context)} 秒"
    }

    /** 调节单位是否为分钟；默认按分钟，便于直接填 1、2、5 这类整数 */
    fun screenOffInMinutes(context: Context): Boolean =
        prefs(context).getBoolean(KEY_UNIT_MINUTES, true)

    fun setScreenOffInMinutes(context: Context, minutes: Boolean) {
        prefs(context).edit().putBoolean(KEY_UNIT_MINUTES, minutes).apply()
    }

    /** 列表里是否显示已加入白名单的应用；默认显示，与旧版本表现一致 */
    fun showWhitelist(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_WHITELIST, true)

    fun setShowWhitelist(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_WHITELIST, show).apply()
    }

    /** 列表里是否显示系统应用；默认隐藏，只留有启动入口的普通应用 */
    fun showSystem(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_SYSTEM, false)

    fun setShowSystem(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_SYSTEM, show).apply()
    }

    /** 知止自身是否从最近任务列表隐藏；默认显示，便于直接切回 */
    fun backgroundHidden(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BACKGROUND_HIDDEN, false)

    fun setBackgroundHidden(context: Context, hidden: Boolean) {
        prefs(context).edit().putBoolean(KEY_BACKGROUND_HIDDEN, hidden).apply()
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}