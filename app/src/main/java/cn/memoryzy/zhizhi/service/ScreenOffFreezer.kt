package cn.memoryzy.zhizhi.service

import android.content.Context
import android.os.SystemClock
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.Freezer
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.core.WhitelistStore

/**
 * 息屏回冻：到点后不再看进程和最近任务，把仍在等待的临时解冻应用直接冻回去。
 * 守护服务自己的轮询与闹钟唤起的广播接收器共用这一份逻辑。
 */
object ScreenOffFreezer {

    /** 等 Shizuku 接上的上限：闹钟唤起的进程是新起的，绑定要几百毫秒 */
    private const val SHIZUKU_WAIT_MS = 10_000L

    fun hasPending(context: Context): Boolean = MonitorStore(context).all().isNotEmpty()

    fun freezeAll(context: Context): Boolean {
        val store = MonitorStore(context)
        val tasks = store.all()
        if (tasks.isEmpty()) return false
        // Shizuku 还没接上就先等一会：这一趟要是白跑，整晚可能就没有下一次机会了
        if (!awaitShizuku()) return false

        val waited = FreezePrefs.screenOffLabel(context)
        val frozen = FrozenStore(context)
        val whitelist = WhitelistStore(context)
        var changed = false
        tasks.forEach { task ->
            // 白名单的应用本来就不冻，直接撤掉任务
            if (whitelist.contains(task.packageName)) {
                store.remove(task.packageName, task.userId)
                changed = true
                return@forEach
            }
            val ok = Freezer.freezeIn(context, task.packageName, task.userId)
            if (ok) {
                store.remove(task.packageName, task.userId)
                frozen.add(task)
            }
            ReFreezeService.notifyResult(context, task, ok, reason = "息屏 $waited", silent = true)
            changed = true
        }
        return changed
    }

    /** 轮询等待 Shizuku 就绪，避免进程刚起来时 binder 还没绑上就放弃 */
    private fun awaitShizuku(): Boolean {
        if (ShizukuState.ready()) return true
        val deadline = SystemClock.elapsedRealtime() + SHIZUKU_WAIT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            ShizukuState.refresh()
            if (ShizukuState.ready()) return true
            runCatching { Thread.sleep(400L) }
        }
        return ShizukuState.ready()
    }
}
