package cn.memoryzy.zhizhi.ui

import android.view.ViewTreeObserver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.memoryzy.zhizhi.core.AppItem
import cn.memoryzy.zhizhi.core.IconCache
import cn.memoryzy.zhizhi.core.Poem
import cn.memoryzy.zhizhi.core.Poems
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.ui.theme.TitleFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val binderAlive by ShizukuState.binderAlive.collectAsState()
    val granted by ShizukuState.granted.collectAsState()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var sheetItem by remember { mutableStateOf<AppItem?>(null) }
    // 每次启动随机一句诗，同一次运行里不换；诗句落在侧边栏
    val poem = remember { Poems.random() }
    var shizukuInfoOpen by remember { mutableStateOf(false) }
    var autoRequested by rememberSaveable { mutableStateOf(false) }
    var diagOpen by rememberSaveable { mutableStateOf(false) }
    // 白名单独立成页：侧边栏点进来，返回回到主页
    var whitelistOpen by rememberSaveable { mutableStateOf(false) }
    var hiddenOpen by rememberSaveable { mutableStateOf(false) }
    var schemeOpen by rememberSaveable { mutableStateOf(false) }
    var hideCandidate by remember { mutableStateOf<AppItem?>(null) }
    // 覆盖页统一口径：诊断与白名单任一页面打开时，主页交互全部让位
    val pageOpen = diagOpen || whitelistOpen || hiddenOpen || schemeOpen
    // 搜索是标题行的临时状态：点右侧放大镜铺开，返回或失焦后收起
    var searchOpen by rememberSaveable { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val filters = HomeViewModel.Filter.entries
    val pagerState = rememberPagerState(pageCount = { filters.size })
    val scope = rememberCoroutineScope()

    LaunchedEffect(binderAlive, granted) {
        if (binderAlive && !granted && !autoRequested) {
            autoRequested = true
            ShizukuState.requestPermission()
        }
        if (granted) {
            viewModel.refresh()
            viewModel.auditOnOpen(force = true)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        viewModel.setFilter(filters[pagerState.currentPage])
    }

    // 授权被收回时，顺手收起标题行的搜索，避免留下看不见的筛选条件
    LaunchedEffect(granted) {
        if (!granted) {
            searchOpen = false
            viewModel.setQuery("")
        }
    }

    // 搜索框收起的动画播完再清筛选条件，避免列表在动画中途整块跳回
    LaunchedEffect(searchOpen) {
        if (!searchOpen) {
            delay(210)
            viewModel.setQuery("")
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    BackHandler(enabled = diagOpen) { diagOpen = false }
    BackHandler(enabled = whitelistOpen) { whitelistOpen = false }
    BackHandler(enabled = hiddenOpen) { hiddenOpen = false }
    BackHandler(enabled = schemeOpen) { schemeOpen = false }
    // 搜索框铺开时，返回键先收起搜索，不直接退出应用
    BackHandler(enabled = searchOpen && !pageOpen && !drawerState.isOpen) {
        searchOpen = false
    }
    BackHandler(enabled = drawerState.isOpen && !pageOpen) {
        scope.launch { drawerState.close() }
    }

    // 侧边栏：右滑（或点左上角菜单）拉出，标题诗句与全部设置项都在里面
    ModalNavigationDrawer(
        drawerState = drawerState,
        // 关着的时候不接管拖拽：抽屉自带的拖拽会把内容区一起平移，
        // 右滑时列表跟着抖一下。开合交给下面的 rightSwipeToOpen 和菜单按钮
        gesturesEnabled = drawerState.isOpen && !pageOpen,
        scrimColor = Color.Black.copy(alpha = 0.28f),
        drawerContent = {
            ModalDrawerSheet(
                drawerState = drawerState,
                drawerContainerColor = MaterialTheme.colorScheme.background,
                drawerTonalElevation = 0.dp,
                // 内边距交给 DrawerPanel 自己处理，避免状态栏高度被算两次
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier.width(308.dp)
            ) {
                DrawerPanel(
                    poem = poem,
                    showSystem = state.showSystem,
                    onToggleShowSystem = viewModel::setShowSystem,
                    onOpenWhitelist = {
                        scope.launch { drawerState.close() }
                        whitelistOpen = true
                    },
                    onOpenDiagnostics = {
                        scope.launch { drawerState.close() }
                        diagOpen = true
                    },
                    onOpenScheme = {
                        scope.launch { drawerState.close() }
                        schemeOpen = true
                    },
                    // 导入备份后刷新列表，自检会把导入的记录落实成真正的冻结
                    onDataChanged = {
                        viewModel.refresh()
                        viewModel.auditOnOpen(force = true)
                    }
                )
            }
        }
    ) {
        Scaffold(
            // 顶栏不再单独铺色，与列表统一用页面底色，只靠分割线收边
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
        Box(
            Modifier
                .padding(padding)
                // 键盘抬起时内容区整体上移：先用 Scaffold 的内边距抵掉系统栏，
                // 再加键盘高度，列表底部最后一屏才不会被输入法压在下面
                .consumeWindowInsets(padding)
                .imePadding()
                .fillMaxSize()
                // 右滑开侧边栏：只在第一页（应用）生效。在「已冻结」页右滑先回到「应用」页，
// 到第一页再右滑才拉出侧边栏，手势层次和应用里的顺序一致。
                .rightSwipeToOpen(
                    enabled = !pageOpen && drawerState.isClosed && pagerState.currentPage == 0
                ) {
                    scope.launch { drawerState.open() }
                }
        ) {
            Column(
                Modifier
                    .fillMaxSize()
            ) {
                Header(
                    granted = granted,
                    query = state.query,
                    searchOpen = searchOpen,
                    labels = filters.map { it.label },
                    counts = filters.map { state.appsFor(it).size },
                    pagerState = pagerState,
                    onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } },
                    onQuery = viewModel::setQuery,
                    onOpenSearch = { searchOpen = true },
                    onCloseSearch = {
                        searchOpen = false
                    },
                    onMenu = {
                        searchOpen = false
                        viewModel.setQuery("")
                        scope.launch { drawerState.open() }
                    }
                )

                // 分界线不再紧贴标题行：让标题行与下方留白连成一块，视觉上顶栏更高
                if (!granted) {
                    // 未授权时先把 Shizuku 这一关过掉：列表、标签、搜索都不出现
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(start = 20.dp, end = 20.dp, bottom = 56.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            PermissionCard(
                                alive = binderAlive,
                                onPrimary = {
                                    if (binderAlive) {
                                        ShizukuState.requestPermission()
                                    } else if (!openShizuku(context)) {
                                        Toast.makeText(context, "未找到 Shizuku，请先安装并启动", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onRefresh = { ShizukuState.refresh() },
                                onInfo = { shizukuInfoOpen = true }
                            )
                        }
                    }
                } else {
                    // 列表区回到页面底色：与上方标题行所在表面色形成分层
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        // 分界线与标题行之间留一小段，线条下移；留白仍算在标题区
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        )
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.Top
                        ) { page ->
                            val filter = filters[page]
                            AppListPage(
                                state = state,
                                filter = filter,
                                refreshing = state.refreshing == filter && !state.loading,
                                onRefresh = { viewModel.refresh(filter) },
                                onToggle = viewModel::toggleFreeze,
                                onOpen = { sheetItem = it },
                                onHide = { hideCandidate = it }
                            )
                        }
                    }
                }
            }

            // 右下角悬浮刷新按钮：下拉刷新之外的第二入口，同时保留手势
            val pageFilter = filters[pagerState.currentPage]
            // 首次加载由列表内的读取动画表示，刷新按钮只在手动刷新时转
            val fabBusy = !state.loading && state.refreshing == pageFilter
            // 键盘抬起时把刷新按钮让开，免得压在列表最后一行上
            val imeVisible = WindowInsets.isImeVisible
            AnimatedVisibility(
                visible = !pageOpen && granted && !imeVisible,
                enter = fadeIn(animationSpec = tween(160)),
                exit = fadeOut(animationSpec = tween(140)),
                modifier = Modifier.align(Alignment.BottomEnd)
            ) {
                RefreshFab(
                    busy = fabBusy,
                    onClick = {
                        ShizukuState.refresh()
                        viewModel.refresh(pageFilter)
                    },
                    onSecret = {
                        if (pagerState.currentPage == filters.indexOf(HomeViewModel.Filter.FROZEN)) {
                            hiddenOpen = true
                        }
                    }
                )
            }

            // 诊断程序是独立页面：从右侧推入、返回推回
            AnimatedVisibility(
                visible = diagOpen,
                enter = slideInHorizontally(
                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                    initialOffsetX = { it }
                ) + fadeIn(animationSpec = tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    targetOffsetX = { it }
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    DiagnosticsScreen(onBack = { diagOpen = false })
                }
            }

            // 白名单同样独立成页：与诊断页同一套推入动效
            AnimatedVisibility(
                visible = whitelistOpen,
                enter = slideInHorizontally(
                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                    initialOffsetX = { it }
                ) + fadeIn(animationSpec = tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    targetOffsetX = { it }
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    WhitelistScreen(
                        whitelist = state.whitelist,
                        showWhitelist = state.showWhitelist,
                        onToggleShowWhitelist = viewModel::setShowWhitelist,
                        onRemove = { packageName, label ->
                            viewModel.removeWhitelist(packageName, label)
                        },
                        onBack = { whitelistOpen = false }
                    )
                }
            }

            AnimatedVisibility(
                visible = hiddenOpen,
                enter = slideInHorizontally(
                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                    initialOffsetX = { it }
                ) + fadeIn(animationSpec = tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    targetOffsetX = { it }
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    HiddenScreen(
                        apps = state.hiddenApps,
                        thawedKeys = state.thawedKeys,
                        refreshing = state.refreshing != null && !state.loading,
                        onRefresh = { viewModel.refresh(HomeViewModel.Filter.FROZEN) },
                        onUnhide = viewModel::unhideApp,
                        onOpen = { sheetItem = it },
                        onBack = { hiddenOpen = false }
                    )
                }
            }

            // 接口调用同样是独立页面：与诊断页同一套推入动效
            AnimatedVisibility(
                visible = schemeOpen,
                enter = slideInHorizontally(
                    animationSpec = tween(300, easing = FastOutSlowInEasing),
                    initialOffsetX = { it }
                ) + fadeIn(animationSpec = tween(180)),
                exit = slideOutHorizontally(
                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                    targetOffsetX = { it }
                ) + fadeOut(animationSpec = tween(160))
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { } }
                ) {
                    SchemeScreen(onBack = { schemeOpen = false })
                }
            }
        }
        }
    }

    val current = sheetItem
    if (current != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheetItem = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) }
        ) {
            SheetContent(
                item = current,
                busy = state.busyKey == current.key,
                whitelisted = current.packageName in state.whitelist,
                guarding = state.tasks.any {
                    it.packageName == current.packageName && it.userId == current.userId
                },
                onTempOpen = {
                    sheetItem = null
                    viewModel.tempOpen(current)
                },
                onWhitelist = {
                    sheetItem = null
                    viewModel.toggleWhitelist(current)
                },
                onShortcut = {
                    sheetItem = null
                    viewModel.createShortcut(current)
                },
                onCopy = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("package", current.packageName))
                    sheetItem = null
                    Toast.makeText(context, "已复制包名", Toast.LENGTH_SHORT).show()
                },
                onFreeze = {
                    sheetItem = null
                    viewModel.toggleFreeze(current)
                }
            )
        }
    }

    val hiding = hideCandidate
    if (hiding != null) {
        HideDialog(
            item = hiding,
            onConfirm = {
                viewModel.hideApp(hiding)
                hideCandidate = null
            },
            onDismiss = { hideCandidate = null }
        )
    }

    if (shizukuInfoOpen) {
        ShizukuInfoDialog(
            granted = granted,
            onClose = { shizukuInfoOpen = false },
            onPrimary = {
                shizukuInfoOpen = false
                if (binderAlive) {
                    ShizukuState.requestPermission()
                } else if (!openShizuku(context)) {
                    Toast.makeText(context, "未找到 Shizuku，请先安装并启动", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun HideDialog(item: AppItem, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 54.dp)
        ) {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 10.dp, top = 20.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "隐藏应用",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                )

                Column(
                    Modifier.padding(start = 26.dp, end = 26.dp, top = 20.dp, bottom = 4.dp)
                ) {
                    Text(
                        "是否隐藏此应用",
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    HideBullet(item.displayLabel)
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = 20.dp, top = 14.dp, bottom = 18.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(percent = 50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "隐藏",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HideBullet(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            fontSize = 14.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 徽标点开的说明弹窗：只说清楚「靠 Shizuku 干活、不需要 root」，两三行就够 */
@Composable
private fun ShizukuInfoDialog(granted: Boolean, onClose: () -> Unit, onPrimary: () -> Unit) {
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
                    "Shizuku权限",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "知止通过 Shizuku 的 ADB 权限冻结、解冻应用，不需要 root，也不用电脑。",
                    fontSize = 13.5.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 连接状态退到按钮行最左边，用主题色点一下，不再单独占一段
                    Text(
                        if (granted) "已连接，状态正常。" else "未连接，冻结相关功能不可用。",
                        fontSize = 12.sp,
                        maxLines = 2,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!granted) {
                            Surface(
                                onClick = onPrimary,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    "去授权",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                                )
                            }
                        } else {
                            // 未连接时只留「去授权」一条路；已连接才需要「知道了」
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
    }
}

/**
 * 全屏「右滑开侧边栏」。
 *
 * 横向分页器会在 Main 阶段抢走横滑手势，所以在 Initial 阶段先自己看一眼：
 * 只接管「以横向为主且向右」的滑动，向左的滑动和竖向滚动都原样放行，
 * 点击也不受影响（只有真正开始拖动才 consume）。
 */
private fun Modifier.rightSwipeToOpen(enabled: Boolean, onOpen: () -> Unit): Modifier =
    if (!enabled) this else this.pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        val threshold = 52.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var dx = 0f
            var dy = 0f
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val delta = change.positionChange()
                dx += delta.x
                dy += delta.y
                if (!claimed) {
                    if (abs(dx) <= slop) continue
                    // 竖向为主或者往左滑：放行给列表和分页器
                    if (abs(dx) < abs(dy) || dx < 0f) break
                    claimed = true
                    change.consume()
                } else {
                    change.consume()
                }
                if (claimed && dx > threshold) {
                    onOpen()
                    break
                }
            }
        }
    }

/* ---------------- 顶部 ---------------- */

/**
 * 顶栏：左边菜单按钮，中间分段胶囊（标签与应用数量合并），右边状态点与搜索按钮。
 * 点搜索按钮时中间让位给搜索框，返回或失焦后恢复常态。
 */
@Composable
private fun Header(
    granted: Boolean,
    query: String,
    searchOpen: Boolean,
    labels: List<String>,
    counts: List<Int>,
    pagerState: PagerState,
    onSelect: (Int) -> Unit,
    onQuery: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onMenu: () -> Unit
) {
    val circleBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    // 收起时先让搜索框收回宽度再撤掉，避免返回键一按就整块消失
    var fieldAlive by remember { mutableStateOf(searchOpen) }
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            fieldAlive = true
        } else if (fieldAlive) {
            delay(210)
            fieldAlive = false
        }
    }
    val showingField = searchOpen || fieldAlive
    // 胶囊按整行居中，两侧给菜单与搜索按钮留出位置，宽度不够时自己收窄
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 10.dp, end = 14.dp)
    ) {
        val roomForCapsule = (maxWidth / 2 - 88.dp) * 2
        val capsuleWidth = roomForCapsule.coerceIn(116.dp, 152.dp)

        Row(
            Modifier.align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 菜单：淡圆形底衬
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(circleBg)
                    .clickable(onClick = onMenu),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Menu,
                    contentDescription = "侧边栏",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(21.dp)
                )
            }
            AnimatedVisibility(
                visible = !showingField,
                enter = fadeIn(tween(durationMillis = 220)),
                exit = fadeOut(tween(durationMillis = 90))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    // 左侧字标：只做标识，不参与点击
                    Text(
                        text = "知止",
                        fontFamily = TitleFont,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.5.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (showingField) {
            // 搜索框铺满菜单右侧，菜单始终露着
            HeaderSearchField(
                query = query,
                onQuery = onQuery,
                onClose = onCloseSearch,
                open = searchOpen,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(start = 48.dp)
            )
        }
        if (granted) {
            AnimatedVisibility(
                visible = !showingField,
                enter = fadeIn(tween(durationMillis = 220, delayMillis = 60)) +
                    scaleIn(tween(durationMillis = 220, delayMillis = 60), initialScale = 0.94f),
                exit = fadeOut(tween(durationMillis = 80)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                TabCapsule(
                    labels = labels,
                    counts = counts,
                    pagerState = pagerState,
                    onSelect = onSelect,
                    modifier = Modifier.width(capsuleWidth)
                )
            }
            AnimatedVisibility(
                visible = !showingField,
                enter = fadeIn(tween(durationMillis = 220, delayMillis = 60)) +
                    scaleIn(tween(durationMillis = 220, delayMillis = 60), initialScale = 0.9f),
                exit = fadeOut(tween(durationMillis = 80)),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(circleBg)
                        .clickable(onClick = onOpenSearch),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "搜索",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * 顶栏里的临时搜索框：左侧只放一枚放大镜做标识，收起靠系统返回键。
 * 出现时宽度从 0 长到满，收起时反向收回，配合淡入淡出，不再突兀地整块闪现。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HeaderSearchField(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    open: Boolean,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    var focused by remember { mutableStateOf(false) }
    // 用户是否还在输入中：键盘被主动收起时置为 false，切后台再回来就不会强行弹键盘
    var keepFocus by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(query) {
        if (query != value.text) {
            value = TextFieldValue(query, TextRange(query.length))
        }
    }

    // 开合动画：展开用减速曲线，收起时宽度加速收回、透明度先淡出，收得干净不生硬
    LaunchedEffect(open) {
        if (open) {
            progress.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        } else {
            focusManager.clearFocus()
            progress.animateTo(0f, tween(durationMillis = 190, easing = FastOutLinearInEasing))
        }
    }

    // 出现即聚焦：等一帧让输入框真正挂到窗口上再 requestFocus，
    // 然后显式唤起输入法（部分机型只给焦点不弹键盘）
    LaunchedEffect(Unit) {
        withFrameNanos { }
        focusRequester.requestFocus()
        keyboard?.show()
        withFrameNanos { }
        if (!focused) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

    // 键盘收起只取消聚焦，搜索框留在原位，可以接着点开继续输入
    LaunchedEffect(imeVisible) {
        if (!imeVisible && focused) {
            focusManager.clearFocus()
            keepFocus = false
        }
    }

    // 切到别的应用再回来时，输入法往往还停在那儿，焦点却已经丢了：
    // 只要用户本来在输入（键盘是被自己收起的就不算），回到前台把焦点还回去
    val view = LocalView.current
    val openNow by rememberUpdatedState(open)
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && openNow && keepFocus) {
                runCatching { focusRequester.requestFocus() }
                keyboard?.show()
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        // 内容按整行宽度排版，外层只露出 progress 的宽度，形成从左向右拉开的展开感
        val full = maxWidth
        Box(
            Modifier
                .width(full * progress.value)
                .height(42.dp)
                .clipToBounds()
                .alpha(progress.value)
        ) {
            Surface(
                shape = RoundedCornerShape(15.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .requiredWidth(full)
                    .height(42.dp)
            ) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(start = 13.dp, end = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 放大镜只是标识，不再兼返回
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        BasicTextField(
                            value = value,
                            onValueChange = {
                                value = it
                                onQuery(it.text)
                            },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { s ->
                                    if (s.isFocused) {
                                        val end = value.text.length
                                        if (value.selection.start != end || value.selection.end != end) {
                                            value = value.copy(selection = TextRange(end), composition = null)
                                        }
                                    }
                                    focused = s.isFocused
                                    if (s.isFocused) keepFocus = true
                                }
                        )
                        if (query.isEmpty()) {
                            Text(
                                "搜索应用或包名",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { onQuery("") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "清空",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionCard(
    alive: Boolean,
    onPrimary: () -> Unit,
    onRefresh: () -> Unit,
    onInfo: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (alive) "等待 Shizuku 授权" else "Shizuku 未运行",
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (alive) "授权后才能冻结应用与分身" else "请先启动 Shizuku 服务再回来",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryPill(if (alive) "去授权" else "打开 Shizuku", onPrimary)
                Spacer(Modifier.width(16.dp))
                Text(
                    "重新检测",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onRefresh).padding(vertical = 8.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    "使用说明",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(onClick = onInfo).padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PrimaryPill(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary
    ) {
        Text(
            text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp)
        )
    }
}

/**
 * 分段胶囊：浅槽内嵌滑块，滑块位置直接跟随分页器偏移量，拖动列表时连续平移。
 * 标签与数量合在同一段里，宽度由外部给出的空间决定，窄屏也不会挤掉右侧按钮。
 */
@Composable
private fun TabCapsule(
    labels: List<String>,
    counts: List<Int>,
    pagerState: PagerState,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, (labels.size - 1).toFloat())
    // 槽用一层淡墨压在页面底色上，滑块取卡片色并贴满整格，两者之间不留缝
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val thumbColor = MaterialTheme.colorScheme.surface
    val thumbLine = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)

    BoxWithConstraints(
        modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        val segmentWidth = maxWidth / labels.size
        // 滑块：位置直接跟随 pager 的偏移量，拖动时连续平移
        Box(
            Modifier
                .offset(x = segmentWidth * position)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(thumbColor)
                .border(0.8.dp, thumbLine, CircleShape)
        )
                Row(Modifier.fillMaxSize()) {
                    labels.forEachIndexed { index, label ->
                        val weight = (1f - abs(position - index)).coerceIn(0f, 1f)
                        Row(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onSelect(index) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                label,
                                fontSize = 13.sp,
                                fontWeight = if (weight > 0.5f) FontWeight.SemiBold else FontWeight.Normal,
                                color = lerp(
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                    MaterialTheme.colorScheme.onSurface,
                                    weight
                                )
                            )
                            Spacer(Modifier.width(5.dp))
                            // 数量用比正文小一号的纯文本，不加底色
                            Text(
                                counts.getOrElse(index) { 0 }.toString(),
                                fontSize = 11.5.sp,
                                fontWeight = if (weight > 0.5f) FontWeight.Medium else FontWeight.Normal,
                                color = lerp(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    weight
                                )
                            )
                        }
                    }
                }
    }
}

/* ---------------- 应用列表 ---------------- */

/**
 * 右下角悬浮刷新按钮。刷新过程中图标持续旋转，跟下拉刷新的转圈含义一致。
 * 用主色实心圆承载，和列表里白色卡片拉开对比，一眼就能找到；依旧不带投影，
 * 下方留出更多空隙，避免和手势导航条挤在一起。
 */
@Composable
private fun RefreshFab(busy: Boolean, onClick: () -> Unit, onSecret: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "refresh")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(900, easing = LinearEasing)),
        label = "refreshAngle"
    )

    var pressed by remember { mutableStateOf(false) }
    var secretFired by remember { mutableStateOf(false) }
    var holdJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    Surface(
        shape = CircleShape,
        color = when {
            busy -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            pressed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
            else -> MaterialTheme.colorScheme.primary
        },
        modifier = Modifier
            .navigationBarsPadding()
            .padding(end = 22.dp, bottom = 40.dp)
            .size(58.dp)
            .pointerInput(onClick, onSecret) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    secretFired = false
                    holdJob?.cancel()
                    holdJob = scope.launch {
                        delay(3000L)
                        if (pressed) {
                            secretFired = true
                            onSecret()
                        }
                    }
                    val up = waitForUpOrCancellation()
                    pressed = false
                    holdJob?.cancel()
                    holdJob = null
                    if (up != null && !secretFired) onClick()
                }
            }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = "刷新",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(26.dp)
                    .rotate(if (busy) angle else 0f)
                    .alpha(if (busy) 0.9f else 1f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppListPage(
    state: HomeViewModel.UiState,
    filter: HomeViewModel.Filter,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onToggle: (AppItem) -> Unit,
    onOpen: (AppItem) -> Unit,
    onHide: (AppItem) -> Unit
) {
    val apps = state.appsFor(filter)
    val thawedKeys = state.thawedKeys
    // 每个标签页维护自己的滚动位置，来回滑动不会跳回顶部
    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // 顶部留白算进滚动内容：首行位置不变，上划时从分界线处收起
            contentPadding = PaddingValues(top = 16.dp, bottom = 116.dp)
        ) {
            if (state.loading && apps.isEmpty()) {
                item { LoadingBlock() }
            }
            items(apps, key = { it.key }) { item ->
                AppRow(
                    item = item,
                    busy = state.busyKey == item.key,
                    thawed = item.key in thawedKeys,
                    whitelisted = item.packageName in state.whitelist,
                    onClick = { onOpen(item) },
                    onToggle = { onToggle(item) },
                    onLongPress = if (filter == HomeViewModel.Filter.FROZEN) {
                        { onHide(item) }
                    } else {
                        null
                    }
                )
            }
            if (!state.loading && apps.isEmpty()) {
                item {
                    Box(Modifier.fillParentMaxSize()) {
                        EmptyApps(
                            when (filter) {
                                HomeViewModel.Filter.ALL -> "没有匹配的应用"
                                HomeViewModel.Filter.FROZEN -> "还没有用知止冻结的应用"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    item: AppItem,
    busy: Boolean,
    thawed: Boolean,
    whitelisted: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onLongPress: (() -> Unit)? = null
) {
    // 文字：冻结态压暗；图标：只有冻结态去色，正在用（含临时解冻）的保持原色
    val dim = !item.enabled
    val iconDim = !item.enabled && !thawed
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val holdAction = rememberUpdatedState(onLongPress)
    val tapAction = rememberUpdatedState(onClick)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (thawed) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        Row(
            Modifier
                .indication(interaction, LocalIndication.current)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val press = PressInteraction.Press(down.position)
                        scope.launch { interaction.emit(press) }
                        var fired = false
                        val hold = scope.launch {
                            delay(3000L)
                            fired = true
                            holdAction.value?.invoke()
                        }
                        val up = waitForUpOrCancellation()
                        hold.cancel()
                        scope.launch {
                            interaction.emit(
                                if (up != null) PressInteraction.Release(press)
                                else PressInteraction.Cancel(press)
                            )
                        }
                        if (up != null && !fired) tapAction.value()
                    }
                }
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(item, dim = iconDim)
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier
                    .weight(1f)
                    .alpha(if (dim) 0.42f else 1f)
            ) {
                Text(
                    item.displayLabel,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (thawed) {
                        TinyBadge("临时解冻", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        Spacer(Modifier.width(5.dp))
                    }
                    if (item.isClone) {
                        TinyBadge("分身", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        Spacer(Modifier.width(5.dp))
                    }
                    if (whitelisted) {
                        TinyBadge("白名单", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        Spacer(Modifier.width(5.dp))
                    }
                    if (item.isSystem) {
                        TinyBadge("系统", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        item.packageName,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            FreezePill(item.enabled, thawed, busy, whitelisted, onToggle)
        }
    }
}

@Composable
fun AppIcon(item: AppItem, size: Int = 46, dim: Boolean = false) {
    // 用户换过图标就画内置的，否则继续用应用自己的
    val alias = aliasIconOf(item.aliasIcon)
    if (alias != null) {
        AliasIconImage(alias, size = size, dim = dim)
        return
    }
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = null, item.packageName) {
        value = withContext(Dispatchers.IO) { IconCache.icon(context, item.packageName) }
    }
    val bitmap = icon
    // 冻结态：去色并压到半透明
    val muted = dim
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size / 3.3f).dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .alpha(if (dim) 0.5f else 1f),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap,
                contentDescription = null,
                colorFilter = if (muted) {
                    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                item.label.take(1),
                fontSize = (size / 2.4f).sp,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary
            )
        }
    }
}

/* ---------------- 白名单图标：盾牌轮廓，勾表示已加入，横线表示移出 ---------------- */

private const val WHITELIST_MARK_NONE = 0
private const val WHITELIST_MARK_CHECK = 1
private const val WHITELIST_MARK_MINUS = 2

@Suppress("SameParameterValue")
private fun whitelistVector(mark: Int): ImageVector = ImageVector.Builder(
    name = "zhizhi_whitelist_$mark",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ) {
        moveTo(12f, 3.2f)
        lineTo(18.8f, 5.9f)
        lineTo(18.8f, 11.4f)
        curveTo(18.8f, 15.9f, 15.8f, 19.2f, 12f, 20.6f)
        curveTo(8.2f, 19.2f, 5.2f, 15.9f, 5.2f, 11.4f)
        lineTo(5.2f, 5.9f)
        close()
    }
    when (mark) {
        WHITELIST_MARK_CHECK -> path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(9.1f, 11.7f)
            lineTo(11.2f, 13.8f)
            lineTo(15.1f, 9.7f)
        }

        WHITELIST_MARK_MINUS -> path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round
        ) {
            moveTo(9.4f, 11.8f)
            lineTo(14.6f, 11.8f)
        }
    }
}.build()

/** 列表行里的白名单状态、加入与移出三个位置共用同一套盾牌图形，只换中间的符号 */
private val WhitelistBadgeIcon by lazy { whitelistVector(WHITELIST_MARK_NONE) }
private val WhitelistAddIcon by lazy { whitelistVector(WHITELIST_MARK_CHECK) }
private val WhitelistRemoveIcon by lazy { whitelistVector(WHITELIST_MARK_MINUS) }

@Composable
fun TinyBadge(text: String, color: Color, background: Color) {
    Text(
        text,
        fontSize = 10.sp,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = 5.dp, vertical = 1.5.dp)
    )
}

@Composable
private fun FreezePill(
    enabled: Boolean,
    thawed: Boolean,
    busy: Boolean,
    whitelisted: Boolean,
    onClick: () -> Unit
) {
    when {
        busy -> CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary
        )

        // 白名单应用不做冻结入口，只留一个状态胶囊，避免「能点但点了没反应」
        whitelisted -> Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(
                Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    WhitelistBadgeIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "白名单",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // 临时解冻中：用主色胶囊提示「还在守护里」，点一下立刻回冻
        thawed -> Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                "冻结",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
            )
        }

        enabled -> Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                "冻结",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
            )
        }

        else -> Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Row(
                Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text("解冻", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun LoadingBlock() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 52.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.6.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "正在读取应用列表…",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyApps(text: String) {
    Box(
        Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/* ---------------- 详情面板 ---------------- */

@Composable
private fun SheetContent(
    item: AppItem,
    busy: Boolean,
    whitelisted: Boolean,
    guarding: Boolean,
    onTempOpen: () -> Unit,
    onWhitelist: () -> Unit,
    onShortcut: () -> Unit,
    onCopy: () -> Unit,
    onFreeze: () -> Unit
) {
    val frozen = !item.enabled
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .navigationBarsPadding()
            .padding(bottom = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(item, size = 50, dim = !item.enabled && !guarding)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.displayLabel,
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append(item.packageName)
                        if (item.userId != 0) append(" · 用户 ${item.userId}")
                        if (whitelisted) append(" · 白名单")
                        if (guarding) append(" · 临时解冻中")
                    },
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 应用信息与功能选项之间加一条分割线，两段内容分开看
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 2.dp),
            thickness = 0.8.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(4.dp))

        // 首项固定是冻结/解冻：已冻结 → 临时解冻并打开；未冻结 → 冻结应用。
        // 白名单作为第二项，已冻结的应用不提供该入口（要先解冻再进白名单）。
        val actions = buildList {
            if (frozen) {
                add(
                    SheetItem(
                        icon = Icons.Rounded.PlayArrow,
                        title = "临时解冻并打开",
                        subtitle = "打开后自动守护，关闭即回冻",
                        enabled = !busy,
                        onClick = onTempOpen
                    )
                )
                } else {
                add(
                    SheetItem(
                        icon = Icons.Rounded.Lock,
                        title = "冻结应用",
                        subtitle = if (guarding) "立即冻结，结束临时解冻" else "冻结后桌面图标会消失",
                        enabled = !busy,
                        onClick = onFreeze
                    )
                )
                add(
                    if (whitelisted) {
                        SheetItem(
                            icon = WhitelistRemoveIcon,
                            title = "移出白名单",
                            subtitle = "移出后可以重新冻结该应用",
                            enabled = !busy,
                            onClick = onWhitelist
                        )
                    } else {
                        SheetItem(
                            icon = WhitelistAddIcon,
                            title = "加入白名单",
                            subtitle = "白名单应用不会被冻结",
                            enabled = !busy,
                            onClick = onWhitelist
                        )
                    }
                )
            }
            add(
                SheetItem(
                    icon = Icons.Rounded.Add,
                    title = "创建桌面快捷方式",
                    subtitle = "桌面点击即临时解冻并打开",
                    enabled = true,
                    onClick = onShortcut
                )
            )
            add(
                SheetItem(
                    icon = Icons.Rounded.Share,
                    title = "复制包名",
                    subtitle = item.packageName,
                    enabled = true,
                    onClick = onCopy
                )
            )
        }

        actions.forEachIndexed { index, action ->
            if (index > 0) SheetDivider()
            SheetAction(
                icon = action.icon,
                title = action.title,
                subtitle = action.subtitle,
                enabled = action.enabled,
                onClick = action.onClick
            )
        }
    }
}

private data class SheetItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val enabled: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun SheetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 52.dp, end = 2.dp),
        thickness = 0.8.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    )
}

@Composable
private fun SheetAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                title,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(1.dp))
            Text(
                subtitle,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun openShizuku(context: Context): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        ?: return false
    return runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
