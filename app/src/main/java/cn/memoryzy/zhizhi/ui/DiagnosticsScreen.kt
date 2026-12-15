package cn.memoryzy.zhizhi.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.memoryzy.zhizhi.core.AppScanner
import cn.memoryzy.zhizhi.core.Diagnostics
import cn.memoryzy.zhizhi.core.FrozenStore
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 诊断程序里的一屏快照 */
private data class DiagSnapshot(
    val version: String = "-",
    val shizuku: String = "读取中",
    val shizukuOk: Boolean = false,
    val daemon: String = "读取中",
    val daemonOk: Boolean = false,
    val frozen: Int = 0,
    val guarding: Int = 0,
    val users: Int = 0,
    val detail: String = ""
)

/**
 * 诊断程序：把 Shizuku 授权、守护进程、冻结记录这些运行状态摊开给人看，
 * 下面跟一份完整文本，一键复制发出去就能定位问题。
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var snapshot by remember { mutableStateOf<DiagSnapshot?>(null) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        snapshot = null
        snapshot = withContext(Dispatchers.IO) { collect(context) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "诊断程序",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                CopyChip {
                    val text = snapshot?.detail
                    if (text.isNullOrBlank()) {
                        Toast.makeText(context, "还在采集，稍等一下", Toast.LENGTH_SHORT).show()
                    } else {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("知止诊断", text))
                        Toast.makeText(context, "诊断信息已复制", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            DiagLabel("运行状态")
            Spacer(Modifier.height(8.dp))
            DiagCard {
                val s = snapshot
                DiagRow(
                    "Shizuku",
                    s?.shizuku ?: "读取中",
                    highlight = s?.shizukuOk == true
                )
                DiagDivider()
                DiagRow(
                    "守护进程",
                    s?.daemon ?: "读取中",
                    highlight = s?.daemonOk == true
                )
                DiagDivider()
                DiagRow("冻结应用", s?.let { "${it.frozen} 个" } ?: "—")
                DiagDivider()
                DiagRow("守护任务", s?.let { "${it.guarding} 个" } ?: "—")
                DiagDivider()
                DiagRow("设备用户", s?.let { "${it.users} 个" } ?: "—")
                DiagDivider()
                DiagRow("当前版本", "v${s?.version ?: "-"}")
            }

            Spacer(Modifier.height(24.dp))
            DiagLabel("诊断详情")
            Spacer(Modifier.height(8.dp))
            DiagCard {
                val s = snapshot
                if (s == null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "正在采集…",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Text(
                        s.detail.ifBlank { "（空）" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            Spacer(Modifier.height(112.dp))
        }

        // 采集入口做成和首页一样的悬浮按钮：右下角主色实心圆，采集中图标持续旋转
        DiagRefreshFab(
            busy = snapshot == null,
            onClick = { reloadKey++ },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 22.dp, bottom = 40.dp)
        )
    }
}

/** 右下角悬浮刷新：采集中转圈，采完静止 */
@Composable
private fun DiagRefreshFab(busy: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "diagRefresh")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(900, easing = LinearEasing)),
        label = "diagAngle"
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (busy) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.primary
        },
        modifier = modifier.size(58.dp)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = "重新采集",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(26.dp)
                    .rotate(if (busy) angle else 0f)
                    .alpha(if (busy) 0.9f else 1f)
            )
        }
    }
}

private fun collect(context: Context): DiagSnapshot {
    val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "-"

    val binder = runCatching { ShizukuState.binderAlive.value }.getOrDefault(false)
    val ready = runCatching {
        if (ShizukuState.ready()) true else {
            ShizukuState.refresh()
            ShizukuState.ready()
        }
    }.getOrDefault(false)

    val userName = if (!binder) "未连接" else if (!ready) "未授权" else "已授权 · 已连接"
    val daemonOk = if (ready) runCatching { ShellDaemon.isRunning() }.getOrDefault(false) else false

    val frozen = runCatching { FrozenStore(context).all().size }.getOrDefault(0)
    val guarding = runCatching { MonitorStore(context).all().size }.getOrDefault(0)
    val users = runCatching { AppScanner.users().size }.getOrDefault(0)
    val detail = runCatching { Diagnostics.collect(context) }
        .getOrElse { "采集失败：${it.message}" }

    return DiagSnapshot(
        version = version,
        shizuku = userName,
        shizukuOk = ready,
        daemon = when {
            !ready -> "无法检测"
            daemonOk -> "运行中"
            // 守护进程只为「守护任务」服务，没有任务时它本来就不该常驻
            guarding == 0 -> "未运行（无守护任务）"
            else -> "未运行"
        },
        daemonOk = daemonOk,
        frozen = frozen,
        guarding = guarding,
        users = users,
        detail = detail
    )
}

@Composable
private fun CopyChip(onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "复制",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun DiagLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.5.sp,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun DiagCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
    ) {
        content()
    }
}

@Composable
private fun DiagRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            fontSize = 13.5.sp,
            fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal,
            color = if (highlight) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

@Composable
private fun DiagDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp),
        thickness = 0.8.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    )
}