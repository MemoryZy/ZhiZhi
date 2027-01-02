package cn.memoryzy.zhizhi.core

import android.content.Context
import android.util.Base64
import cn.memoryzy.zhizhi.R

/**
 * 通过 Shizuku 在 /data/local/tmp 里跑一个独立的 shell 守护进程。
 *
 * 知止自己的进程（包括前台服务）在国产 ROM 上划掉卡片时会被连带杀掉，
 * 而 shell 守护进程的父进程是 init，跟知止无关，所以即使知止被划掉，
 * 回冻逻辑仍然在跑。App 只负责同步任务列表、读取回冻结果。
 */
object ShellDaemon {

    private const val DIR = "/data/local/tmp/zhizhi"
    private const val SCRIPT = "$DIR/guard.sh"
    private const val TASKS = "$DIR/tasks"
    private const val TASKS_LOCK = "$DIR/tlock"
    private const val GRACE = "$DIR/grace"
    private const val MUST = "$DIR/must"
    private const val RESULTS = "$DIR/results"
    private const val ENABLE = "$DIR/enable"
    private const val SCREEN_OFF_DUE = "$DIR/soff"
    private const val SCREEN_OFF_SECONDS = "$DIR/soffsec"

    /** 任务表内容的定期重写间隔：守护那一侧丢了任务，最多这么久就能补回去 */
    private const val REWRITE_MS = 10_000L

    @Volatile private var installed = false
    @Volatile private var lastPayload = ""
    @Volatile private var lastMustPayload = ""
    @Volatile private var lastCheckAt = 0L
    @Volatile private var lastAlive = false
    @Volatile private var lastWriteAt = 0L
    @Volatile private var lastScreenSeconds = -1

    /** 写入守护脚本（幂等）。脚本换了会重装，并把还在跑旧脚本的守护进程停掉 */
    fun install(context: Context): Boolean {
        if (installed) return true
        val script = runCatching {
            context.resources.openRawResource(R.raw.guard).use { it.readBytes() }.decodeToString()
        }.getOrNull() ?: return false

        // 脚本没变就别动正在跑的守护：知止每次起进程都重装一遍的话，
        // 中途被杀就会留下「旧守护已停、新守护没起来」的空档，待回冻的任务整夜没人管
        val remote = ShizukuShell.exec("cat $SCRIPT 2>/dev/null").out
        if (remote.trim() == script.trim()) {
            ShizukuShell.exec("chmod 755 $SCRIPT 2>/dev/null; true")
            installed = true
            return true
        }

        ShizukuShell.exec("mkdir -p $DIR 2>/dev/null")
        // 旧守护进程可能还在执行旧脚本（例如分身把 userId 当 uid 用），先停掉再换新的
        ShizukuShell.exec(
            "if [ -f $DIR/pid ]; then kill \$(cat $DIR/pid) 2>/dev/null; fi; " +
                "rm -f $DIR/pid; rm -rf $DIR/lock; true"
        )
        if (!writeFile(SCRIPT, script)) return false
        // 是否拉起守护由 sync 决定（它会 touch enable），这里只负责把脚本换成最新
        ShizukuShell.exec("chmod 755 $SCRIPT 2>/dev/null; echo ok")
        lastPayload = ""
        lastAlive = false
        lastCheckAt = 0L
        installed = true
        return true
    }

