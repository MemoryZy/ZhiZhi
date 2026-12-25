package cn.memoryzy.zhizhi

import android.app.Activity
import android.os.Bundle
import android.os.PowerManager
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.service.ReFreezeService
import cn.memoryzy.zhizhi.service.ScreenOffFreezer

/**
 * 外部应用（望舒）唤醒知止执行熄屏回冻的中转页。
 *
 * 望舒判定用户已入睡并锁屏后，会打开本页；本页不绘制任何界面，只在屏幕确实熄灭时
 * 复用熄屏回冻的同一套逻辑，把仍在等待的临时解冻应用全部冻回去，随后自行结束。
 * 熄屏回冻在知止关闭时不执行，避免绕过用户的设置。
 */
class ScreenOffTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val power = getSystemService(PowerManager::class.java)
        // 屏幕亮着说明用户还在用，本轮不处理
        if (power?.isInteractive != false || !FreezePrefs.screenOffEnabled(this)) {
            finish()
            return
        }
        val app = applicationContext
        Thread {
            runCatching {
                if (!ShizukuState.ready()) ShizukuState.refresh()
                if (!ScreenOffFreezer.hasPending(app)) return@runCatching
                ReFreezeService.ensureChannels(app)
                ScreenOffFreezer.freezeAll(app)
            }
            runOnUiThread { finish() }
        }.apply { isDaemon = true }.start()
    }
}
