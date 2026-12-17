package cn.memoryzy.zhizhi.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import cn.memoryzy.zhizhi.core.ScreenOffScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 熄屏到期闹钟的回调。
 *
 * 为什么要有它：熄屏后系统很快进入浅睡眠，普通定时器和协程都会被挂起，
 * 留在内存里的轮询不保证几分钟内还能跑起来。闹钟能把设备唤醒一次，
 * 唤醒后在这里把还在等的临时解冻应用全部冻掉。
 */
class ScreenOffReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ScreenOffScheduler.ACTION) return
        val app = context.applicationContext
        val power = app.getSystemService(PowerManager::class.java)
        // 屏幕已经亮起，说明用户回来了，这一轮作废
        if (power?.isInteractive == true) return
        if (!ScreenOffFreezer.hasPending(app)) return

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
                ScreenOffFreezer.freezeAll(app)
            } catch (_: Throwable) {
                // 冻结失败留给下次打开应用时的自检补冻
            } finally {
                runCatching { if (lock?.isHeld == true) lock.release() }
                runCatching { pending.finish() }
            }
        }
    }

    private companion object {
        /** 一次冻结要跑若干条 pm，给足时间再放开唤醒锁 */
        const val WAKE_LOCK_MILLIS = 90_000L
    }
}