    /**
     * 同步任务列表，并保证守护进程在跑。
     * 每次只做必要动作：任务变化才写文件，运行状态最多每 4 秒查一次。
     */
    @Synchronized
    fun sync(context: Context, tasks: List<MonitorTask>): Boolean {
        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return false
        if (!installed && !install(context)) return false

        // 每行：包名|用户ID|完整uid|保护到的时间戳(秒)|保留启用的用户列表
        // 用户ID 直接给守护脚本，不让它从 uid 反推；uid 只用来判进程是否还活着。
        // keep 是「知止确实要求冻结」的用户，剩下被连带禁用的用户由脚本恢复。
        val records = FrozenStore(context).all()
        val hidden = HiddenStore(context).all()
        val payload = tasks.joinToString("\n") { task ->
            val uid = ProcessWatcher.uidOf(task.packageName, task.userId) ?: 0
            "${task.packageName}|${task.userId}|$uid|${task.protectUntil / 1000}|${keepUsers(task.packageName, task.userId, records)}"
        }
        if (payload != lastPayload) {
            // 写成功才更新缓存：写失败还记成「已经写过」，之后同样的内容就再也不会重写，
            // 任务在守护那边等于凭空消失，刚解冻的应用会被立刻冻回去
            if (writeTasks(payload)) {
                lastPayload = payload
                lastWriteAt = System.currentTimeMillis()
                lastCheckAt = 0L
                lastAlive = false
            }
        } else if (tasks.isNotEmpty() &&
            System.currentTimeMillis() - lastWriteAt > REWRITE_MS
        ) {
            // 内容没变也定期重写一遍：守护脚本那一侧的文件可能被它自己的提交清掉，
            // 只靠「变化才写」的话任务会一直缺席，应用就再也回不了冻
            if (writeTasks(payload)) lastWriteAt = System.currentTimeMillis()
        }

        // 必须冻结清单：隐藏且曾由知止冻过的应用，默认就该是冻结状态，任务丢了也要由守护补上。
        // 只是被藏起来、从来没有冻结过的应用不算，避免把用户还在用的应用冻掉。
        val frozenKeys = records.map { it.key }.toSet()
        val mustPayload = hidden.filter { it in frozenKeys }.mapNotNull { key ->
            val parts = key.split("@")
            if (parts.size != 2) return@mapNotNull null
            val userId = parts[1].toIntOrNull() ?: return@mapNotNull null
            val packageName = parts[0]
            if (WhitelistStore(context).contains(packageName)) return@mapNotNull null
            val uid = ProcessWatcher.uidOf(packageName, userId) ?: 0
            "$packageName|$userId|$uid|${keepUsers(packageName, userId, records, hidden)}"
        }.joinToString("\n")
        if (mustPayload != lastMustPayload) {
            if (writeFile(MUST, if (mustPayload.isEmpty()) "" else "$mustPayload\n")) {
                lastMustPayload = mustPayload
            }
        }

        // 守护要常驻：即使眼下没有临时解冻的应用，隐藏应用的保冻也需要它盯着。
        // 以前这里在任务清空时删掉 enable 文件，脚本随即退出，之后任何解冻都没人管。
        ShizukuShell.exec("touch $ENABLE")

        // 熄屏回冻的秒数同步给脚本：脚本自己判断屏幕状态并计时，不依赖 App 进程是否活着
        val screenSeconds = if (FreezePrefs.screenOffEnabled(context)) {
            FreezePrefs.screenOffSeconds(context)
        } else {
            0
        }
        if (screenSeconds != lastScreenSeconds) {
            writeFile(SCREEN_OFF_SECONDS, "$screenSeconds\n")
            lastScreenSeconds = screenSeconds
        }

        val now = System.currentTimeMillis()
        if (lastAlive && now - lastCheckAt < 4_000L) return true
        lastCheckAt = now
        lastAlive = isRunning() || startDaemon()
        return lastAlive
    }

    /**
     * 冻结某个包时要保留启用的用户：ColorOS 冻一个用户会连带禁掉同包其它用户，
     * 脚本据此把不该冻的再启用回来。隐藏清单里的同包用户也算「要求冻结」。
     */
    private fun keepUsers(
        packageName: String,
        userId: Int,
        records: List<FrozenRecord>,
        hidden: Set<String> = emptySet()
    ): String = buildSet {
        add(userId)
        records.filter { it.packageName == packageName }.forEach { add(it.userId) }
        hidden.filter { it.startsWith("$packageName@") }
            .mapNotNull { it.substringAfter("@").toIntOrNull() }
            .forEach { add(it) }
    }.joinToString(",")

    /** 读取并清空回冻结果：包名 / 用户 / 是否成功 */
    fun drain(): List<Triple<String, Int, Boolean>> {
        val result = ShizukuShell.exec(
            "if [ -s $RESULTS ]; then mv $RESULTS $RESULTS.tmp; cat $RESULTS.tmp; rm -f $RESULTS.tmp; fi"
        )
        if (!result.ok || result.out.isBlank()) return emptyList()
        return result.out.lines().mapNotNull { raw ->
            val line = raw.trim()
            val parts = line.split('|')
            if (parts.size < 3) return@mapNotNull null
            val userId = parts[1].toIntOrNull() ?: 0
            Triple(parts[0], userId, parts[2].equals("OK", ignoreCase = true))
        }
    }

    /** 守护进程是否存活 */
    fun isRunning(): Boolean {
        val pid = ShizukuShell.exec("cat $DIR/pid 2>/dev/null").out.trim()
        if (pid.isEmpty() || !pid.all { it.isDigit() }) return false
        return ShizukuShell.exec("kill -0 $pid 2>/dev/null && echo 1 || echo 0").out.trim() == "1"
    }

    /** 停止守护进程（任务清空后调用） */
    fun stop() {
        ShizukuShell.exec("rm -f $ENABLE; rm -f $DIR/pid; rm -f $SCREEN_OFF_DUE")
        lastAlive = false
    }

