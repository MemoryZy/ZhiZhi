package cn.memoryzy.zhizhi

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.app.ActivityCompat
import cn.memoryzy.zhizhi.core.HiddenGuard
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.RecentsHide
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.service.ReFreezeService
import cn.memoryzy.zhizhi.ui.HomeScreen
import cn.memoryzy.zhizhi.ui.HomeViewModel
import cn.memoryzy.zhizhi.ui.theme.ThemePrefs
import cn.memoryzy.zhizhi.ui.theme.ZhizhiTheme

class MainActivity : ComponentActivity() {

    private val homeViewModel: HomeViewModel by viewModels()
    private var guardCheck = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ShizukuState.init()
        ThemePrefs.ensure(this)
        requestNotificationPermission()

        setContent {
            val appearance by ThemePrefs.state.collectAsState()
            val darkTheme = when (appearance.mode) {
                ThemePrefs.MODE_LIGHT -> false
                ThemePrefs.MODE_DARK -> true
                else -> isSystemInDarkTheme()
            }
            ZhizhiTheme(darkTheme = darkTheme, packKey = appearance.packKey) {
                HomeScreen(viewModel = homeViewModel)
            }
        }

        excludeEdgeGestures()
    }

    /**
     * 手势导航下，左缘右滑会被系统当成「返回」，应用拿不到这段手势。
     * 这里把左边一小条从系统手势区里排除，右滑拉侧边栏才竞争得过返回手势。
     */
    private fun excludeEdgeGestures() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val edgeWidth = (24 * resources.displayMetrics.density).toInt()
        val decor = window.decorView
        decor.addOnLayoutChangeListener { view, _, top, _, bottom, _, _, _, _ ->
            runCatching {
                view.systemGestureExclusionRects = listOf(
                    android.graphics.Rect(0, top, edgeWidth, bottom)
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuState.refresh()
        RecentsHide.apply(this)
        ensureGuardAlive()
        // 异步自检冻结状态：有「没冻住且进程已停」的就补冻
        homeViewModel.auditOnOpen()
    }

    /** 知止曾被划掉过的话，这里把 shell 守护进程重新拉起来 */
    private fun ensureGuardAlive() {
        if (guardCheck) return
        guardCheck = true
        Thread {
            runCatching {
                if (!ShizukuState.ready()) {
                    Thread.sleep(600)
                    ShizukuState.refresh()
                }
                if (!ShizukuState.ready()) return@runCatching
                val store = MonitorStore(this)
                val tasks = store.all()
                // 无任务也要同步：守护常驻，隐藏应用的保冻清单靠它维持
                ShellDaemon.sync(this, tasks)
                if (tasks.isNotEmpty()) ReFreezeService.start(this)
                // 打开知止时顺手补冻：隐藏应用如果被放开了，这里立刻冻回去
                HiddenGuard.enforce(this)
            }
            guardCheck = false
        }.apply { isDaemon = true }.start()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                1001
            )
        }
    }
}