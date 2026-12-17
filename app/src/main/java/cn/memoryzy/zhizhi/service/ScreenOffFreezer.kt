package cn.memoryzy.zhizhi.service

import android.content.Context
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.Freezer
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.core.WhitelistStore

/**
 * 熄屏回冻：到点后不再看进程和最近任务，把仍在等待的临时解冻应用直接冻回去。
 * 守护服务自己的轮询与闹钟唤起的广播接收器共用这一份逻辑。
 */
object ScreenOffFreezer {

    fun hasPending(context: Context): Boolean = MonitorStore(context).all().isNotEmpty()

    fun freezeAll(context: Context): Boolean {
        val store = MonitorStore(context)
        val tasks = store.all()
        if (tasks.isEmpty()) return false
        // Shizuku 还没接上就先别动，下一次触发再算
        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return false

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
            ReFreezeService.notifyResult(context, task, ok, reason = "熄屏 $waited", silent = true)
            changed = true
        }
        return changed
    }
}