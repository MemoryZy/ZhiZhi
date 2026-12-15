package cn.memoryzy.zhizhi.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 外观偏好（亮暗模式 + 主题色）。放在 Application 级别，设置页改完立即全局生效。
 */
object ThemePrefs {

    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    private const val PREFS = "zhizhi_appearance"
    private const val KEY_MODE = "mode"
    private const val KEY_PACK = "pack"

    data class Appearance(
        val mode: String = MODE_SYSTEM,
        val packKey: String = AzurePack.key
    )

    private val _state = MutableStateFlow(Appearance())
    val state: StateFlow<Appearance> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 首次读取磁盘上的偏好，重复调用无副作用 */
    fun ensure(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val p = prefs(context)
            _state.value = Appearance(
                mode = p.getString(KEY_MODE, MODE_SYSTEM) ?: MODE_SYSTEM,
                packKey = p.getString(KEY_PACK, AzurePack.key) ?: AzurePack.key
            )
            loaded = true
        }
    }

    fun setMode(context: Context, mode: String) {
        ensure(context)
        prefs(context).edit().putString(KEY_MODE, mode).apply()
        _state.value = _state.value.copy(mode = mode)
    }

    fun setPack(context: Context, key: String) {
        ensure(context)
        prefs(context).edit().putString(KEY_PACK, key).apply()
        _state.value = _state.value.copy(packKey = key)
    }
}