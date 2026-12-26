package cn.memoryzy.zhizhi.core

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 现场诊断信息：把「知止认为的冻结/守护状态」和「设备实际状态」一次性抓下来。
 * 出了问题让用户复制这段文本发过来，比盲猜强。
 */
object Diagnostics {

    private const val SOFF = "/data/local/tmp/zhizhi/soff"
    private const val SOFF_SECONDS = "/data/local/tmp/zhizhi/soffsec"
    private const val SOFF_LOG = "/data/local/tmp/zhizhi/soff.log"

    private fun at(epochSeconds: Long): String =
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(epochSeconds * 1000))


    fun collect(context: Context): String {
        if (!ShizukuState.ready()) ShizukuState.refresh()
        val sb = StringBuilder()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("== 知止诊断 $time ==")
        sb.appendLine("shizuku=" + ShizukuState.ready())
        sb.appendLine("users=" + AppScanner.users().joinToString { "${it.id}:${it.name}" })

        val records = FrozenStore(context).all()
        sb.appendLine()
        sb.appendLine("[白名单 ${WhitelistStore(context).all().size}]")
        WhitelistStore(context).all().forEach { (pkg, label) ->
            sb.appendLine("  $pkg label=$label")
        }

        sb.appendLine()
        sb.appendLine("[冻结记录 ${records.size}]")
        records.forEach { r ->
            val enabled = Freezer.isEnabled(r.packageName, r.userId)
            sb.appendLine("  ${r.key} label=${r.label} clone=${r.isClone} enabled=$enabled")
        }

        val tasks = MonitorStore(context).all()
        sb.appendLine()
        sb.appendLine("[守护任务 ${tasks.size}]")
        tasks.forEach { t ->
            val uid = ProcessWatcher.uidOf(t.packageName, t.userId)
            sb.appendLine("  ${t.key} uid=$uid label=${t.label}")
            sb.appendLine("    running=${ProcessWatcher.isRunning(t.packageName, t.userId)}")
        }

        sb.appendLine()
        sb.appendLine("[守护进程]")
        sb.appendLine("  pidFile=" + ShizukuShell.exec("cat /data/local/tmp/zhizhi/pid 2>/dev/null").out.trim())
        sb.appendLine("  running=" + ShellDaemon.isRunning())
        sb.appendLine("  tasksFile=")
        ShizukuShell.exec("cat /data/local/tmp/zhizhi/tasks 2>/dev/null").out
            .lines().filter { it.isNotBlank() }.forEach { sb.appendLine("    $it") }

        sb.appendLine()
        sb.appendLine("[息屏回冻]")
        val power = context.getSystemService(android.os.PowerManager::class.java)
        sb.appendLine("  enabled=" + FreezePrefs.screenOffEnabled(context) +
            " seconds=" + FreezePrefs.screenOffSeconds(context) +
            " screenOn=" + (power?.isInteractive ?: true))
        val soff = ShizukuShell.exec("cat $SOFF 2>/dev/null").out.trim()
        val soffAt = soff.toLongOrNull()
        sb.appendLine("  soff=" + soff + (soffAt?.let { " (" + at(it) + ")" } ?: ""))
        sb.appendLine("  soffsec=" + ShizukuShell.exec("cat $SOFF_SECONDS 2>/dev/null").out.trim())

        sb.appendLine()
        sb.appendLine("[soff.log 末 30 行]")
        ShizukuShell.exec("tail -n 30 $SOFF_LOG 2>/dev/null").out
            .lines().filter { it.isNotBlank() }.forEach { sb.appendLine("  $it") }

        sb.appendLine()
        sb.appendLine("[guard.log 末 40 行]")
        ShizukuShell.exec("tail -n 40 /data/local/tmp/zhizhi/guard.log 2>/dev/null").out
            .lines().filter { it.isNotBlank() }.forEach { sb.appendLine("  $it") }

        sb.appendLine()
        sb.appendLine("[uid 抽样]")
        sb.appendLine("  " + ShizukuShell.exec("ps -A -o UID 2>/dev/null | tail -n +2 | sort -u | tr '\\n' ' '").out.trim())

        // 同时落一份到 /data/local/tmp，方便用 adb 直接取，不用来回复制粘贴
        val encoded = android.util.Base64.encodeToString(
            sb.toString().toByteArray(),
            android.util.Base64.NO_WRAP
        )
        ShizukuShell.exec(
            "printf '%s' '$encoded' | base64 -d > /data/local/tmp/zhizhi/diag.txt 2>/dev/null"
        )

        return sb.toString()
    }
}