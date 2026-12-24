package cn.memoryzy.zhizhi.core

import android.content.Context

/**
 * 冻结状态自检：
 * 打开知止时异步跑一遍，把「本该是冻结状态、但实际已被启用且进程已停止」的应用补冻回去。
 *
 * 出现这种状态的原因通常是：系统升级、重启后 pm 的 disabled 状态被重置、
 * 或者别的地方把应用 enable 了但没真正启动。
 */
object FrozenAudit {

    /** 守护任务超过这个时长还没被处理，就视为失效，不再阻止自检补冻 */
    private const val STALE_TASK_MS = 120_000L

    fun audit(context: Context): List<FrozenRecord> {
        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return emptyList()

        val records = FrozenStore(context).all()
        if (records.isEmpty()) return emptyList()

        // 正在临时解冻（守护任务还挂着）的应用不参与自检，否则一回到知止就被冻掉。
        // 但任务放了很久还没被处理，说明守护脚本和闹钟都没能跑到：
        // 这时任务已经过期，留着它会一直挡住自检，应用就永远停在解冻状态。
        val monitor = MonitorStore(context)
        val tasks = monitor.all()
        val now = System.currentTimeMillis()
        var snapshot: ProcessWatcher.Snapshot? = null
        val guardedKeys = HashSet<String>()
        tasks.forEach { task ->
            if (task.protectUntil + STALE_TASK_MS >= now) {
                guardedKeys += task.key
                return@forEach
            }
            val current = snapshot ?: ProcessWatcher.snapshot().also { snapshot = it }
            // 进程还在跑的仍算「正在用」，等它真正退出；取不到进程状态时一律不动
            if (!current.valid || current.isRunning(task.packageName, task.userId)) {
                guardedKeys += task.key
            } else {
                monitor.remove(task.packageName, task.userId)
            }
        }

        // 白名单里的应用永远不该被补冻，哪怕历史记录里还留着它
        val whitelist = WhitelistStore(context).packages()

        // 每个用户只查一次「已禁用包列表」，避免逐个包起 shell
        val disabledByUser = HashMap<Int, Set<String>?>()
        records.map { it.userId }.distinct().forEach { userId ->
            disabledByUser[userId] = disabledPackages(userId)
        }

        val refrozen = mutableListOf<FrozenRecord>()

        records.forEach { record ->
            if (record.key in guardedKeys) return@forEach
            // 来源不明的老记录（没有冻结时间戳）不参与自动补冻：
            // 补冻是「修意外」，不该拿一条来路不明的记录去冻用户没打算冻的应用
            if (record.frozenAt <= 0L) return@forEach
            if (record.packageName in whitelist) return@forEach
            // 该用户下已经不存在的包（例如分身被卸载）不再补冻，交给扫描时清记录
            if (!AppScanner.installedFor(record.packageName, record.userId)) return@forEach
            val disabled = disabledByUser[record.userId] ?: return@forEach
            // 仍是冻结状态，不用管
            if (record.packageName in disabled) return@forEach

            // 没在冻结状态：只有进程确实停了才补冻，避免打断用户正在用的应用
            val current = snapshot ?: ProcessWatcher.snapshot().also { snapshot = it }
            if (current.isRunning(record.packageName, record.userId)) return@forEach

            if (Freezer.freezeIn(context, record.packageName, record.userId)) {
                refrozen += record
            }
        }
        return refrozen
    }

    /**
     * 修复误伤：只冻结了分身，却把主用户里的同一个应用也禁用了。
     * 判断依据是「没有主用户的冻结记录」——知止自己没记过，就不该是禁用状态。
     */
    fun repairMisFreeze(context: Context): List<String> {
        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return emptyList()

        val records = FrozenStore(context).all()
        val clonePackages = records.filter { it.userId != 0 }.map { it.packageName }.distinct()
        if (clonePackages.isEmpty()) return emptyList()

        val ownedByMain = records.filter { it.userId == 0 }.map { it.packageName }.toSet()
        val disabledMain = disabledPackages(0) ?: return emptyList()

        return clonePackages
            .filter { it !in ownedByMain && it in disabledMain }
            .filter { Freezer.unfreeze(it, 0) }
    }

    /** null 表示查询失败，此时整批跳过，不做任何改动 */
    private fun disabledPackages(userId: Int): Set<String>? {
        val result = ShizukuShell.exec("pm list packages -d --user $userId")
        if (!result.ok) return null
        return result.out.lineSequence()
            .map { it.trim().removePrefix("package:") }
            .filter { it.isNotEmpty() }
            .toSet()
    }
}