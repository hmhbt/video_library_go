@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.videolibrary.ui.player

import android.content.res.Configuration
import androidx.annotation.OptIn as AndroidXOptIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout

// 0=适应 1=裁切 2=拉伸
@AndroidXOptIn(markerClass = [UnstableApi::class])
fun resizeModeForPreference(mode: Int): Int =
    when (mode) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }

@Composable
fun PlayerSettingsSheet(
    onDismiss: () -> Unit,
    resizeMode: Int,
    onResizeModeChange: (Int) -> Unit,
    subtitleOptions: List<SubtitleOption> = emptyList(),
    selectedSubtitle: Int? = null,
    onSubtitleSelect: (Int?) -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val maxPortraitHeight = (configuration.screenHeightDp * 0.72f).dp

    val content: @Composable () -> Unit = {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
        ) {
            Text(
                text = "播放设置",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )

            SettingsSectionTitle("画面比例")
            ChoiceRow {
                listOf(0 to "适应", 1 to "裁切", 2 to "拉伸").forEach { (mode, label) ->
                    FilterChip(
                        selected = resizeMode == mode,
                        onClick = { onResizeModeChange(mode) },
                        label = { Text(label) },
                    )
                }
            }
            if (subtitleOptions.isNotEmpty()) {
                SettingsSectionTitle("字幕")
                ChoiceRow {
                    FilterChip(
                        selected = selectedSubtitle == null,
                        onClick = { onSubtitleSelect(null) },
                        label = { Text("关闭") },
                    )
                    subtitleOptions.forEach { opt ->
                        FilterChip(
                            selected = selectedSubtitle == opt.index,
                            onClick = { onSubtitleSelect(opt.index) },
                            label = { Text(opt.label) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
    }

    if (landscape) {
        Dialog(
            onDismissRequest = onDismiss,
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
                        .clickable(onClick = onDismiss),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Surface(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .widthIn(min = 320.dp, max = 400.dp)
                            .fillMaxWidth(0.42f)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .clickable(onClick = {}),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    tonalElevation = 8.dp,
                    shadowElevation = 16.dp,
                ) {
                    content()
                }
            }
        }
    } else {
        ModalBottomSheet(onDismissRequest = onDismiss) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxPortraitHeight),
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ChoiceRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
