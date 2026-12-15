package cn.memoryzy.zhizhi.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cn.memoryzy.zhizhi.core.MonitorStore

/**
 * 开机或应用更新后，如果还有未完成的回冻任务，重新拉起守护服务。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!MonitorStore(context).isEmpty()) {
            ReFreezeService.start(context)
        }
    }
}