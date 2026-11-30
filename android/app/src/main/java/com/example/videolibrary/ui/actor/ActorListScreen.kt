@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.actor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.videolibrary.ui.components.AlphabetIndexBar
import com.example.videolibrary.ui.components.InlineNameSearchBar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionName")
@Composable
fun ActorListScreen(
    serverUrl: String = "",
    onBackClick: () -> Unit,
    onActorClick: (String) -> Unit,   // 仍传名字，复用现有 actor/{actorName} 路由
    viewModel: ActorListViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    // ★ 本页内嵌搜索：按演员名过滤本地全量分组，不发网络请求、不搜影片
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf<String?>(null) }
    val shownGroups =
        remember(uiState.groups, submittedQuery) {
            val q = submittedQuery?.trim().orEmpty()
            if (q.isEmpty()) {
                uiState.groups
            } else {
                // 保留原分组顺序与字母头，只丢掉组内没命中的演员；空组整组移除
                uiState.groups.mapNotNull { (letter, actors) ->
                    val hit = actors.filter { it.name.contains(q, ignoreCase = true) }
                    if (hit.isEmpty()) null else letter to hit
                }
            }
        }

    // ★ 每组 = 1 个 header item + N 个演员 item，累计出真实 LazyColumn 下标
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val indexByGroup =
        remember(shownGroups) {
            val m = mutableMapOf<String, Int>()
            var idx = 0
            shownGroups.forEach { (letter, actors) ->
                m.putIfAbsent(letter, idx)
                idx += 1 + actors.size
            }
            m
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("演员") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (!searchActive) {
                        IconButton(onClick = { searchActive = true }) {
                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (searchActive) {
                InlineNameSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholderText = "输入演员，回车搜索",
                    onSubmit = {
                        val q = searchQuery.trim()
                        if (q.isNotEmpty()) {
                            submittedQuery = q
                            scope.launch { listState.animateScrollToItem(0) }
                        }
                    },
                    onClose = {
                        searchActive = false
                        searchQuery = ""
                        submittedQuery = null
                        scope.launch { listState.animateScrollToItem(0) }
                    },
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    uiState.error != null -> Text(
                        "加载失败: ${uiState.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp).align(Alignment.Center),
                    )
                    shownGroups.isEmpty() -> Text(
                        text = if (submittedQuery == null) {
                            "暂无演员"
                        } else {
                            "未找到「$submittedQuery」相关演员"
                        },
                        modifier = Modifier.padding(16.dp).align(Alignment.Center),
                    )
                    else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(end = 24.dp),
                    ) {
                        shownGroups.forEach { (letter, actors) ->
                            item {
                                Text(
                                    text = letter,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                            items(actors, key = { it.id }) { actor ->
                                val avatar =
                                    remember(actor.imageUrl, serverUrl) {
                                        actor.imageUrl
                                            ?.takeIf { it.isNotBlank() && serverUrl.isNotBlank() }
                                            ?.let { serverUrl.trimEnd('/') + it }
                                    }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onActorClick(actor.name) }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (avatar != null) {
                                        AsyncImage(
                                            model = avatar,
                                            contentDescription = actor.name,
                                            modifier = Modifier.size(48.dp).clip(CircleShape),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        Box(
                                            Modifier.size(48.dp).clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center,
                                        ) { Text("💋") }
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(actor.name, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            "${actor.videoCount} 部作品",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ★ 搜索未展开/未提交时才显示，与顶部放大镜互不干扰
                if (!searchActive && submittedQuery == null &&
                    shownGroups.isNotEmpty()
                ) {
                    AlphabetIndexBar(
                        available = indexByGroup.keys,
                        onLetterClick = { letter ->
                            indexByGroup[letter]?.let { idx ->
                                scope.launch { listState.animateScrollToItem(idx) }
                            }
                        },
                    )
                }
            }
        }
    }
}