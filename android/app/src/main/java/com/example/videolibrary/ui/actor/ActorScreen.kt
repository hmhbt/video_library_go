@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.actor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.videolibrary.ui.components.VideoGrid
import com.example.videolibrary.ui.components.PagerBar

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionName")
@Composable
fun ActorScreen(
    actorName: String,
    serverUrl: String = "",
    onBackClick: () -> Unit,
    onVideoClick: (String) -> Unit,
    viewModel: ActorViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(actorName) {
        viewModel.loadActor(actorName)
    }

    // 相对 URL → 绝对 URL；空值不拼，避免去请求 "/"
    val avatarUrl =
        remember(uiState.imageUrl, serverUrl) {
            uiState.imageUrl
                ?.takeIf { it.isNotBlank() && serverUrl.isNotBlank() }
                ?.let { serverUrl.trimEnd('/') + it }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(uiState.actorName.ifEmpty { actorName }) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            contentAlignment = Alignment.Center,
        ) {
            when {
                uiState.isLoading -> CircularProgressIndicator()

                uiState.error != null -> {
                    Text(
                        text = "加载失败: ${uiState.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                uiState.videos.isEmpty() && avatarUrl == null -> {
                    Text("暂无作品", modifier = Modifier.padding(16.dp))
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // ★ 演员信息横幅
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (avatarUrl != null) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = uiState.actorName,
                                    modifier = Modifier.size(72.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("💋", style = MaterialTheme.typography.headlineMedium)
                                }
                            }
                            Column {
                                Text(
                                    text = uiState.actorName.ifEmpty { actorName },
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                                Text(
                                    text = "作品数: ${uiState.total}",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                        HorizontalDivider()

                        if (uiState.videos.isNotEmpty()) {
                            VideoGrid(
                                videos = uiState.videos,
                                onVideoClick = onVideoClick,
                                serverUrl = serverUrl,
                                modifier = Modifier.weight(1f),   // ★ 原来 fillMaxSize 会把分页条挤掉
                            )
                            PagerBar(
                                page = uiState.page,
                                totalPages = uiState.totalPages,
                                onGo = viewModel::goPage,
                            )
                        }
                    }
                }
            }
        }
    }
}
