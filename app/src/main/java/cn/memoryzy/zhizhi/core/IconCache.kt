package cn.memoryzy.zhizhi.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/**
 * 应用图标内存缓存，避免列表滚动时反复解码。
 */
object IconCache {

    private val cache = LruCache<String, ImageBitmap>(160)

    fun icon(context: Context, packageName: String): ImageBitmap? {
        cache.get(packageName)?.let { return it }
        val bitmap = runCatching {
            val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
            drawable.toBitmap(width = 96, height = 96).asImageBitmap()
        }.getOrNull() ?: return null
        cache.put(packageName, bitmap)
        return bitmap
    }

    /**
     * 桌面快捷方式用的图标：列表缩略图只有 96px，启动器按 108dp 铺开时会被放大发虚，
     * 这里按屏幕密度单独渲染一份大图。
     *
     * [adaptive] 表示原图标是自适应图标：此时整张图就是 108dp 画布，
     * 交给启动器按原生规则裁切，才能和桌面上原应用图标一模一样。
     */
    data class ShortcutArt(val bitmap: Bitmap, val adaptive: Boolean)

    fun shortcutArt(context: Context, packageName: String): ShortcutArt? = runCatching {
        val density = context.resources.displayMetrics.density
        val size = (108f * density).toInt().coerceIn(192, 512)
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val bitmap = drawable.toBitmap(
            width = size,
            height = size,
            config = Bitmap.Config.ARGB_8888
        )
        ShortcutArt(bitmap, drawable is AdaptiveIconDrawable)
    }.getOrNull()
}