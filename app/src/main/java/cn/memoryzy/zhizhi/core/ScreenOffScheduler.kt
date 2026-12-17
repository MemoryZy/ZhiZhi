package cn.memoryzy.zhizhi.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import cn.memoryzy.zhizhi.service.ScreenOffReceiver

/**
 * 熄屏回冻的到点闹钟。
 *
 * 熄屏后系统很快进入浅睡眠，服务里的协程与 shell 里的 sleep 循环都会被挂起，
 * 靠轮询会把「60 秒」拖成十几分钟。闹钟能把设备唤醒，到点准时执行。
 * 同时把到点时刻写给守护脚本一份，App 进程被系统回收时由脚本兜底。
 */
object ScreenOffScheduler {

    const val ACTION = "cn.memoryzy.zhizhi.action.SCREEN_OFF_DUE"
    private const val REQUEST_CODE = 4311

    fun arm(context: Context) {
        if (!FreezePrefs.screenOffEnabled(context)) {
            cancel(context)
            return
        }
        val seconds = FreezePrefs.screenOffSeconds(context)
        if (seconds <= 0) {
            cancel(context)
            return
        }

        // 守护脚本兜底：只要它还在跑，到点就会把任务冻掉
        runCatching { ShellDaemon.markScreenOffDue(System.currentTimeMillis() / 1000 + seconds) }

        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAt = SystemClock.elapsedRealtime() + seconds * 1000L
        val pending = pendingIntent(context)
        runCatching {
            // USE_EXACT_ALARM 在安装时即授予，正常走精确闹钟；
            // 万一被系统收紧，退回允许休眠中触发的普通闹钟，不让功能直接失效
            if (canExact(manager)) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pending
                )
            } else {
                manager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAt,
                    pending
                )
            }
        }
    }

    private fun canExact(manager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    fun cancel(context: Context) {
        runCatching { ShellDaemon.clearScreenOffDue() }
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context)
        runCatching { manager.cancel(pending) }
        pending.cancel()
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ScreenOffReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}