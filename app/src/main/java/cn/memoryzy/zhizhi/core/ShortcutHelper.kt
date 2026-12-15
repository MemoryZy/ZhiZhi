package cn.memoryzy.zhizhi.core

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.compose.ui.graphics.asAndroidBitmap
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

        val builder = android.content.pm.ShortcutInfo.Builder(context, "zn-${item.packageName}-${item.userId}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIntent(intent)

        IconCache.icon(context, item.packageName)?.let {
            builder.setIcon(Icon.createWithBitmap(it.asAndroidBitmap()))
        }

        return try {
            if (manager.requestPinShortcut(builder.build(), null)) Result.PINNED else Result.FAILED
        } catch (t: Throwable) {
            Result.FAILED
        }
    }
}