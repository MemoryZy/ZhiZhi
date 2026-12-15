package cn.memoryzy.zhizhi.core

import android.content.Context
import android.content.Intent
import android.graphics.drawable.AdaptiveIconDrawable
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

        // 图标：自适应图标直接引用目标应用的图标资源，启动器按原生规则绘制，
        // 大小与清晰度都跟桌面上原图标一致；其余情况退回按屏幕密度渲染的大图。
        val icon = dynamicIcon(context, item.packageName)
            ?: IconCache.shortcutArt(context, item.packageName)?.let { Icon.createWithBitmap(it) }
        icon?.let { builder.setIcon(it) }

        return try {
            if (manager.requestPinShortcut(builder.build(), null)) Result.PINNED else Result.FAILED
        } catch (t: Throwable) {
            Result.FAILED
        }
    }

    /**
     * 自适应图标（分层矢量）直接用资源引用：位图化再交给启动器，会被再缩放一次，
     * 图形比原生大一圈且边缘发虚。
     */
    private fun dynamicIcon(context: Context, packageName: String): Icon? = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        if (info.icon == 0) return null
        val drawable = context.createPackageContext(packageName, 0).getDrawable(info.icon)
        if (drawable is AdaptiveIconDrawable) Icon.createWithResource(packageName, info.icon) else null
    }.getOrNull()
}