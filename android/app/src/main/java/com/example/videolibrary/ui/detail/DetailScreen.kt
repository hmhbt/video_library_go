@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.detail

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.material3.AssistChip
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.videolibrary.ui.components.LoadingIndicator
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Suppress("FunctionName")
@Composable
fun DetailScreen(
    videoId: String,
    serverUrl: String = "",
    onBackClick: () -> Unit,
    onPlayClick: (String) -> Unit,
    onExtraClick: (playUrl: String, title: String) -> Unit = { _, _ -> },  // ★ 新增
    onActorClick: (String) -> Unit,
    onAllActorsClick: () -> Unit = {},
    onGenreClick: (String) -> Unit = {},
    viewModel: DetailViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val detailVideo = uiState.video
    //  附加视频：后端给的是 /extra/{bn}/{i}，和剧照一样拼 serverUrl。提到 Scaffold 外层，底部固定栏和正文共用同一份。
    val extraVideos =
        remember(detailVideo?.extras, serverUrl) {
            if (serverUrl.isBlank() || detailVideo == null) {
                emptyList()
            } else {
                detailVideo.extras.orEmpty().map { ex ->
                    ex.title to (serverUrl.trimEnd('/') + ex.url)
                }
            }
        }

    // ★ 拼 fanart URL
    val fanartUrl =
        remember(videoId, serverUrl) {
            if (serverUrl.isNotBlank()) {
                serverUrl.trimEnd('/') + "/fanart/" + Uri.encode(videoId)
            } else {
                null
            }
        }
    var viewerUrl by remember { mutableStateOf<String?>(null) }
    var viewerTitle by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("详情") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
            )
        },
        // ★ 固定底部操作栏：不随正文滚动，始终可见
        bottomBar = {
            detailVideo?.let { v ->
                Surface(
                    modifier = Modifier.navigationBarsPadding(),   // 系统栏由系统避让
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { onPlayClick(videoId) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("▶ 播放")
                        }

                        // ★ 片花：多个时右侧区域可横滑，不挤主按钮
                        if (extraVideos.isNotEmpty()) {
                            Row(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                extraVideos.forEach { (title, url) ->
                                    FilledTonalButton(
                                        onClick = {
                                            onExtraClick(url, "${v.displayTitle} · $title")
                                        },
                                    ) {
                                        Text(
                                            text = title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
        ) {
            when {
                uiState.isLoading -> {
                    LoadingIndicator()
                }

                uiState.video != null -> {
                    val video = uiState.video!!
                    // ★ 简介折叠：切换影片时按 id 重置
                    var plotExpanded by remember(video.id) { mutableStateOf(false) }
                    var plotOverflow by remember(video.id) { mutableStateOf(false) }
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // ★★★ fanart 横幅图 ★★★
                        if (fanartUrl != null) {
                            AsyncImage(
                                model = fanartUrl,
                                contentDescription = "剧照",
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .wrapContentHeight()
                                        .clickable {                       // ★
                                            viewerTitle = video.displayTitle
                                            viewerUrl = fanartUrl
                                        },
                                contentScale = ContentScale.FillWidth,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // 标题
                        Text(
                            text = video.displayTitle,
                            style = MaterialTheme.typography.titleLarge,
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        // 时长 / 上映日期 / 分级 / 国家·地区 / 播放次数
                        val specs = buildList {
                            video.durationMinutes?.let { add("时长: $it 分钟") }
                            video.premiered?.takeIf { it.isNotBlank() }?.let { add("上映日期: $it") }
                            video.mpaa?.takeIf { it.isNotBlank() }?.let { add("分级: $it") }
                            video.country?.takeIf { it.isNotBlank() }?.let { add("国家/地区: $it") }
                            add("播放次数: ${video.playCount ?: 0}")
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),   // ★ 行间距
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            specs.forEach { s ->
                                AssistChip(onClick = {}, enabled = false, label = { Text(s) })
                            }
                        }

                        // 简介
                        val plot = video.plot?.takeIf { it.isNotBlank() }
                        if (plot != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "简介",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = plot,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = if (plotExpanded) Int.MAX_VALUE else 5,
                                overflow = if (plotExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                                // 只在实际超过 5 行时才给按钮
                                onTextLayout = { result ->
                                    if (!plotExpanded && plotOverflow != result.hasVisualOverflow) {
                                        plotOverflow = result.hasVisualOverflow
                                    }
                                },
                            )
                            if (plotOverflow || plotExpanded) {
                                TextButton(
                                    onClick = { plotExpanded = !plotExpanded },
                                    modifier = Modifier.align(Alignment.End),
                                ) {
                                    Text(if (plotExpanded) "收起" else "展开")
                                }
                            }
                        }

                        // 演员列表：优先结构化 actorInfos（带 thumb），兜底顿号串 actors
                        val actorChips =
                            remember(video) {
                                video.actorInfos
                                    ?.takeIf { it.isNotEmpty() }
                                    ?.map { it.name to it.thumb }
                                    ?: video.actors.map { it to null }
                            }

                        if (actorChips.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "演员",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                // ★ Step 5 总览页入口；暂时不传也能编译（有默认值）
                                TextButton(onClick = onAllActorsClick) { Text("全部演员 ›") }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .padding(top = 4.dp)
                                        .horizontalScroll(rememberScrollState()),
                            ) {
                                actorChips.forEach { (name, thumb) ->
                                    val avatar =
                                        remember(thumb, serverUrl) {
                                            thumb
                                                ?.takeIf { it.isNotBlank() && serverUrl.isNotBlank() }
                                                ?.let { serverUrl.trimEnd('/') + it }
                                        }
                                    AssistChip(
                                        onClick = { onActorClick(name) },
                                        label = { Text(name) },
                                        leadingIcon = {
                                            if (avatar != null) {
                                                AsyncImage(
                                                    model = avatar,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp).clip(CircleShape),
                                                    contentScale = ContentScale.Crop,
                                                )
                                            } else {
                                                Text("💋")
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        // ★ 剧照：演员下方、类型上方，横向拖动
                        val shotUrls =
                            remember(video.extraFanart, serverUrl) {
                                if (serverUrl.isBlank()) {
                                    emptyList()
                                } else {
                                    video.extraFanart.orEmpty().map { serverUrl.trimEnd('/') + it }
                                }
                            }
                        if (shotUrls.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "剧照 (${shotUrls.size})",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .horizontalScroll(rememberScrollState()),
                            ) {
                                shotUrls.forEachIndexed { i, url ->
                                    AsyncImage(
                                        model = url,
                                        contentDescription = "剧照 ${i + 1}",
                                        modifier =
                                            Modifier
                                                .width(160.dp)
                                                .height(90.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {                   // ★
                                                    viewerTitle =
                                                        "${video.displayTitle} · 剧照 ${i + 1}/${shotUrls.size}"
                                                    viewerUrl = url
                                                },
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                            }
                        }

                        // 类型
                        if (video.genres.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "类型",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),  // ★ 行间距
                                modifier = Modifier.padding(top = 4.dp),
                            ) {
                                video.genres.forEach { genre ->
                                    AssistChip(
                                        onClick = { onGenreClick(genre) },
                                        label = { Text(genre) },
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }

                uiState.error != null -> {
                    Text(
                        text = "加载失败: ${uiState.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                else -> {
                    Text("加载失败", modifier = Modifier.padding(16.dp))
                }
            }
        }
    }

    // 大图查看器（对齐网页端 #imageModal：标题 + × + 完整不裁 + 点空白关闭）
    viewerUrl?.let { url ->
        Dialog(
            onDismissRequest = { viewerUrl = null },
            properties =
                DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.92f))
                        .clickable { viewerUrl = null },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = viewerTitle,
                    modifier =
                        Modifier
                            .fillMaxWidth(0.95f)
                            .fillMaxHeight(0.85f)        // ★ 对齐 max-height:85vh
                            .clickable { },               // 吃掉点击，点图片不关闭
                    contentScale = ContentScale.Fit,     // ★ 完整显示，绝不裁
                )

                // 顶部标题栏
                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable { }                // 点标题栏也不关闭
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = viewerTitle,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { viewerUrl = null }) {
                        Text(
                            text = "×",
                            color = Color.White,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                }
            }
        }
    }

}
