package com.example.videolibrary.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*                    // ★ 由 Box/fillMaxSize 两行改成通配符
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator   // ★ 本轮新增
import androidx.compose.material3.Text                     // ★ 新增
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment                          // ★ 新增
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp                            // ★ 新增
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle                           // ★ 新增
import androidx.lifecycle.LifecycleEventObserver              // ★ 新增
import androidx.lifecycle.compose.LocalLifecycleOwner        // ★ 新增（见下方版本备选）
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException               // ★ 新增
import androidx.media3.common.Player                         // ★ 新增（上一轮那行）
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import android.content.res.Configuration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.graphics.drawable.toDrawable

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    videoId: String,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    playUrl: String? = null,        // ★ 花絮直连地址；null = 正片
    displayTitle: String = "",      // ★ 控制条标题
    trackPlay: Boolean = true,      // ★ 花絮不计数
) {
    val context = LocalContext.current
    val activity = context as Activity

    // ★ 横屏 = 自动沉浸式全屏：内容延伸到系统栏下 + 隐藏状态栏/导航栏。
    //   订阅方向而非只在按钮里处理，覆盖「系统自动旋转 / 初始就横屏」。
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun applyImmersive(enabled: Boolean) {
        val window = activity.window
        WindowCompat.setDecorFitsSystemWindows(window, !enabled)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(landscape) { applyImmersive(landscape) }

    val exoPlayer = viewModel.exoPlayer
    val videoUrl by viewModel.videoUrl.collectAsStateWithLifecycle(initialValue = null)
    val subtitleOptions by viewModel.subtitleOptions.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedSubtitle by viewModel.selectedSubtitle.collectAsStateWithLifecycle(initialValue = null)

    var showControls by remember { mutableStateOf(true) }
    var seekFraction by remember { mutableFloatStateOf(0f) }
    var isSeeking by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(0) } // 0=适应 1=裁切 2=拉伸
    var showSettings by remember { mutableStateOf(false) }

    // ★ 订阅 ExoPlayer 真实状态，避免界面读到过期快照
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var pendingSeekTarget by remember { mutableStateOf<Long?>(null) }
    // ★ 缓冲中（seek 后等 Range 数据时给个转圈）
    var isBuffering by remember { mutableStateOf(false) }
    // ★ 退出中：阻止最后一次重组把 player 重新绑回 Surface
    var isExiting by remember { mutableStateOf(false) }
    // ★ 持有 PlayerView，退出前主动解绑 / 隐藏
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // ★ 控制条计时：tick 变化强制重启 3 秒协程
    var controlsTick by remember { mutableIntStateOf(0) }
    fun showControlsAndReset() {
        showControls = true
        controlsTick++
    }

    DisposableEffect(exoPlayer) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING   // ★
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    // ★ seek 完成后解除冻结（READY 兜底，防止 discontinuity 没回调）
                    if (playbackState == Player.STATE_READY && pendingSeekTarget != null) {
                        positionMs = exoPlayer.currentPosition
                        pendingSeekTarget = null
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    // ★ seek 真正落地：以引擎给的新位置为准，解除冻结
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        positionMs = newPosition.positionMs
                        pendingSeekTarget = null
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackError = error.localizedMessage ?: "播放失败"
                }
            }
        exoPlayer.addListener(listener)
        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING
        onDispose { exoPlayer.removeListener(listener) }
    }

    // 进度条定时刷新（离开页面自动取消）
    LaunchedEffect(exoPlayer) {
        while (true) {
            // ★ 拖动中 + seek 未落地，都不写 positionMs
            if (!isSeeking && pendingSeekTarget == null) {
                positionMs = exoPlayer.currentPosition
            }
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(200L.milliseconds)
        }
    }

    // 解析地址
    LaunchedEffect(videoId, playUrl) {
        viewModel.getVideoUrl(videoId, playUrl)   // ★
    }

    // 地址就绪后加载
    LaunchedEffect(videoUrl) {
        val url = videoUrl ?: return@LaunchedEffect
        viewModel.load(url)
        if (trackPlay) viewModel.reportPlay(videoId)   // ★ 花絮不 +1
    }

    // ★ 控制条自动隐藏：双 key，每次交互重新给满 3 秒
    LaunchedEffect(showControls, controlsTick, isSeeking) {
        // ★ 拖动期间不启动隐藏计时；松手后重新给满 3 秒
        if (showControls && !isSeeking) {
            delay(3000L.milliseconds)
            showControls = false
        }
    }

    // ★ 切后台直接退出播放页（原 PlayerActivity.onStop 的意图）
    //   ON_STOP 而不是 ON_PAUSE：下拉通知栏/锁屏不算"切后台"
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasExited by remember { mutableStateOf(false) }

    // ★ 统一退出：先解绑 Surface 上的最后一帧，再 popBackStack。
    //   release() 仍交给 ViewModel.onCleared()，时序不变。
    val exit = {
        if (!hasExited) {
            hasExited = true
            playerViewRef?.player = null                          // 停止往 Surface 推帧
            playerViewRef?.visibility = android.view.View.GONE    // 尽早触发 surfaceDestroyed
            isExiting = true                                      // 挡住退出时的 update 重绑
            onBack()                                              // 最后才 popBackStack
        }
    }

    // ★ 切后台直接退出播放页（原 PlayerActivity.onStop 的意图）
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) exit()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 屏幕常亮（播放期间保持，退出页面恢复）
    DisposableEffect(Unit) {
        val window = activity.window
        val prevBackground = window.decorView.background
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // ★ 横屏沉浸式后若仍露纯白边：那是 theme 的 windowBackground 在
        //   内容未覆盖的 inset 区域透出。直接把窗口底色压黑，和播放器根 Box 一致。
        //   局部生效，不改 themes.xml、不影响其他页面；退出时还原。
        window.setBackgroundDrawable(android.graphics.Color.BLACK.toDrawable())

        onDispose {
            // ★ 退出播放器：清掉旋转按钮留下的横屏锁，自动回到竖屏。
            //   放 onDispose 而不是 exit()，系统返回键 / 切后台也能兜住。
            //   先转竖屏再恢复系统栏，避免横屏下闪出白条。
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.setBackgroundDrawable(prevBackground)
            // ★ 恢复系统栏 / 窗口底色，返回上一级页面观感正常
            WindowCompat.setDecorFitsSystemWindows(window, true)
            WindowCompat
                .getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // ===== 1. 视频画面（关掉默认控制器）=====
        AndroidView(
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                if (showControls) {
                                    showControls = false
                                } else {
                                    showControlsAndReset()      // ★
                                }
                            },
                        )
                    },
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = resizeModeForPreference(resizeMode)
                    layoutParams =
                        android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    playerViewRef = this        // ★ 存引用
                }
            },
            update = { pv ->
                if (!isExiting) {               // ★ 退出后不再回绑
                    pv.player = exoPlayer
                }
                pv.resizeMode = resizeModeForPreference(resizeMode)
            },
        )

        // ===== 2. Compose 控制器叠加 =====
        PlayerBottomControls(
            visible = showControls,
            title = displayTitle.ifBlank { "视频 $videoId" },   // ★
            isPlaying = isPlaying,                              // ★ 订阅值
            positionMs =
                if (isSeeking) {
                    (seekFraction * (durationMs.coerceAtLeast(1L))).toLong()
                } else {
                    positionMs                                  // ★ 订阅值
                },
            durationMs = durationMs,                            // ★ 订阅值
            seekPreviewMs =
                if (isSeeking) {
                    (seekFraction * (durationMs.coerceAtLeast(1L))).toLong()
                } else {
                    null
                },
            onOpenSettings = {
                showSettings = true
                showControlsAndReset()
            },
            onOrientationToggle = {
                activity.requestedOrientation =
                    if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    }
            },
            onBack = exit,
            onPlayPause = {
                exoPlayer.playWhenReady = !exoPlayer.playWhenReady
                showControlsAndReset()                          // ★
            },
            onSeekBy = { delta ->
                val target =
                    (exoPlayer.currentPosition + delta)
                        .coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                pendingSeekTarget = target        // ★ 先标记
                positionMs = target               // ★ UI 立刻到目标
                exoPlayer.seekTo(target)
                showControlsAndReset()
            },
            onSeekFractionChange = { fraction ->
                isSeeking = true
                seekFraction = fraction
            },
            onSeekFinished = {
                isSeeking = false
                val target = (seekFraction * (durationMs.coerceAtLeast(1L))).toLong()
                pendingSeekTarget = target        // ★ 先标记，挡住轮询
                positionMs = target               // ★ 松手瞬间停在目标，不回弹
                exoPlayer.seekTo(target)          // 引擎异步执行
                showControlsAndReset()
            },
        )

        // ===== 3. 设置面板 =====
        if (showSettings) {
            PlayerSettingsSheet(
                onDismiss = { showSettings = false },
                resizeMode = resizeMode,
                onResizeModeChange = {
                    resizeMode = it
                    showControlsAndReset()
                },
                subtitleOptions = subtitleOptions,
                selectedSubtitle = selectedSubtitle,
                onSubtitleSelect = {
                    viewModel.selectSubtitle(it)
                    showControlsAndReset()
                },
            )
        }

        // ===== 3.5 ★ 缓冲中：seek 后画面未跟上时给反馈 =====
        if (isBuffering && playbackError == null) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = Color.White,
            )
        }

        // ===== 4. ★ 播放错误态：黑屏时给出原因 + 重试 =====
        if (playbackError != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = playbackError ?: "播放失败", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    playbackError = null
                    videoUrl?.let { viewModel.retry(it) }
                }) { Text("重试") }
                Spacer(Modifier.height(8.dp))
                Button(onClick = exit) { Text("返回") }
            }
        }
    }
}
