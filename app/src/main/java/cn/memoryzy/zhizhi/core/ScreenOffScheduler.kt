package cn.memoryzy.zhizhi.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import cn.memoryzy.zhizhi.service.ScreenOffReceiver

/**
 * 息屏回冻的到点闹钟。
 *
 * 息屏后系统很快进入浅睡眠，服务里的协程与 shell 里的 sleep 循环都会被挂起，
 * 靠轮询会把「60 秒」拖成十几分钟。闹钟能把设备唤醒，到点准时执行。
 * 同时把到点时刻写给守护脚本一份，App 进程被系统回收时由脚本兜底。
 *
 * 到点那一趟如果没冻成（Shizuku 还没接上、pm 偶发失败），再补几次重试闹钟：
 * 整晚只有一次机会的话，一次失败就等于整夜没有回冻。
 */
object ScreenOffScheduler {

    const val ACTION = "cn.memoryzy.zhizhi.action.SCREEN_OFF_DUE"
    const val ACTION_RETRY = "cn.memoryzy.zhizhi.action.SCREEN_OFF_RETRY"
    /** 兜底的心跳闹钟：只要还有守护任务就定期唤醒一次，把前置的到点闹钟补齐 */
    const val ACTION_WATCH = "cn.memoryzy.zhizhi.action.SCREEN_OFF_WATCH"

    private const val REQUEST_DUE = 4311
    private const val REQUEST_RETRY = 4312
    private const val REQUEST_WATCH = 4313

    /** 重试间隔与上限：一次失败的夜晚不至于整夜空转，也不至于一直唤醒耗电 */
    private const val RETRY_DELAY_SECONDS = 90L
    private const val MAX_RETRY = 8

    /** 心跳间隔：守护任务在的时候才有，任务清空后自然停下 */
    private const val WATCH_INTERVAL_SECONDS = 900L

    private const val PREFS = "zhizhi_soff_alarm"
    private const val KEY_RETRY = "retry_count"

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

        set(context, REQUEST_DUE, ACTION, seconds.toLong())
        ShellDaemon.appendLog("alarm arm ${seconds}s")
    }

    /** 上一趟没冻干净：隔一会再唤一次，次数上限内有效 */
    fun armRetry(context: Context) {
        val count = retryCount(context)
        if (count >= MAX_RETRY) {
            ShellDaemon.appendLog("alarm retry give up $count")
            return
        }
        prefs(context).edit().putInt(KEY_RETRY, count + 1).apply()
        set(context, REQUEST_RETRY, ACTION_RETRY, RETRY_DELAY_SECONDS)
        ShellDaemon.appendLog("alarm retry ${count + 1}/$MAX_RETRY")
    }

    /**
     * 心跳闹钟：还有守护任务就定期唤醒一次。
     * 知止的进程和守护脚本都可能被系统掐掉，掐掉之后没人再arm到点闹钟，
     * 这一条保证即使两边都没了，下一段也会把流程重新接上。
     */
    fun armWatch(context: Context) {
        if (!FreezePrefs.screenOffEnabled(context)) return
        if (MonitorStore(context).all().isEmpty()) return
        set(context, REQUEST_WATCH, ACTION_WATCH, WATCH_INTERVAL_SECONDS)
    }

    fun cancel(context: Context) {
        runCatching { ShellDaemon.clearScreenOffDue() }
        val manager = context.getSystemService(AlarmManager::class.java)
        if (manager != null) {
            listOf(REQUEST_DUE to ACTION, REQUEST_RETRY to ACTION_RETRY).forEach { (code, action) ->
                val pending = pendingIntent(context, code, action)
                runCatching { manager.cancel(pending) }
                pending.cancel()
            }
        }
        resetRetries(context)
    }

    /** 任务清空：把心跳一起撤掉 */
    fun cancelWatch(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context, REQUEST_WATCH, ACTION_WATCH)
        runCatching { manager.cancel(pending) }
        pending.cancel()
    }

    private fun set(context: Context, requestCode: Int, action: String, delaySeconds: Long) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAt = SystemClock.elapsedRealtime() + delaySeconds * 1000L
        val pending = pendingIntent(context, requestCode, action)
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

    private fun retryCount(context: Context): Int =
        prefs(context).getInt(KEY_RETRY, 0)

    /** 屏幕亮起时清零：下一晚重新给足重试次数 */
    fun resetRetries(context: Context) {
        prefs(context).edit().putInt(KEY_RETRY, 0).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun canExact(manager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    private fun pendingIntent(context: Context, requestCode: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ScreenOffReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
