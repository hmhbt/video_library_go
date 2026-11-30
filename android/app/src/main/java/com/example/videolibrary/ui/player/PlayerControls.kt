package com.example.videolibrary.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.videolibrary.R
import java.util.Locale

fun formatPlaybackTime(ms: Long): String {
    if (ms < 0) return "00:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerBottomControls(
    visible: Boolean,
    title: String,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    seekPreviewMs: Long?,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekFractionChange: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOrientationToggle: () -> Unit = {},
) {
    if (!visible) return

    val interactionSource = remember { MutableInteractionSource() }
    val progress = positionMs.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f))

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f)),
    ) {
        // ===== 顶部：返回 + 标题 + 齿轮 =====
        Row(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = "返回",
                    tint = Color.White,
                )
            }
            Text(
                text = title,
                color = Color.White,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = "设置",
                    tint = Color.White,
                )
            }
            // 全屏按钮
            IconButton(onClick = onOrientationToggle) {
                Icon(
                    painter = painterResource(R.drawable.ic_screen_rotation),
                    contentDescription = "横竖屏切换",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        // ===== 中央：快退 / 播放暂停 / 快进 =====
        Row(
            modifier = Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onSeekBy(-10_000L) },
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_rew10),
                    contentDescription = "快退10秒",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }

            IconButton(
                onClick = onPlayPause,
                modifier = Modifier.size(64.dp),
            ) {
                Icon(
                    painter =
                        if (isPlaying) {
                            painterResource(R.drawable.ic_pause)
                        } else {
                            painterResource(R.drawable.ic_play)
                        },
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
            }

            IconButton(
                onClick = { onSeekBy(10_000L) },
                modifier = Modifier.size(56.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ff10),
                    contentDescription = "快进10秒",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        // ===== 底部：进度条 + 时间 =====
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Slider(
                value = progress,
                onValueChange = { newPos ->
                    val fraction = if (durationMs > 0) newPos / durationMs.toFloat() else 0f
                    onSeekFractionChange(fraction.coerceIn(0f, 1f))
                },
                onValueChangeFinished = { onSeekFinished() },
                valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                interactionSource = interactionSource,
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = interactionSource,
                        thumbSize = DpSize(4.dp, 16.dp),
                        colors =
                            SliderDefaults.colors(
                                thumbColor = Color.White,
                            ),
                    )
                },
                track = { state ->
                    SliderDefaults.Track(
                        sliderState = state,
                        modifier = Modifier.height(3.dp),
                        colors =
                            SliderDefaults.colors(
                                activeTrackColor = Color(0xFFC2185B),
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                            ),
                    )
                },
            )

            // 时间显示：当前 / 总时长
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatPlaybackTime(seekPreviewMs ?: positionMs),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                )
                Text(
                    text = formatPlaybackTime(durationMs),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}
