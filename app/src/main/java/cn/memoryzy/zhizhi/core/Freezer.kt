package cn.memoryzy.zhizhi.core

import android.content.Context
import android.os.SystemClock

/**
 * 冻结 / 解冻操作，全部基于 pm 的用户级启用状态。
 *
 * ColorOS（realme / OPPO）上有个坑，实测确认：
 * 对分身用户执行 `pm disable-user --user 999 <pkg>` 会把主用户里的同一个包一起禁掉；
 * 而 `pm enable --user 0` 只恢复主用户、不影响分身的禁用状态（两者互不干扰）。
 * 所以每次冻结完都要把「知止没要求冻结的用户」恢复回来。
 */
object Freezer {

    /** 启用状态落定后，再等这么久才拉起 */
    private const val SETTLE_MS = 500L

    fun freeze(packageName: String, userId: Int, keep: Set<Int> = emptySet()): Boolean {
        val result = ShizukuShell.exec("pm disable-user --user $userId $packageName")
        val ok = result.ok && !result.failedWith("Exception") && !result.failedWith("Unknown package")
        if (ok) restoreCollateral(packageName, keep + userId)
        return ok
    }

    /** 冻结，同时保留「知止记录里确实要求冻结的用户」不被误恢复 */
    fun freezeIn(context: Context, packageName: String, userId: Int): Boolean {
        // 白名单是最后一道闸：自检补冻、守护回冻、手动冻结都会走这里，命中就不动它
        if (WhitelistStore(context).contains(packageName)) return false
        val keep = mutableSetOf(userId)
        FrozenStore(context).all()
            .filter { it.packageName == packageName }
            .forEach { keep += it.userId }
        MonitorStore(context).all()
            .filter { it.packageName == packageName }
            .forEach { keep += it.userId }
        return freeze(packageName, userId, keep)
    }

    fun unfreeze(packageName: String, userId: Int): Boolean {
        val result = ShizukuShell.exec("pm enable --user $userId $packageName")
        return result.ok && !result.failedWith("Exception") && !result.failedWith("Unknown package")
    }

    /**
     * 解冻并等状态真正落定再返回。
     *
     * `pm enable` 返回成功不等于状态已经生效：ColorOS 上包被禁用久了，启用状态要过一两秒
     * 才在包管理器里可见。以前只等两秒，第一次解冻就常常判定失败，再点一次（此时状态已经切过来了）
     * 反而成功。这里给足等待，并且状态切换偶发失败时直接重试一次。
     */
    fun unfreezeSettled(packageName: String, userId: Int, timeoutMs: Long = 5_000L): Boolean {
        // 包管理器与 pm 抢锁时会瞬时失败，重试一次即可
        if (!unfreeze(packageName, userId) && !unfreeze(packageName, userId)) return false
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var enabled = false
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isEnabled(packageName, userId) == true) {
                enabled = true
                break
            }
            runCatching { Thread.sleep(120) }
        }
        if (!enabled) return false
        // 状态落定后系统还会清理一次进程，等它过去再拉起
        runCatching { Thread.sleep(SETTLE_MS) }
        return isEnabled(packageName, userId) != false
    }

    /** null 表示查询失败 */
    fun isEnabled(packageName: String, userId: Int): Boolean? {
        val enabled = ShizukuShell.exec("pm list packages -e --user $userId $packageName")
        val disabled = ShizukuShell.exec("pm list packages -d --user $userId $packageName")
        if (!enabled.ok && !disabled.ok) return null
        return enabled.out.lineSequence().any { it.trim() == "package:$packageName" }
    }

    /** 把「被连带禁用、但知止没打算冻结」的用户恢复为启用 */
    private fun restoreCollateral(packageName: String, keep: Set<Int>) {
        AppScanner.users().forEach { user ->
            if (user.id in keep) return@forEach
            if (isEnabled(packageName, user.id) == false) {
                unfreeze(packageName, user.id)
            }
        }
    }
}