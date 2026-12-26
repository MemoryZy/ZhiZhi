package cn.memoryzy.zhizhi.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.memoryzy.zhizhi.R
import cn.memoryzy.zhizhi.core.Backup
import cn.memoryzy.zhizhi.core.FreezePrefs
import cn.memoryzy.zhizhi.core.FrozenAudit
import cn.memoryzy.zhizhi.core.Poem
import cn.memoryzy.zhizhi.core.RecentsHide
import cn.memoryzy.zhizhi.ui.theme.AllThemePacks
import cn.memoryzy.zhizhi.ui.theme.ThemePrefs
import cn.memoryzy.zhizhi.ui.theme.TitleFont
import cn.memoryzy.zhizhi.ui.theme.themePackFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 侧边栏内容：字标、诗句、外观与工具入口全在这里。
 * 排版沿用「知鱼」的抽屉——字标与诗句居上，下面是几行条目，靠细线分隔，不铺卡片底。
 */
@Composable
fun DrawerPanel(
    poem: Poem,
    showSystem: Boolean,
    onToggleShowSystem: (Boolean) -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenScheme: () -> Unit,
    onDataChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val appearance by ThemePrefs.state.collectAsState()
    val scope = rememberCoroutineScope()

    var showModeDialog by remember { mutableStateOf(false) }
    var showPackDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showPoemDialog by remember { mutableStateOf(false) }
    var showScreenOffDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var screenOffEnabled by remember { mutableStateOf(FreezePrefs.screenOffEnabled(context)) }
    var backgroundHidden by remember { mutableStateOf(FreezePrefs.backgroundHidden(context)) }
    var screenOffMinutes by remember { mutableStateOf(FreezePrefs.screenOffInMinutes(context)) }
    // 分钟和秒各记一份：来回切单位时，各自填过的数字都还在
    var minuteValue by remember { mutableStateOf(FreezePrefs.minutesValue(context)) }
    var secondValue by remember { mutableStateOf(FreezePrefs.secondsValue(context)) }
    val shownValue = if (screenOffMinutes) minuteValue else secondValue

    // 弹窗里直接输入的文本（按当前单位），提交后落到对应单位的那一份记忆里
    var valueInput by remember { mutableStateOf(shownValue.toString()) }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(shownValue) {
        if (valueInput.toIntOrNull() != shownValue) valueInput = shownValue.toString()
    }

    /** 写进当前单位那一份记忆 */
    fun applyValue(value: Int) {
        if (screenOffMinutes) {
            minuteValue = value
            FreezePrefs.setMinutesValue(context, value)
        } else {
            secondValue = value
            FreezePrefs.setSecondsValue(context, value)
        }
    }

    /** 收成一个合法值：空或非法退回当前值，越界夹到该单位的区间内 */
    fun commitValue() {
        val lower = if (screenOffMinutes) FreezePrefs.MIN_MINUTES else FreezePrefs.MIN_SECONDS
        val upper = if (screenOffMinutes) FreezePrefs.MAX_MINUTES else FreezePrefs.MAX_SECONDS
        val value = (valueInput.toIntOrNull() ?: shownValue).coerceIn(lower, upper)
        applyValue(value)
        valueInput = value.toString()
    }

    /** 切换单位只换看哪一份记忆，两份数字都原样保留 */
    fun switchScreenOffUnit(minutes: Boolean) {
        commitValue()
        FreezePrefs.setScreenOffInMinutes(context, minutes)
        screenOffMinutes = minutes
    }

    // 导出：系统文件选择器里挑个位置，把 JSON 写进去
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    writeToUri(context, uri, Backup.export(context))
                }.getOrDefault(false)
            }
            showBackupDialog = false
            Toast.makeText(
                context,
                if (ok) "备份已导出" else "导出失败，请换个位置再试",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // 导入：合并进现有数据，然后让自检把记录重新落实成真正的冻结
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = readFromUri(context, uri) ?: error("读不到这个文件")
                    val summary = Backup.restore(context, text)
                    val refrozen = runCatching { FrozenAudit.audit(context) }
                        .getOrDefault(emptyList()).size
                    summary to refrozen
                }
            }
            showBackupDialog = false
            result.onSuccess { (summary, refrozen) ->
                val extra = if (refrozen > 0) "，已重新冻结 $refrozen 个" else ""
                Toast.makeText(
                    context,
                    "导入 ${summary.frozen} 个冻结 · ${summary.aliases} 个别名 · " +
                        "${summary.whitelist} 个白名单$extra",
                    Toast.LENGTH_LONG
                ).show()
                onDataChanged()
            }.onFailure {
                Toast.makeText(context, it.message ?: "导入失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 上半部分可滚动；底部落款单独钉在左下角
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp)
        ) {
        Spacer(Modifier.height(34.dp))

        // 字标
        Text(
            text = "知止",
            fontFamily = TitleFont,
            fontSize = 34.sp,
            lineHeight = 42.sp,
            letterSpacing = 4.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(5.dp))

        // 诗句只占一两行，点一下看释义
        Text(
            text = poem.text,
            fontSize = 13.sp,
            lineHeight = 20.sp,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { showPoemDialog = true }
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = poem.source,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { showPoemDialog = true }
        )

        // 分割线上下各留 26dp（行自身还有 14dp 内边距，加 12dp 补足），两块区域呼吸感一致
        Spacer(Modifier.height(26.dp))
        HorizontalDivider(
            thickness = 2.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
        Spacer(Modifier.height(12.dp))

        // 外观两项：同组内不画分割线
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_moon),
            title = "深色模式",
            trailing = {
                TrailingValue(
                    when (appearance.mode) {
                        ThemePrefs.MODE_LIGHT -> "浅色"
                        ThemePrefs.MODE_DARK -> "深色"
                        else -> "跟随系统"
                    }
                )
            },
            onClick = { showModeDialog = true }
        )
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_palette),
            title = "主题色",
            trailing = {
                Box(
                    Modifier
                        .size(12.dp)
                        .clipCircle()
                        .background(themePackFor(appearance.packKey).light.primary)
                )
                Spacer(Modifier.width(8.dp))
                TrailingValue(themePackFor(appearance.packKey).label)
            },
            onClick = { showPackDialog = true }
        )

        // 大区域之间用一条分割线断开，上下各 26dp
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            thickness = 2.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
        Spacer(Modifier.height(12.dp))

        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_screen),
            title = "息屏回冻",
            trailing = {
                // 开启时才显示时间徽标；关闭时整块不出现，免得「关闭」被读成「不可用」
                if (screenOffEnabled) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            if (screenOffMinutes) "$minuteValue 分钟" else "$secondValue 秒",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                // 开关直接放在行尾：一行里既能开合，也能点进去调时间
                // 外面套一层 24dp 高的 Box：Switch 自带 48dp 最小触控高度会把整行撑高，
                // 导致这条与上下分割线的间距比别的行更大，这里把行高压回和普通行一致
                Box(Modifier.height(24.dp).width(40.dp), contentAlignment = Alignment.Center) {
                    Switch(
                        checked = screenOffEnabled,
                        onCheckedChange = {
                            screenOffEnabled = it
                            FreezePrefs.setScreenOffEnabled(context, it)
                        },
                        colors = zhizhiSwitchColors(),
                        modifier = Modifier.scale(0.72f)
                    )
                }
            },
            onClick = { showScreenOffDialog = true }
        )
        // 后台隐藏：行尾只留开关，点行内任意处都能切换
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_hidden),
            title = "后台隐藏",
            trailing = {
                Box(Modifier.height(24.dp).width(40.dp), contentAlignment = Alignment.Center) {
                    Switch(
                        checked = backgroundHidden,
                        onCheckedChange = {
                            backgroundHidden = it
                            FreezePrefs.setBackgroundHidden(context, it)
                            RecentsHide.apply(context)
                        },
                        colors = zhizhiSwitchColors(),
                        modifier = Modifier.scale(0.72f)
                    )
                }
            },
            onClick = {
                val next = !backgroundHidden
                backgroundHidden = next
                FreezePrefs.setBackgroundHidden(context, next)
                RecentsHide.apply(context)
            }
        )
        // 行尾只留开关，点行内任意处都能切换
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_apps),
            title = "显示系统应用",
            trailing = {
                Box(Modifier.height(24.dp).width(40.dp), contentAlignment = Alignment.Center) {
                    Switch(
                        checked = showSystem,
                        onCheckedChange = onToggleShowSystem,
                        colors = zhizhiSwitchColors(),
                        modifier = Modifier.scale(0.72f)
                    )
                }
            },
            onClick = { onToggleShowSystem(!showSystem) }
        )
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_shield),
            title = "白名单",
            trailing = { TrailingArrow() },
            onClick = onOpenWhitelist
        )

        // 熄屏回冻单独成一块：它由行上的开关控制，跟下面的工具入口分开
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(
            thickness = 2.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        )
        Spacer(Modifier.height(12.dp))

        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_backup),
            title = "备份与恢复",
            trailing = { TrailingArrow() },
            onClick = { showBackupDialog = true }
        )
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_pulse),
            title = "诊断程序",
            trailing = { TrailingArrow() },
            onClick = onOpenDiagnostics
        )
        DrawerRow(
            iconPainter = painterResource(R.drawable.ic_scheme),
            title = "接口调用",
            trailing = { TrailingArrow() },
            onClick = onOpenScheme
        )
        DrawerRow(
            iconVector = Icons.Rounded.Info,
            title = "关于",
            trailing = { TrailingArrow() },
            onClick = { showAboutDialog = true }
        )

        Spacer(Modifier.height(24.dp))
        }

        // 底部落款：固定在侧边栏左下角，不跟着上面的内容滚动
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 26.dp, end = 26.dp, top = 10.dp, bottom = 24.dp)
        ) {
            Text(
                text = "冻结应用，安静运行",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "v$versionName",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
    }

    if (showPoemDialog) {
        PoemDialog(poem = poem, onClose = { showPoemDialog = false })
    }

    if (showModeDialog) {
        OptionDialog(
            title = "深色模式",
            iconPainter = painterResource(R.drawable.ic_moon),
            onDismiss = { showModeDialog = false }
        ) {
            listOf(
                Triple(ThemePrefs.MODE_SYSTEM, "跟随系统", "与系统设置保持一致"),
                Triple(ThemePrefs.MODE_LIGHT, "浅色", "始终使用浅色模式"),
                Triple(ThemePrefs.MODE_DARK, "深色", "始终使用深色模式")
            ).forEach { (mode, label, desc) ->
                OptionRow(
                    title = label,
                    desc = desc,
                    selected = appearance.mode == mode,
                    onClick = {
                        ThemePrefs.setMode(context, mode)
                        showModeDialog = false
                    }
                )
            }
        }
    }

    if (showPackDialog) {
        OptionDialog(
            title = "主题色",
            iconPainter = painterResource(R.drawable.ic_palette),
            onDismiss = { showPackDialog = false }
        ) {
            AllThemePacks.forEach { pack ->
                val selected = appearance.packKey == pack.key
                PressableSurface(
                    onClick = {
                        ThemePrefs.setPack(context, pack.key)
                        showPackDialog = false
                    },
                    shape = RoundedCornerShape(16.dp),
                    selected = selected,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clipCircle()
                                .background(pack.light.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier
                                    .size(12.dp)
                                    .clipCircle()
                                    .background(pack.dark.primary)
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            pack.label,
                            fontSize = 15.5.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        // 主题色用打钩标记，比单选圆环更轻
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "已选中",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Spacer(Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (showScreenOffDialog) {
        OptionDialog(
            title = "息屏回冻",
            iconPainter = painterResource(R.drawable.ic_screen),
            onDismiss = { showScreenOffDialog = false }
        ) {
            Column(Modifier.fillMaxWidth()) {
                // 加减档 + 直接输入，两种方式都能改时间；关掉开关时整块置灰不可点
                val stepperAlpha = if (screenOffEnabled) 1f else 0.35f
                // 单位切换放在最上面：分钟填整数，秒用来细调
                UnitPicker(
                    minutes = screenOffMinutes,
                    enabled = screenOffEnabled,
                    onSelect = { switchScreenOffUnit(it) },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp)
                        .alpha(stepperAlpha)
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp)
                        .alpha(stepperAlpha),
                    contentAlignment = Alignment.Center
                ) {
                    val step = if (screenOffMinutes) 1 else FreezePrefs.STEP_SECONDS
                    val lower = if (screenOffMinutes) FreezePrefs.MIN_MINUTES else FreezePrefs.MIN_SECONDS
                    val upper = if (screenOffMinutes) FreezePrefs.MAX_MINUTES else FreezePrefs.MAX_SECONDS
                    // 不铺满宽度：三个控件贴着数字聚在中间
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StepButton(
                            symbol = "−",
                            enabled = screenOffEnabled && shownValue > lower,
                            onClick = {
                                val value = (shownValue - step).coerceAtLeast(lower)
                                applyValue(value)
                                valueInput = value.toString()
                            }
                        )
                        Spacer(Modifier.width(4.dp))
                        BasicTextField(
                            value = valueInput,
                            onValueChange = { raw ->
                                valueInput = raw.filter { it.isDigit() }.take(3)
                            },
                            enabled = screenOffEnabled,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    commitValue()
                                    keyboard?.hide()
                                }
                            ),
                            modifier = Modifier
                                .width(58.dp)
                                .onFocusChanged { if (!it.isFocused) commitValue() }
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            if (screenOffMinutes) "分钟" else "秒",
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        StepButton(
                            symbol = "+",
                            enabled = screenOffEnabled && shownValue < upper,
                            onClick = {
                                val value = (shownValue + step).coerceAtMost(upper)
                                applyValue(value)
                                valueInput = value.toString()
                            }
                        )
                    }
                }
                Text(
                    if (screenOffMinutes)
                        "${FreezePrefs.MIN_MINUTES} - ${FreezePrefs.MAX_MINUTES} 分钟，息屏超过该时长即强制回冻"
                    else
                        "${FreezePrefs.MIN_SECONDS} - ${FreezePrefs.MAX_SECONDS} 秒，息屏超过该时长即强制回冻",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }

    if (showBackupDialog) {
        OptionDialog(
            title = "备份与恢复",
            iconPainter = painterResource(R.drawable.ic_backup),
            onDismiss = { showBackupDialog = false }
        ) {
            Spacer(Modifier.height(6.dp))
            BackupActionRow(
                painter = painterResource(R.drawable.ic_backup),
                title = "导出名单",
                desc = "导出冻结名单、别名与白名单",
                onClick = {
                    // 先收起弹窗，系统选择器回来后直接看到列表
                    showBackupDialog = false
                    exportLauncher.launch(Backup.fileName())
                }
            )
            BackupActionRow(
                painter = painterResource(R.drawable.ic_restore),
                title = "导入名单",
                desc = "合并名单，保留已有配置",
                onClick = {
                    showBackupDialog = false
                    importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            )
        }
    }

    if (showAboutDialog) {
        AboutDialog(
            versionName = versionName,
            onDismiss = { showAboutDialog = false }
        )
    }
}

/** 侧边栏的一行：左侧纯图标（不铺底板），右边标题，最右是值或箭头。 */
@Composable
private fun DrawerRow(
    title: String,
    iconVector: ImageVector? = null,
    iconPainter: Painter? = null,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (iconVector != null) {
                Icon(
                    iconVector,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(21.dp)
                )
            } else if (iconPainter != null) {
                Icon(
                    iconPainter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(
            title,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

/** 诗句释义弹窗：出处一行，下面是白话释义，样式跟其它弹窗保持一致。 */
@Composable
private fun PoemDialog(poem: Poem, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            tonalElevation = 2.dp
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    poem.text,
                    fontSize = 17.sp,
                    lineHeight = 26.sp,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    poem.source,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Spacer(Modifier.height(16.dp))
                Text(
                    poem.meaning,
                    fontSize = 13.5.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    Surface(
                        onClick = onClose,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            "知道了",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 关于弹窗：图标 + 名称版本 + 一句话介绍，下面作者、邮箱、GitHub 三行都能点。 */
@Composable
private fun AboutDialog(
    versionName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // 直接取系统里的应用图标，自适应图标也能正确渲染；取不到时退回 Info 图标
    val appIcon = remember {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(context.packageName)
            val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 108
            val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 108
            val bitmap = android.graphics.Bitmap.createBitmap(
                w, h, android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(bitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f))
        ) {
            Column(
                Modifier.padding(start = 22.dp, end = 14.dp, top = 22.dp, bottom = 12.dp)
            ) {
                // 图标 + 名称版本一行，关闭按钮跟着这一行走，和「拾光」的排法一致
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(62.dp)
                            .clip(RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (appIcon != null) {
                            Image(
                                bitmap = appIcon,
                                contentDescription = null,
                                modifier = Modifier.size(62.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "知止",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "v$versionName",
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "冻结应用 · 自动回冻",
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(34.dp)
                            .clipCircle()
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    "借助 Shizuku 冻结暂不使用的应用",
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Spacer(Modifier.height(4.dp))

                AboutRow(
                    Icons.Rounded.Person,
                    "作者",
                    "Memory",
                    onClick = null
                )
                AboutDivider()
                AboutRow(
                    Icons.Rounded.Email,
                    "邮箱",
                    "memoryzk@outlook.com",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:memoryzk@outlook.com"))
                            )
                        }
                    }
                )
                AboutDivider()
                AboutRow(
                    ImageVector.vectorResource(R.drawable.ic_github),
                    "GitHub",
                    "MemoryZy",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MemoryZy"))
                            )
                        }
                    }
                )
            }
        }
    }
}

/** 关于弹窗里的一行：左边图标，中间「小标题 + 大字号值」，右侧箭头，按下整行铺底。 */
@Composable
private fun AboutRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: (() -> Unit)?
) {
    PressableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
        ripple = true
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    fontSize = 11.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    value,
                    fontSize = 15.5.sp,
                    lineHeight = 21.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (onClick != null) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** 关于弹窗里两条信息之间的细分割线，从文字左边缘开始，不压到图标 */
@Composable
private fun AboutDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 37.dp, end = 6.dp),
        thickness = 0.8.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    )
}

/** 可点区域：按下时铺一层主色底（drawer 行）或走水波涟漪（弹窗行），进出都有缓动，不会突然跳变。 */
@Composable
private fun PressableSurface(
    onClick: (() -> Unit)?,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    ripple: Boolean = false,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val enabled = onClick != null

    if (ripple) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.07f)
                    else androidx.compose.ui.graphics.Color.Transparent
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    // 涟漪以主色渲染，裁剪在行自身的圆角里
                    indication = androidx.compose.material3.ripple(
                        color = MaterialTheme.colorScheme.primary
                    )
                ) { onClick?.invoke() },
            contentAlignment = Alignment.Center
        ) {
            content()
        }
        return
    }

    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        pressed -> 0.11f
        selected -> 0.07f
        else -> 0f
    }
    val overlay by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(
            durationMillis = if (pressed) 90 else 260,
            easing = if (pressed) LinearOutSlowInEasing else FastOutSlowInEasing
        ),
        label = "pressOverlay"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = overlay))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null
            ) { onClick?.invoke() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/* ---------------- 复用小组件 ---------------- */

@Composable
private fun TrailingValue(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.width(2.dp))
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun TrailingArrow() {
    Icon(
        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** 选项弹窗：图标 + 标题 + 右上角关闭，下面是一列选中项。 */
@Composable
private fun OptionDialog(
    title: String,
    iconPainter: Painter,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 12.dp, top = 18.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        iconPainter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        title,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(34.dp)
                            .clipCircle()
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
                    content = content
                )
            }
        }
    }
}

