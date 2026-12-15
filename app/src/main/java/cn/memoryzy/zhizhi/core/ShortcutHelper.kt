package cn.memoryzy.zhizhi.core

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.core.content.getSystemService
import cn.memoryzy.zhizhi.ShortcutLaunchActivity

/**
 * 桌面快捷方式：点击后解冻并打开目标应用，同时登记守护任务。
 */
object ShortcutHelper {

    enum class Result { PINNED, UNSUPPORTED, FAILED }

    fun requestPin(context: Context, item: AppItem): Result {
        val manager = context.getSystemService<android.content.pm.ShortcutManager>() ?: return Result.FAILED
        if (!manager.isRequestPinShortcutSupported) return Result.UNSUPPORTED

        val label = item.displayLabel
        val intent = Intent(context, ShortcutLaunchActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(ShortcutLaunchActivity.EXTRA_PACKAGE, item.packageName)
            putExtra(ShortcutLaunchActivity.EXTRA_USER, item.userId)
            // 传基础名称，避免「（分身）」后缀沿着任务/记录一路复制成「闲鱼（分身）（分身）」
            putExtra(ShortcutLaunchActivity.EXTRA_LABEL, baseLabel(item.label))
        }

        val builder = android.content.pm.ShortcutInfo.Builder(context, "zz-${item.packageName}-${item.userId}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIntent(intent)

        // 用按屏幕密度渲染的大图，启动器铺满 108dp 时不再放大发虚
        IconCache.shortcutArt(context, item.packageName)?.let { art ->
            builder.setIcon(
                if (art.adaptive) Icon.createWithAdaptiveBitmap(art.bitmap)
                else Icon.createWithBitmap(art.bitmap)
            )
        }

        return try {
            if (manager.requestPinShortcut(builder.build(), null)) Result.PINNED else Result.FAILED
        } catch (t: Throwable) {
            Result.FAILED
        }
    }
}