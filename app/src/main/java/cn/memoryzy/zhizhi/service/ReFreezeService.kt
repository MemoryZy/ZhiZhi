package cn.memoryzy.zhizhi.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cn.memoryzy.zhizhi.MainActivity
import cn.memoryzy.zhizhi.R
import cn.memoryzy.zhizhi.core.AliasStore
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.Freezer
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.HiddenStore
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.MonitorTask
import cn.memoryzy.zhizhi.core.ProcessWatcher
import cn.memoryzy.zhizhi.core.RecentsProbe
import cn.memoryzy.zhizhi.core.ScreenOffScheduler
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.core.WhitelistStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 守护服务：只做「同步任务 + 收集回冻结果 + 通知」。
 *
 * 真正的进程轮询跑在 Shizuku 拉起的 shell 守护进程里（见 ShellDaemon），
 * 所以这个服务被划掉、甚至知止整个进程被杀，回冻依然会执行；下次打开知止时
 * 会补齐结果并重启守护进程。
 */
class ReFreezeService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: MonitorStore
    private lateinit var frozenStore: FrozenStore
    private var loopJob: Job? = null
    /** 上一轮判定「进程已结束」的任务，用来防 ps 抖动误冻 */
    private var pendingGone: Set<String> = emptySet()
    /** 上一轮判定「卡片已划掉但进程还挂着」的任务，同样要两轮确认 */
    private var pendingSwiped: Set<String> = emptySet()
    /** 再上一轮的判定结果：卡片消失要连续三轮都成立才动手 */
    private var pendingSwipedPrev: Set<String> = emptySet()
    /** 更早一轮的判定结果：连续四轮都成立才动手，避免系统切换任务的瞬间误判 */
    private var pendingSwipedPrev2: Set<String> = emptySet()
    /** 连续冻结失败的次数，超过上限才放弃任务，避免一次偶发失败就再也不冻 */
    private val failures = HashMap<String, Int>()
    private var lastFallbackAt = 0L
    private var lastWatchdogAt = 0L
    /** 最近一次熄屏的时刻（elapsedRealtime），0 表示屏幕是亮的 */
    private var screenOffAt = 0L
    /** 本次熄屏是否已经强制回冻过，避免每轮循环重复扫 */
    private var screenSwept = false

    // 熄屏回冻靠动态注册：SCREEN_OFF 不在隐式广播豁免名单里，静态注册收不到
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOffAt = SystemClock.elapsedRealtime()
                    screenSwept = false
                    // 熄屏后系统很快进入休眠，轮询会被挂起，改由闹钟负责到点唤醒
                    if (store.all().isNotEmpty()) ScreenOffScheduler.arm(this@ReFreezeService)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenOffAt = 0L
                    screenSwept = false
                    ScreenOffScheduler.cancel(this@ReFreezeService)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = MonitorStore(this)
        frozenStore = FrozenStore(this)
        ensureChannels(this)
        registerScreenReceiver()
        startAsForeground(visibleTaskCount())
        // 服务被系统重启时屏幕可能已经是黑的，收不到 SCREEN_OFF，这里补一次
        if (getSystemService(PowerManager::class.java)?.isInteractive == false && store.all().isNotEmpty()) {
            screenOffAt = SystemClock.elapsedRealtime()
            ScreenOffScheduler.arm(this)
        }
        // 还有守护任务就先挂上心跳闹钟：进程和守护脚本都被掐掉时，靠它把流程接回来
        ScreenOffScheduler.armWatch(this)
        startLoop()
    }

    private fun registerScreenReceiver() {
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground(visibleTaskCount())
        if (loopJob?.isActive != true) startLoop()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    /** 通知栏只统计未隐藏的临时解冻应用，隐藏应用的动态不对外显示 */
    private fun visibleTaskCount(): Int = runCatching {
        val hidden = HiddenStore(this).all()
        store.all().count { it.key !in hidden }
    }.getOrDefault(0)

    private fun startAsForeground(count: Int) {
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildProgressNotification(this, count),
                foregroundType()
            )
        }
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    private fun startLoop() {
        loopJob?.cancel()
        loopJob = scope.launch {
            var idleRounds = 0
            var shownCount = -1
            while (isActive) {
                if (!ShizukuState.ready()) {
                    ShizukuState.refresh()
                    if (!ShizukuState.ready()) {
                        delay(2_000)
                        continue
                    }
                }

                val tasks = store.all()
                if (tasks.isEmpty()) {
                    // 没有临时解冻的应用也要同步一次：隐藏应用的保冻清单靠这一步写给守护，
                    // 守护进程更不能在这里停掉，否则之后任何解冻都没人看着
                    ShellDaemon.sync(this@ReFreezeService, tasks)
                    idleRounds++
                    if (idleRounds >= 3) {
                        stopSelf()
                        break
                    }
                    delay(1_200)
                    continue
                }
                idleRounds = 0

                ShellDaemon.sync(this@ReFreezeService, tasks)

                var changed = false
                ShellDaemon.drain().forEach { (packageName, userId, ok) ->
                    val task = tasks.firstOrNull {
                        it.packageName == packageName && it.userId == userId
                    } ?: return@forEach
                    val key = task.key
                    if (ok) {
                        store.remove(packageName, userId)
                        frozenStore.add(task)
                        failures.remove(key)
                        notifyResult(task, ok)
                        changed = true
                    } else {
                        // 冻结可能只是偶发失败（shell 忙、包状态正在切换）：
                        // 留着重试，连续失败到上限才放弃，否则任务一删就再也没人冻它
                        if (WhitelistStore(this@ReFreezeService).contains(packageName)) {
                            store.remove(packageName, userId)
                            failures.remove(key)
                            changed = true
                            return@forEach
                        }
                        val tries = (failures[key] ?: 0) + 1
                        failures[key] = tries
                        if (tries >= MAX_FREEZE_TRIES) {
                            store.remove(packageName, userId)
                            failures.remove(key)
                            notifyResult(task, false)
                        } else {
                            store.upsert(task.copy(protectUntil = System.currentTimeMillis() + 3_000L))
                        }
                        changed = true
                    }
                }

                // 守护进程万一没起来，或者任务搁了太久还没被处理，服务自己兜一层：
                // 只处理「连续两轮都确认进程已结束」的任务
                if (!changed && SystemClock.elapsedRealtime() - lastFallbackAt > 4_000L) {
                    lastFallbackAt = SystemClock.elapsedRealtime()
                    val stale = tasks.any { it.protectUntil + STALE_TASK_MS < System.currentTimeMillis() }
                    if ((stale || !ShellDaemon.isRunning()) && freezeDeadTasks(tasks)) changed = true
                }

                // 卡片已划掉但进程还挂着（缓存进程）：守护脚本可能被 ROM 掐掉或卡住，
                // 这里由服务自己复查最近任务，补上回冻
                if (!changed && SystemClock.elapsedRealtime() - lastWatchdogAt > 4_000L) {
                    lastWatchdogAt = SystemClock.elapsedRealtime()
                    if (freezeSwipedTasks(tasks)) changed = true
                }

                // 熄屏回冻：到点后不管应用进程还在不在，直接把临时解冻的应用冻回去
                if (!changed && screenOffDue()) {
                    if (freezeAllForScreenOff(tasks)) changed = true
                }

                val count = visibleTaskCount()
                if (changed || count != shownCount) {
                    shownCount = count
                    startAsForeground(count)
                }

                delay(1_200)
            }
        }
    }

    /**
     * 守护脚本没跑起来时的兜底回冻：按进程是否还在做判断。
     * 只认「连续两轮都判定已结束」的任务，避免 ps 偶发失败导致误冻。
     */
    private fun freezeDeadTasks(tasks: List<MonitorTask>): Boolean {
        if (!ShizukuState.ready()) return false
        val now = System.currentTimeMillis()
        val candidates = tasks.filter { it.protectUntil < now }
        if (candidates.isEmpty()) {
            pendingGone = emptySet()
            return false
        }

        val snapshot = ProcessWatcher.snapshot()
        if (!snapshot.valid) return false
        // 前台能确认时就以前台为准：正在用的应用哪怕 ps 一时看不到，也不许冻
        val top = RecentsProbe.topPackage()

        val gone = candidates
            .filterNot { snapshot.isRunning(it.packageName, it.userId) }
            .filter { it.packageName != top }
            .map { it.key }
            .toSet()
        val confirmed = gone intersect pendingGone
        pendingGone = gone
        if (confirmed.isEmpty()) return false

        var changed = false
        candidates.filter { it.key in confirmed }.forEach { task ->
            if (Freezer.freezeIn(this, task.packageName, task.userId)) {
                store.remove(task.packageName, task.userId)
                frozenStore.add(task)
                notifyResult(task, true)
            } else {
                notifyResult(task, false)
            }
            changed = true
        }
        return changed
    }

    /**
     * 卡片已划掉、进程还留着的兜底回冻。
     *
     * 守护脚本负责这条判断，但它在部分机型上会被 Shizuku 断开、或者 dumpsys 卡住而失联；
     * 服务这边用同样的口径复查一次：进程还在、最近任务里已经没有它、也不是当前前台，
     * 就该冻。同样只认「连续两轮都成立」，避免 dumpsys 抖动把正在用的应用冻掉。
     */
    private fun freezeSwipedTasks(tasks: List<MonitorTask>): Boolean {
        if (tasks.isEmpty()) return false
        if (!ShizukuState.ready()) return false
        val now = System.currentTimeMillis()
        // 刚打开的头 10 秒交给守护脚本，超过还没处理说明它没跟上，这边接手
        val candidates = tasks.filter { it.protectUntil + 10_000L < now }
        if (candidates.isEmpty()) {
            pendingSwiped = emptySet()
            pendingSwipedPrev = emptySet()
            pendingSwipedPrev2 = emptySet()
            return false
        }

        val snapshot = ProcessWatcher.snapshot()
        if (!snapshot.valid) return false
        val recents = RecentsProbe.visiblePackages() ?: return false
        // 取不到「谁在前台」就整批放弃：这时候「不在前台」不能作为冻结依据，
        // 否则正在使用的应用会被误冻
        val top = RecentsProbe.topPackage() ?: return false
        // 后台隐藏的应用本来就没有卡片可划，最近任务里看不到是常态，不能据此回冻
        val excludedOnly = RecentsProbe.excludedOnlyPackages()

        val swiped = candidates
            .filter { task ->
                task.packageName !in excludedOnly &&
                    snapshot.isRunning(task.packageName, task.userId) &&
                    task.packageName !in recents &&
                    task.packageName != top
            }
            .map { it.key }
            .toSet()
        // 卡片消失要连续四轮都成立才动手：dumpsys 抖动、系统切换任务时都会短暂取不到卡片
        val confirmed = swiped intersect pendingSwiped intersect pendingSwipedPrev intersect pendingSwipedPrev2
        pendingSwipedPrev2 = pendingSwipedPrev
        pendingSwipedPrev = pendingSwiped
        pendingSwiped = swiped
        if (confirmed.isEmpty()) return false

        var changed = false
        candidates.filter { it.key in confirmed }.forEach { task ->
            if (freezeTask(task)) changed = true
        }
        return changed
    }

    /** 冻一条任务：成功即落记录并撤任务，失败留到下一轮重试，连续失败到上限才放弃 */
    private fun freezeTask(task: MonitorTask): Boolean {
        // 白名单的应用本来就不该冻：直接收摊，别让它反复失败刷提示
        if (WhitelistStore(this).contains(task.packageName)) {
            store.remove(task.packageName, task.userId)
            failures.remove(task.key)
            return true
        }
        if (Freezer.freezeIn(this, task.packageName, task.userId)) {
            store.remove(task.packageName, task.userId)
            frozenStore.add(task)
            failures.remove(task.key)
            notifyResult(task, true)
            return true
        }
        val tries = (failures[task.key] ?: 0) + 1
        failures[task.key] = tries
        if (tries >= MAX_FREEZE_TRIES) {
            store.remove(task.packageName, task.userId)
            failures.remove(task.key)
            notifyResult(task, false)
        }
        return true
    }

    /** 熄屏时长是否已经够、并且屏幕确实还黑着 */
    private fun screenOffDue(): Boolean {
        if (screenSwept) return false
        if (!FreezePrefs.screenOffEnabled(this)) return false
        val seconds = FreezePrefs.screenOffSeconds(this)
        if (seconds <= 0) return false
        if (screenOffAt <= 0L) return false
        val power = getSystemService(PowerManager::class.java)
        if (power?.isInteractive == true) return false
        return SystemClock.elapsedRealtime() - screenOffAt >= seconds * 1000L
    }

    /**
     * 熄屏到点：一次性把还在等的任务全部冻掉。
     * 与「进程结束再冻」不同，这里不看进程状态——屏幕都熄了，用户已经不在用它了。
     */
    private fun freezeAllForScreenOff(tasks: List<MonitorTask>): Boolean {
        if (tasks.isEmpty()) return false
        // Shizuku 还没就绪就先别动手，下一轮还能再试
        if (!ShizukuState.ready()) ShizukuState.refresh()
        if (!ShizukuState.ready()) return false
        val changed = ScreenOffFreezer.freezeAll(this)
        // 全部冻干净了才撤闹钟：只冻掉一部分时留着，下一轮和重试闹钟继续补，
        // 先撤后冻的话一次偶发失败就等于整夜不再尝试
        if (!ScreenOffFreezer.hasPending(this)) {
            screenSwept = true
            ScreenOffScheduler.cancel(this)
            ScreenOffScheduler.cancelWatch(this)
        }
        return changed
    }

    private fun notifyResult(task: MonitorTask, ok: Boolean, reason: String? = null, silent: Boolean = false) {
        notifyResult(this, task, ok, reason, silent)
    }

    companion object {
        private const val NOTIFICATION_ID = 4310
        private const val CHANNEL_GUARD = "zn_guard"
        private const val CHANNEL_RESULT = "zn_result"
        /** 同一条任务连续冻结失败这么多次才放弃 */
        private const val MAX_FREEZE_TRIES = 5
        /** 任务搁这么久还没被处理，就当守护脚本没跟上，改由服务兜底 */
        private const val STALE_TASK_MS = 120_000L

        internal fun buildProgressNotification(context: Context, count: Int): Notification {
            val text = if (count > 0) {
                "$count 个临时解冻应用，关闭后自动冻结"
            } else {
                "正在等待临时解冻的应用"
            }
            return NotificationCompat.Builder(context, CHANNEL_GUARD)
                .setSmallIcon(R.drawable.ic_stat_pause)
                .setContentTitle("知止守护中")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(contentIntent(context))
                .build()
        }

        internal fun notifyResult(
            context: Context,
            task: MonitorTask,
            ok: Boolean,
            reason: String? = null,
            silent: Boolean = false
        ) {
            // 已隐藏的应用不打扰：回冻结果不进入通知栏，只在应用内隐藏列表体现
            val hidden = runCatching { HiddenStore(context).all().contains(task.key) }
                .getOrDefault(false)
            if (hidden) return
            val name = displayNameOf(context, task)
            val detail = reason?.let { "（$it）" } ?: ""
            val text = when {
                ok && reason != null -> "$name $reason 后已恢复冻结"
                ok -> "$name 已关闭，已恢复冻结"
                else -> "$name 已关闭，但冻结失败"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_RESULT)
                .setSmallIcon(R.drawable.ic_stat_pause)
                .setContentTitle(if (ok) "已重新冻结$detail" else "回冻失败")
                .setContentText(text)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(contentIntent(context))
            if (silent) builder.setSilent(true)
            val notification = builder.build()
            runCatching {
                NotificationManagerCompat.from(context)
                    .notify((task.key + ok).hashCode(), notification)
            }
        }

        /**
         * 通知里的应用名：优先用用户在应用内起的自定义名称，没改过就用应用原名称。
         * 任务里存的是解冻当时的名称，这里现查一次，改名后即时生效。
         */
        private fun displayNameOf(context: Context, task: MonitorTask): String {
            val custom = runCatching { AliasStore(context).get(task.packageName, task.userId)?.name }
                .getOrNull()
                ?.trim()
                .orEmpty()
            if (custom.isNotEmpty()) {
                return if (task.userId != 0) "$custom · 分身" else custom
            }
            return task.label
        }

        /** 点通知回到应用主页；已经在后台就把原任务调到前台，不重建界面 */
        private fun contentIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_GUARD) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_GUARD, "后台守护", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "临时解冻应用的守护状态"
                        setShowBadge(false)
                    }
                )
            }
            if (manager.getNotificationChannel(CHANNEL_RESULT) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_RESULT, "重新冻结提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "应用关闭并被重新冻结时提醒"
                    }
                )
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, ReFreezeService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ReFreezeService::class.java)) }
        }
    }
}