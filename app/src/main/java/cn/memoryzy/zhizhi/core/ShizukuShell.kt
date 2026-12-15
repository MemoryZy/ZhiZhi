package cn.memoryzy.zhizhi.core

import android.os.ParcelFileDescriptor
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

/**
 * 通过 Shizuku 以 shell 身份执行命令。
 * 所有方法都必须在子线程调用（会阻塞等待进程结束）。
 */
object ShizukuShell {

    data class Result(val code: Int, val out: String, val err: String) {
        val ok: Boolean get() = code == 0
        fun text(): String = (out + "\n" + err).trim()
        fun failedWith(reason: String): Boolean = text().contains(reason, ignoreCase = true)
    }

    fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun exec(command: String): Result = exec(arrayOf("sh", "-c", command))

    fun exec(cmd: Array<String>): Result {
        if (!binderAlive()) return Result(-1, "", "Shizuku 未连接")
        return try {
            val binder = Shizuku.getBinder() ?: return Result(-1, "", "Shizuku 未连接")
            val service = IShizukuService.Stub.asInterface(binder)
                ?: return Result(-1, "", "Shizuku 服务不可用")
            val process = service.newProcess(cmd, null, null)
                ?: return Result(-1, "", "无法创建 Shell 进程")

            val out = arrayOf("")
            val err = arrayOf("")
            val outReader = Thread { out[0] = readAll(process.inputStream) }.apply {
                isDaemon = true
                start()
            }
            val errReader = Thread { err[0] = readAll(process.errorStream) }.apply {
                isDaemon = true
                start()
            }

            outReader.join(12_000)
            errReader.join(2_000)

            val code = runCatching { process.waitFor() }.getOrDefault(-1)
            Result(code, out[0], err[0])
        } catch (t: Throwable) {
            Result(-1, "", t.message ?: "命令执行失败")
        }
    }

    private fun readAll(descriptor: ParcelFileDescriptor?): String {
        if (descriptor == null) return ""
        return runCatching {
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
                stream.readBytes().decodeToString()
            }
        }.getOrDefault("")
    }
}