/** 单个选项行：左侧圆环单选 + 标题 + 说明，选中时整行铺浅底。 */
@Composable
private fun OptionRow(
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    PressableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        selected = selected,
        ripple = true,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioRing(selected)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 15.5.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    desc,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                )
            }
        }
    }
}

/** 自绘单选圆环：选中是实心点 + 主色粗环，未选中是灰色细环。 */
@Composable
private fun RadioRing(selected: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val ring = if (selected) primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    Box(
        Modifier
            .size(21.dp)
            .clipCircle()
            .border(if (selected) 2.dp else 1.6.dp, ring, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(10.dp)
                    .clipCircle()
                    .background(primary)
            )
        }
    }
}

/** 备份弹窗里的动作行：左侧图标 + 标题说明，右侧箭头，点击走水波涟漪。 */
@Composable
private fun BackupActionRow(
    painter: Painter,
    title: String,
    desc: String,
    onClick: () -> Unit
) {
    PressableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        ripple = true,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    fontSize = 15.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    desc,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 统一开关配色：关掉时是中性浅轨道而不是描边，描边容易看成「禁用」 */
@Composable
internal fun zhizhiSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
    uncheckedBorderColor = Color.Transparent
)

/** 分钟 / 秒 二选一的分段控件，选中项带一层主题色浅底 */
@Composable
private fun UnitPicker(
    minutes: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UnitChip("分钟", minutes, enabled) { onSelect(true) }
        UnitChip("秒", !minutes, enabled) { onSelect(false) }
    }
}

@Composable
private fun UnitChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 5.dp)
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 步进按钮：一个圆形可点区域，里面一个减号或加号；到边界后变灰且不可点 */
@Composable
private fun StepButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tint = if (enabled) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    Box(
        Modifier
            .size(46.dp)
            .clipCircle()
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            symbol,
            fontSize = 26.sp,
            color = tint
        )
    }
}

/* ---------------- 备份文件的读写 ---------------- */

/** 往用户选中的位置写文件，失败返回 false（权限被回收、磁盘满等） */
private fun writeToUri(context: Context, uri: Uri, text: String): Boolean = runCatching {
    val stream = context.contentResolver.openOutputStream(uri, "w") ?: return false
    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    true
}.getOrDefault(false)

/** 读备份文件，读不到返回 null */
private fun readFromUri(context: Context, uri: Uri): String? = runCatching {
    val stream = context.contentResolver.openInputStream(uri) ?: return null
    stream.use { it.readBytes().toString(Charsets.UTF_8) }
}.getOrNull()

private fun Modifier.clipCircle(): Modifier = this.clip(CircleShape)