package cn.memoryzy.zhizhi.core

import android.content.Context
import android.os.SystemClock

/**
 * 启动期的保护窗。
 *
 * 冷启动可能比固定保护期慢：解冻完到进程真正出现之间有个空档，
 * 守护脚本这一段时间里看到的都是「进程不在」，早先因为最近任务卡片还在还能挡住，
 * 现在改为只看进程，就容易被它当成「已经退出」冻回去。
 * 所以启动时先给一段宽保护，等进程真的起来之后再收紧成正常的保护期。
 */
object LaunchProtect {

    /** 解冻 + 拉起阶段的宽保护：冷启动慢一点也不会被误冻 */
    const val INITIAL_MS = 20_000L

    /** 进程出现之后再保护这么久，之后的判断交给守护脚本 */
    private const val SETTLED_MS = 6_000L

    /** 最多观察这么久，等不到进程就按超时收紧 */
    private const val OBSERVE_MS = 8_000L

    private const val STEP_MS = 400L

    /** 阻塞调用：放到 IO 线程里跑 */
    fun watch(context: Context, packageName: String, userId: Int) {
        val store = MonitorStore(context)
        val deadline = SystemClock.elapsedRealtime() + OBSERVE_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (ProcessWatcher.isRunning(packageName, userId)) break
            runCatching { Thread.sleep(STEP_MS) }
        }
        store.touch(packageName, userId, System.currentTimeMillis() + SETTLED_MS)
        ShellDaemon.sync(context, store.all())
    }
}
