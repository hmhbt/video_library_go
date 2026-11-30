@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.example.videolibrary.ui.components.PagerBar
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.videolibrary.ui.components.LoadingIndicator
import com.example.videolibrary.ui.components.VideoGrid
import com.example.videolibrary.ui.components.InlineSearchHost
import com.example.videolibrary.ui.search.InlineSearchViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionName")
@Composable
fun HomeScreen(
    onVideoClick: (String) -> Unit,
    onSettingsClick: () -> Unit = {},
    onGenresClick: () -> Unit = {},
    onSeriesClick: () -> Unit = {},
    onAllActorsClick: () -> Unit = {},
    viewModel: HomeViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val searchVm: InlineSearchViewModel = viewModel()
    val searchState by searchVm.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video Library") },
                actions = {
                    IconButton(onClick = searchVm::open) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "搜索",
                        )
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Filled.Settings, contentDescription = "设置")
                    }
                },
            )
        },
    ) { paddingValues ->
        InlineSearchHost(
            state = searchState,
            onQueryChange = searchVm::onQueryChange,
            onSubmit = searchVm::submit,
            onClose = searchVm::close,
            onGo = searchVm::goPage,          // ★ 新增
            serverUrl = uiState.serverUrl,
            onVideoClick = onVideoClick,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
        ) {
            when {
                uiState.isLoading -> {
                    // ★ 不依赖 LoadingIndicator 是否有 modifier 参数，外层容器强制居中
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator()
                    }
                }

                uiState.videos.isNotEmpty() -> {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "全库共 ${uiState.total} 部",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            AssistChip(onClick = onGenresClick, label = { Text("类型总览") })
                            AssistChip(onClick = onSeriesClick, label = { Text("系列总览") })
                            AssistChip(onClick = onAllActorsClick, label = { Text("演员总览") })
                        }

                        VideoGrid(
                            videos = uiState.videos,
                            onVideoClick = onVideoClick,
                            serverUrl = uiState.serverUrl,
                            modifier = Modifier.weight(1f),
                        )
                        PagerBar(
                            page = uiState.page,
                            totalPages = uiState.totalPages,
                            onGo = viewModel::goPage,
                            // ★ 主页页码加粗
                            bold = true,
                        )
                    }
                }

                uiState.error != null -> {
                    Text(
                        text = "加载失败: ${uiState.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .padding(16.dp),
                    )
                }

                else -> {
                    Text(
                        text = "暂无视频",
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }
}
