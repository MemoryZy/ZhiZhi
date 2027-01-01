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
     * `pm enable` 到包状态生效之间有个间隙，系统的状态变更会清理进程：
     * 紧接着拉起就会出现「起来一下又闪退」，再点一次才正常。这里先确认启用，
     * 再留一小段缓冲，让状态变更的清理先过去。
     */
    fun unfreezeSettled(packageName: String, userId: Int, timeoutMs: Long = 2_000L): Boolean {
        if (!unfreeze(packageName, userId)) return false
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isEnabled(packageName, userId) == true) break
            runCatching { Thread.sleep(100) }
        }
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