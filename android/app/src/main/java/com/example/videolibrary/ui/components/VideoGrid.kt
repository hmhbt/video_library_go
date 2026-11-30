@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.videolibrary.data.api.models.VideoDto

@Suppress("FunctionName")
@Composable
fun VideoGrid(
    videos: List<VideoDto>,
    onVideoClick: (String) -> Unit,
    serverUrl: String,
    modifier: Modifier = Modifier,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState =
        androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
) {
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
        columns =
            androidx.compose.foundation.lazy.grid.GridCells
                .Adaptive(minSize = 120.dp),
        state = gridState,          // ★ 新增这一行
        modifier = modifier,
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(videos.size) { index ->
            val video = videos[index]
            VideoGridItem(
                video = video,
                serverUrl = serverUrl,
                onClick = {
                    val id = video.id
                    if (!id.isNullOrBlank()) {
                        onVideoClick(id)
                    }
                },
            )
        }
    }
}

@Suppress("FunctionName")
@Composable
fun VideoGridItem(
    video: VideoDto,
    serverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clickable { onClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Box {
            // 海报：拼完整 URL
            val fullPosterUrl =
                if (video.posterUrl.isNullOrBlank()) {
                    null
                } else if (video.posterUrl!!.startsWith("http")) {
                    video.posterUrl
                } else {
                    serverUrl.trim().trimEnd('/') + video.posterUrl
                }

            if (fullPosterUrl != null) {
                AsyncImage(
                    model = fullPosterUrl,
                    contentDescription = video.displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }

            // ★ 标题始终显示在底部（不管有没有海报）
            Box(
                modifier =
                    Modifier
                        .align(androidx.compose.ui.Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(4.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = MaterialTheme.shapes.extraSmall,
                ) {
                    Text(
                        text = video.displayTitle,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }

            // 播放次数角标
            if (video.playCount != null && video.playCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    shape = MaterialTheme.shapes.small,
                    modifier =
                        Modifier
                            .align(androidx.compose.ui.Alignment.TopEnd)
                            .padding(4.dp),
                ) {
                    Text(
                        text = "▶ ${video.playCount}",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