    /**
     * 把熄屏到期时刻（Unix 秒）写给守护脚本。
     * 熄屏后 App 进程会被系统回收，只有脚本还能在设备被唤醒时继续执行。
     */
    fun markScreenOffDue(dueAtSeconds: Long): Boolean {
        return ShizukuShell.exec("echo $dueAtSeconds > $SCREEN_OFF_DUE 2>/dev/null").ok
    }

    fun clearScreenOffDue() {
        ShizukuShell.exec("rm -f $SCREEN_OFF_DUE 2>/dev/null")
    }

    /**
     * 记一条息屏回冻的动作，写到守护目录下，诊断页能一起看到。
     * 闹钟有没有arm、到点有没有跑、冻结成没成都靠它。
     */
    fun appendLog(line: String) {
        if (!ShizukuState.ready()) return
        val safe = line.replace("\"", "").replace("\n", " ")
        runCatching {
            ShizukuShell.exec("echo \"\$(date +%H:%M:%S) $safe\" >> $DIR/soff.log 2>/dev/null; true")
        }
    }

    @Synchronized
    private fun startDaemon(): Boolean {
        // 用 setsid 脱离会话，避免知止进程退出时被一起带走。
        // 起之前把这台机器上所有还在跑的守护都收掉：只按 pid 文件杀一个的话，
        // 历史遗留的那几任会继续跑，两任同时提交任务表就会互相覆盖，
        // 表现成任务表忽有忽无、应用该冻的时候没冻、用着的应用被冻回去
        ShizukuShell.exec(KILL_ALL + "; rm -f $DIR/pid; rm -rf $DIR/lock; cd $DIR || exit 1; " +
            "if command -v setsid >/dev/null 2>&1; then " +
            "setsid sh ./guard.sh >>guard.log 2>&1 </dev/null & " +
            "else sh ./guard.sh >>guard.log 2>&1 </dev/null & fi; echo started")
        Thread.sleep(500)
        return isRunning()
    }

    /** 收掉所有 guard.sh 进程：先 TERM，等它自己退，剩下的强杀 */
    private const val KILL_ALL =
        "_ps() { ps -A -o PID,ARGS 2>/dev/null | awk '/guard[.]sh/ && !/sh -c/ {print $1}'; }; " +
            "_l=\$(_ps); if [ -n \"\$_l\" ]; then for p in \$_l; do kill \$p 2>/dev/null; done; " +
            "_w=0; while [ \$_w -lt 20 ] && [ -n \"\$(_ps)\" ]; do _w=\$((_w + 1)); sleep 0.1; done; " +
            "for p in \$(_ps); do kill -9 \$p 2>/dev/null; done; sleep 0.2; fi"

    private fun writeFile(path: String, content: String): Boolean {
        val encoded = Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP)
        // 同样先写临时文件再改名：守护脚本可能正在读这个文件，读到半截内容会误判
        return ShizukuShell.exec(
            "printf '%s' '$encoded' | base64 -d > $path.new 2>/dev/null && mv -f $path.new $path"
        ).ok
    }

    /**
     * 写任务表：先写临时文件再原子改名，并且与守护脚本共用一把锁。
     *
     * 守护脚本每一轮都会重写这个文件，它随时可能在读；直接覆盖会出现
     * 「读到的内容里没有刚登记的任务」，于是刚解冻的应用被当成没任务而冻回去。
     */
    private fun writeTasks(payload: String): Boolean {
        val content = if (payload.isEmpty()) "" else "$payload\n"
        val encoded = Base64.encodeToString(content.toByteArray(), Base64.NO_WRAP)
        return ShizukuShell.exec(
            "_lk=0; while [ \"\$_lk\" -lt 40 ]; do " +
                "if mkdir $TASKS_LOCK 2>/dev/null; then break; fi; " +
                "\$_lk=\$((_lk + 1)); sleep 0.1; done; " +
                "printf '%s' '$encoded' | base64 -d > $TASKS.new 2>/dev/null && " +
                "mv -f $TASKS.new $TASKS; " +
                "rmdir $TASKS_LOCK 2>/dev/null; true"
        ).ok
    }

    /**
     * 登记「刚解冻」的宽限期：守护脚本在这段时间里不会用保冻清单把它冻回去，
     * 任务表哪怕出现一瞬间的空档也不会误杀。
     */
    fun grace(packageName: String, userId: Int, seconds: Long) {
        if (!ShizukuState.ready()) return
        val until = System.currentTimeMillis() / 1000 + seconds
        runCatching {
            ShizukuShell.exec(
                "printf '%s|%s|%s\\n' '$packageName' '$userId' '$until' >> $GRACE 2>/dev/null; true"
            )
        }
    }
}