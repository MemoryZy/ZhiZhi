package cn.memoryzy.zhizhi.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.ScreenOffScheduler
import cn.memoryzy.zhizhi.core.ShellDaemon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 息屏到期闹钟的回调。
 *
 * 为什么要有它：息屏后系统很快进入浅睡眠，普通定时器和协程都会被挂起，
 * 留在内存里的轮询不保证几分钟内还能跑起来。闹钟能把设备唤醒一次，
 * 唤醒后在这里把还在等的临时解冻应用全部冻掉。
 *
 * 一次没冻干净就补几次重试闹钟：夜里没人看手机，错过这一次就是整晚不回冻。
 */
class ScreenOffReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ScreenOffScheduler.ACTION &&
            action != ScreenOffScheduler.ACTION_RETRY &&
            action != ScreenOffScheduler.ACTION_WATCH
        ) {
            return
        }
        val app = context.applicationContext
        if (!FreezePrefs.screenOffEnabled(app)) {
            ScreenOffScheduler.cancel(app)
            return
        }
        if (!ScreenOffFreezer.hasPending(app)) {
            ScreenOffScheduler.cancel(app)
            ScreenOffScheduler.cancelWatch(app)
            return
        }
        if (action == ScreenOffScheduler.ACTION_WATCH) {
            // 心跳只管把流程接上：把服务叫起来，屏幕黑着时它会自己补arm到点闹钟
            runCatching { ReFreezeService.start(app) }
            ScreenOffScheduler.armWatch(app)
            return
        }
        val power = app.getSystemService(PowerManager::class.java)
        // 屏幕已经亮起，说明用户回来了，这一轮作废
        if (power?.isInteractive == true) {
            ScreenOffScheduler.cancel(app)
            return
        }

        val pending = goAsync()
        val lock = runCatching {
            power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zhizhi:screen-off")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MILLIS)
            }
        }.getOrNull()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReFreezeService.ensureChannels(app)
                ShellDaemon.appendLog("alarm fire ${if (action == ScreenOffScheduler.ACTION) "due" else "retry"}")
                // Shizuku 绑定、pm 执行都可能偶发失败，同一趟里多试几次
                repeat(ATTEMPTS) { index ->
                    ScreenOffFreezer.freezeAll(app)
                    if (!ScreenOffFreezer.hasPending(app)) return@repeat
                    if (index < ATTEMPTS - 1) delay(RETRY_GAP_MILLIS)
                }
                val left = ScreenOffFreezer.hasPending(app)
                ShellDaemon.appendLog(if (left) "alarm incomplete, retry later" else "alarm done")
                if (left) {
                    ScreenOffScheduler.armRetry(app)
                    // 守护服务一并拉起：由它继续盯着，顺带把守护脚本同步好
                    runCatching { ReFreezeService.start(app) }
                } else {
                    ScreenOffScheduler.cancel(app)
                    ScreenOffScheduler.cancelWatch(app)
                }
            } catch (_: Throwable) {
                // 冻结失败留给重试闹钟和下次打开应用时的自检补冻
                runCatching { ScreenOffScheduler.armRetry(app) }
            } finally {
                runCatching { if (lock?.isHeld == true) lock.release() }
                runCatching { pending.finish() }
            }
        }
    }

    private companion object {
        /** 一次冻结要跑若干条 pm，多试几轮还要等 Shizuku，给足时间再放开唤醒锁 */
        const val WAKE_LOCK_MILLIS = 180_000L
        const val ATTEMPTS = 3
        const val RETRY_GAP_MILLIS = 6_000L
    }
}
