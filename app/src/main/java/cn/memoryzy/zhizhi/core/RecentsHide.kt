package cn.memoryzy.zhizhi.core

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper

/**
 * 后台隐藏：把知止自己从最近任务列表里摘掉。
 *
 * 只作用于本应用当前这条任务，不动别的应用；用的是 ActivityManager 自带的开关，
 * 不切换启动入口，所以桌面图标不会因此消失或重新排列。
 */
object RecentsHide {

    /** 按当前偏好刷新一次；取消开关时同样调用，把卡片放回去 */
    fun apply(context: Context) {
        val activity = context.findActivity() ?: return
        val hidden = FreezePrefs.backgroundHidden(activity)
        val manager = activity.getSystemService(ActivityManager::class.java) ?: return
        val taskId = activity.taskId
        runCatching {
            manager.appTasks
                .firstOrNull { it.taskInfo?.id == taskId }
                ?.setExcludeFromRecents(hidden)
        }
    }

    private fun Context.findActivity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }
}
