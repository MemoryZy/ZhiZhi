package cn.memoryzy.zhizhi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import cn.memoryzy.zhizhi.core.AppLauncher
import cn.memoryzy.zhizhi.core.AppScanner
import cn.memoryzy.zhizhi.core.Freezer
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.LaunchProtect
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.MonitorTask
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.core.baseLabel
import cn.memoryzy.zhizhi.service.ReFreezeService
import cn.memoryzy.zhizhi.ui.theme.ThemePrefs
import cn.memoryzy.zhizhi.ui.theme.ZhizhiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 快捷方式的中转页：解冻 -> 打开目标应用 -> 登记守护任务 -> 自行结束。
 * 整页铺开的一屏提示（不是浮在遮罩上的弹窗），告诉用户「正在启动」。
 */
class ShortcutLaunchActivity : ComponentActivity() {

    private var statusText by mutableStateOf("正在启动…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val packageName = intent?.getStringExtra(EXTRA_PACKAGE)
        val userId = intent?.getIntExtra(EXTRA_USER, 0) ?: 0
        val label = intent?.getStringExtra(EXTRA_LABEL) ?: packageName

        if (packageName.isNullOrBlank()) {
            finish()
            return
        }

        val shownAt = SystemClock.elapsedRealtime()
        showHint(packageName, label ?: packageName)

        val appContext = applicationContext
        lifecycleScope.launch {
            val missing = withContext(Dispatchers.IO) {
                if (!ShizukuState.ready()) {
                    statusText = "正在连接 Shizuku…"
                    ShizukuState.refresh()
                }
                if (!ShizukuState.ready()) return@withContext false
                // 该用户下包已经被卸载（典型：分身删了，主应用还在）——不能拿 --user 去兜底，
                // 否则系统会退回到主用户，点分身的快捷方式却打开了主应用。
                if (!AppScanner.installedFor(packageName, userId)) {
                    FrozenStore(appContext).remove(packageName, userId)
                    val store = MonitorStore(appContext)
                    store.remove(packageName, userId)
                    ShellDaemon.sync(appContext, store.all())
                    true
                } else {
                    false
                }
            }
            if (missing) {
                val name = baseLabel(label ?: packageName)
                val text = if (userId != 0) "「$name」分身已卸载，快捷方式已失效，请删除桌面图标"
                else "「$name」已卸载，快捷方式已失效，请删除桌面图标"
                Toast.makeText(appContext, text, Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            statusText = "正在解冻…"
            val opened = withContext(Dispatchers.IO) {
                if (!ShizukuState.ready()) {
                    ShizukuState.refresh()
                }
                if (!ShizukuState.ready()) return@withContext false

                val store = MonitorStore(appContext)
                // 先登记保护窗再解冻，守护脚本才不会在冷启动的空档里把它冻回去
                LaunchProtect.arm(appContext, store, packageName, userId, label ?: packageName)
                var unfrozen = false
                var launched = false
                for (attempt in 0 until LAUNCH_TRIES) {
                    if (!unfrozen) unfrozen = Freezer.unfreezeForLaunch(packageName, userId)
                    if (unfrozen && AppLauncher.launch(packageName, userId)) {
                        launched = true
                        break
                    }
                    runCatching { Thread.sleep(400) }
                }
                if (!launched) {
                    LaunchProtect.disarm(appContext, store, packageName, userId)
                    ShellDaemon.appendLog(
                        "shortcut fail $packageName: unfrozen=$unfrozen launched=$launched"
                    )
                    return@withContext false
                }

                // 注意：这里不清 FrozenStore。临时解冻只是「当前可用」，
                // 它仍然属于「知止冻结过的应用」，回冻后还要按冻结态展示。
                store.upsert(
                    MonitorTask(
                        packageName = packageName,
                        userId = userId,
                        label = label ?: packageName,
                        protectUntil = System.currentTimeMillis() + LaunchProtect.INITIAL_MS
                    )
                )
                // 先把 shell 守护进程拉起来，再挂前台服务；这样即使知止立刻被划掉，守护仍在
                ShellDaemon.sync(appContext, store.all())
                ReFreezeService.start(appContext)
                // 等目标应用起来再收紧保护，别拖住中转页
                Thread { runCatching { LaunchProtect.watch(appContext, packageName, userId) } }
                    .apply { isDaemon = true }
                    .start()
                true
            }

            if (!opened) {
                val who = if (userId != 0) "分身" else "应用"
                Toast.makeText(
                    appContext,
                    "${baseLabel(label ?: packageName)}${who}打开失败，请确认 Shizuku 仍在运行",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                statusText = "已启动，正在跳转…"
            }

            // 页面至少停留一小会儿，太快闪过反而像闪屏
            val elapsed = SystemClock.elapsedRealtime() - shownAt
            if (elapsed < MIN_VISIBLE_MS) delay(MIN_VISIBLE_MS - elapsed)
            finish()
        }
    }

    /**
     * 整页版启动提示：满屏主题底色，上方是小小的「知止」落款，
     * 中部目标应用图标与名称，底部一行状态；没有卡片、没有遮罩、没有描边。
     */
    private fun showHint(packageName: String, label: String) {
        setContent {
            val appearance by ThemePrefs.state.collectAsState()
            val darkTheme = when (appearance.mode) {
                ThemePrefs.MODE_LIGHT -> false
                ThemePrefs.MODE_DARK -> true
                else -> isSystemInDarkTheme()
            }
            ZhizhiTheme(darkTheme = darkTheme, packKey = appearance.packKey) {
                val context = LocalContext.current
                val icon = remember(packageName) {
                    runCatching {
                        val drawable = context.packageManager.getApplicationIcon(packageName)
                        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 108
                        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 108
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        drawable.setBounds(0, 0, w, h)
                        drawable.draw(Canvas(bitmap))
                        bitmap.asImageBitmap()
                    }.getOrNull()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // 顶部落款
                        Spacer(Modifier.height(54.dp))
                        Text(
                            text = "知止",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 3.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                        )

                        // 中部：目标应用
                        Spacer(Modifier.weight(1f))
                        if (icon != null) {
                            Image(
                                bitmap = icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Spacer(Modifier.height(22.dp))
                        }
                        Text(
                            text = baseLabel(label),
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "已冻结 · 启动时临时解冻",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )

                        // 底部：转圈 + 状态
                        Spacer(Modifier.weight(1f))
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = statusText,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(92.dp))
                    }

                    // 页面底部的细进度条：整页在「跑」，不是弹窗在转
                    LinearProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        trackColor = Color.Transparent
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_USER = "extra_user"
        const val EXTRA_LABEL = "extra_label"

        /** 页面最短可见时长，避免一闪而过 */
        private const val MIN_VISIBLE_MS = 520L

        /** 解冻与拉起各试几轮：包状态刚切换时第一次往往拉不起来 */
        private const val LAUNCH_TRIES = 3
    }
}
