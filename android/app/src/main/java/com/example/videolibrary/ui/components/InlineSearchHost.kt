@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.videolibrary.ui.search.InlineSearchUiState

/**
 * 原地内嵌搜索：展开时顶部插一行搜索栏；回车提交后下方切换成结果，
 * 未提交或关闭时显示原页面内容。不跳转、不新建页面。
 */
@Composable
fun InlineSearchHost(
    state: InlineSearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    onGo: (Int) -> Unit,          // ★ 新增
    serverUrl: String,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    originalContent: @Composable BoxScope.() -> Unit,
) {
    // ★ 展开时按系统返回键 = 收起搜索，而不是退出页面
    BackHandler(enabled = state.active) { onClose() }

    Column(modifier = modifier) {
        if (state.active) {
            InlineSearchBar(
                query = state.query,
                onQueryChange = onQueryChange,
                onSubmit = onSubmit,
                onClose = onClose,
            )
        }

        if (state.submitted != null) {
            InlineSearchResults(
                state = state,
                serverUrl = serverUrl,
                onVideoClick = onVideoClick,
                onGo = onGo,                  // ★ 新增
                modifier = Modifier.weight(1f),
            )
        } else {
            // ★ BoxScope 传给 lambda，原页面里的 Modifier.align(...) 才不报 unresolved
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { originalContent() }
        }
    }
}

@Composable
private fun InlineSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text("输入关键词，回车搜索") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "关闭搜索")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
            KeyboardActions(
                onSearch = { onSubmit() },
                onDone = { onSubmit() },   // 部分输入法发 onDone，一起接住
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester),
    )
}

@Composable
private fun InlineSearchResults(
    state: InlineSearchUiState,
    serverUrl: String,
    onVideoClick: (String) -> Unit,
    onGo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when {
            state.isLoading -> CircularProgressIndicator()

            state.error != null ->
                Text(
                    text = "搜索失败: ${state.error}",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp),
                )

            state.results.isEmpty() ->
                Text(
                    text = "未找到「${state.submitted}」相关视频",
                    modifier = Modifier.padding(16.dp),
                )

            else ->
                Column(Modifier.fillMaxSize()) {
                    Text(
                        text = "共 ${state.total} 部 · 第 ${state.page} / ${state.totalPages} 页",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                    VideoGrid(
                        videos = state.results,
                        onVideoClick = onVideoClick,
                        serverUrl = serverUrl,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                    PagerBar(
                        page = state.page,
                        totalPages = state.totalPages,
                        onGo = onGo,
                    )
                }
        }
    }
}