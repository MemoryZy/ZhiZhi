package cn.memoryzy.zhizhi.core

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 隐藏应用的保冻兜底：隐藏即冻结，这是隐藏功能的前提。
 *
 * 但解冻是随时可能发生的——重启后禁用状态被重置、Shizuku 断开期间冻结失败、
 * 守护任务因为连续失败被放弃、用户从别处把应用启用起来。这些情况都不会留下任务，
 * 于是「守护没在盯、也不会有人再冻它」，应用就一直处于可用状态。
 *
 * 这里补一条硬性检查：隐藏应用只要处于启用状态、没有守护任务在盯、也不在前台，
 * 就直接冻回去。检查放在打开知止时跑，代价只有两三条 shell 命令。
 */
object HiddenGuard {

    private val running = AtomicBoolean(false)

    fun enforce(context: Context): List<String> {
        if (!running.compareAndSet(false, true)) return emptyList()
        try {
            return enforceOnce(context)
        } finally {
            running.set(false)
        }
    }

    private fun enforceOnce(context: Context): List<String> {
        val hidden = HiddenStore(context).all()
        if (hidden.isEmpty()) return emptyList()
        val taskKeys = MonitorStore(context).all().map { it.key }.toSet()
        // 只处理「隐藏 + 曾由知止冻结过」的组合：单纯藏起来、从没冻过的应用不该被强行冻掉
        val frozenKeys = FrozenStore(context).all().map { it.key }.toSet()
        val whitelist = WhitelistStore(context).packages()
        val candidates = hidden
            .filter { it !in taskKeys && it in frozenKeys }
            .mapNotNull { key ->
                val parts = key.split("@")
                if (parts.size != 2) return@mapNotNull null
                val userId = parts[1].toIntOrNull() ?: return@mapNotNull null
                if (parts[0] in whitelist) return@mapNotNull null
                parts[0] to userId
            }
        if (candidates.isEmpty()) return emptyList()

        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return emptyList()

        val disabledByUser = HashMap<Int, Set<String>?>()
        candidates.map { it.second }.distinct().forEach { userId ->
            disabledByUser[userId] = disabledPackages(userId)
        }
        val top = RecentsProbe.topPackage()
        val pending = candidates.filter { (packageName, userId) ->
            if (packageName == top) return@filter false
            val disabled = disabledByUser[userId] ?: return@filter false
            packageName !in disabled
        }
        if (pending.isEmpty()) return emptyList()

        val snapshot = runCatching { ProcessWatcher.snapshot() }.getOrNull()
        val frozenStore = FrozenStore(context)
        val monitor = MonitorStore(context)
        val refrozen = mutableListOf<String>()
        pending.forEach { (packageName, userId) ->
            // 进程还活着的先别动，可能刚被别处拉起，等下一轮自检再说
            if (snapshot?.valid == true && snapshot.isRunning(packageName, userId)) return@forEach
            if (!Freezer.freezeIn(context, packageName, userId)) return@forEach
            frozenStore.add(
                MonitorTask(
                    packageName = packageName,
                    userId = userId,
                    label = AppScanner.labelOf(context, packageName),
                    protectUntil = 0L
                )
            )
            monitor.remove(packageName, userId)
            refrozen += packageName
        }
        return refrozen
    }

    /** null 表示查询失败，此时整批跳过 */
    private fun disabledPackages(userId: Int): Set<String>? {
        val result = ShizukuShell.exec("pm list packages -d --user $userId")
        if (!result.ok) return null
        return result.out.lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.isNotEmpty() }
            .toSet()
    }
}
