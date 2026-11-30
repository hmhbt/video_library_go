@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** 作品墙通用页码条：34dp 紧凑按钮、靠边补齐到 5 个、整体居中、箭头与数字统一加粗 */
@Composable
fun PagerBar(
    page: Int,
    totalPages: Int,
    onGo: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bold: Boolean = true,           // ★ 默认加粗：首页/搜索/演员三处不用传参
) {
    if (totalPages <= 1) return
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PagerButton("«", page > 1, false, weight) { onGo(1) }
        PagerButton("‹", page > 1, false, weight) { onGo(page - 1) }
        val window = 5
        var from = (page - 2).coerceAtLeast(1)
        var to = (page + 2).coerceAtMost(totalPages)
        if (from == 1) to = window.coerceAtMost(totalPages)
        if (to == totalPages) from = (totalPages - window + 1).coerceAtLeast(1)
        for (p in from..to) {
            PagerButton("$p", true, p == page, weight) { onGo(p) }
        }
        PagerButton("›", page < totalPages, false, weight) { onGo(page + 1) }
        PagerButton("»", page < totalPages, false, weight) { onGo(totalPages) }
    }
}

@Composable
private fun PagerButton(
    label: String,
    enabled: Boolean,
    current: Boolean,
    fontWeight: FontWeight = FontWeight.Bold,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = fontWeight,
            maxLines = 1,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                current -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}