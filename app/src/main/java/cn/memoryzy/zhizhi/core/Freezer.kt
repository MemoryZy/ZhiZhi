package cn.memoryzy.zhizhi.core

import android.content.Context

/**
 * 冻结 / 解冻操作，全部基于 pm 的用户级启用状态。
 *
 * ColorOS（realme / OPPO）上有个坑，实测确认：
 * 对分身用户执行 `pm disable-user --user 999 <pkg>` 会把主用户里的同一个包一起禁掉；
 * 而 `pm enable --user 0` 只恢复主用户、不影响分身的禁用状态（两者互不干扰）。
 * 所以每次冻结完都要把「知止没要求冻结的用户」恢复回来。
 */
object Freezer {

    private const val GAP_MS = 300L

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
     * 为拉起应用而解冻：只求启用成功，不等状态落定。
     *
     * `pm enable` 返回成功与包真正可用之间有时间差，各机型差别很大，等它落定
     * 会把第一次点击白白判成失败。这里只重试启用本身，成功就交给拉起流程去试，
     * 拉不起来再回来重试，由实际启动结果说了算。
     */
    fun unfreezeForLaunch(packageName: String, userId: Int, attempts: Int = 3): Boolean {
        repeat(attempts) { attempt ->
            if (unfreeze(packageName, userId)) return true
            runCatching { Thread.sleep(GAP_MS) }
        }
        return false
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