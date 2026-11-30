@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ★ 字母栏固定顺序：0（0-9）在最上，A-Z 竖排，#（其它符号）在最下
val ALPHABET_INDEX: List<String> =
    listOf("0") + ('A'..'Z').map { it.toString() } + listOf("#")

// ★ 统一排序键：0 → 0，A..Z → 1..26，# 及其它 → 27（永远排最后）
fun groupSortKey(group: String): Int =
    when {
        group == "0" -> 0
        group.length == 1 && group[0] in 'A'..'Z' -> group[0] - 'A' + 1
        else -> 27
    }

/**
 * 右侧竖排 A-Z 索引条。作为 BoxScope 扩展，直接贴到父 Box 的 CenterEnd。
 * 调用方负责传入「有哪些字母有内容」以及点击后的滚动行为。
 */
@Composable
fun BoxScope.AlphabetIndexBar(
    available: Set<String>,
    onLetterClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ALPHABET_INDEX.forEach { letter ->
            val enabled = letter in available
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .width(22.dp)
                        .clickable(enabled = enabled) { onLetterClick(letter) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = letter,
                    fontSize = 10.sp,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    color =
                        if (enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
                        },
                )
            }
        }
    }
}