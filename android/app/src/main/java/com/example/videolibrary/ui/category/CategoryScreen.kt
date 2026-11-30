@file:Suppress("ktlint:standard:no-wildcard-imports")

package com.example.videolibrary.ui.category

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.videolibrary.ui.components.AlphabetIndexBar
import com.example.videolibrary.ui.components.InlineNameSearchBar
import com.example.videolibrary.ui.components.VideoGrid
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionName")
@Composable
fun CategoryScreen(
    kind: CategoryKind,
    name: String? = null,                 // null = 总览；非 null = 作品墙
    serverUrl: String = "",
    onBackClick: () -> Unit,
    onItemClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,      // ★ 保留：作品墙态的 VideoGrid 仍需要
    viewModel: CategoryViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    // ★ 本页内嵌搜索：只按名字过滤本地已加载的全量列表，不发网络请求、不搜影片
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf<String?>(null) }
    val shownItems =
        remember(uiState.items, submittedQuery) {
            val q = submittedQuery?.trim().orEmpty()
            if (q.isEmpty()) {
                uiState.items
            } else {
                uiState.items.filter { it.name.contains(q, ignoreCase = true) }
            }
        }

    // ★ 字母索引：按「当前显示项」算下标，点字母滚到正确位置
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    LaunchedEffect(uiState.page) {
        if (name != null) gridState.animateScrollToItem(0)
    }
    val indexByGroup =
        remember(shownItems) {
            val m = mutableMapOf<String, Int>()
            shownItems.forEachIndexed { i, item ->
                m.putIfAbsent(item.group.ifBlank { "#" }, i)
            }
            m
        }

    LaunchedEffect(kind, name) {
        if (name == null) viewModel.loadList(kind) else viewModel.loadDetail(kind, name)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(uiState.title.ifEmpty { if (kind == CategoryKind.GENRE) "类型" else "系列" }) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                // ★ 只在总览态、且未展开时显示放大镜
                actions = {
                    if (name == null && !searchActive) {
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
                    placeholderText =
                        if (kind == CategoryKind.GENRE) {
                            "输入类型，回车搜索"
                        } else {
                            "输入系列，回车搜索"
                        },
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

            // ★ Box 继续提供 BoxScope：when 里的 align() 和末尾 AlphabetIndexBar 才成立
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                    uiState.error != null -> Text(
                        "加载失败: ${uiState.error}",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp).align(Alignment.Center),
                    )

                    name == null -> {
                        if (shownItems.isEmpty()) {
                            Text(
                                text = if (submittedQuery == null) {
                                    "暂无数据"
                                } else {
                                    "未找到「$submittedQuery」相关结果"
                                },
                                modifier = Modifier.padding(16.dp).align(Alignment.Center),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().padding(end = 24.dp),
                            ) {
                                items(shownItems, key = { it.name }) { item ->
                                    val cover =
                                        remember(item.coverUrl, serverUrl) {
                                            item.coverUrl
                                                ?.takeIf { it.isNotBlank() && serverUrl.isNotBlank() }
                                                ?.let { serverUrl.trimEnd('/') + it }
                                        }
                                    ListItem(
                                        headlineContent = { Text(item.name) },
                                        supportingContent = { Text("${item.videoCount} 部作品") },
                                        leadingContent = {
                                            if (cover != null) {
                                                AsyncImage(
                                                    model = cover,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(56.dp),
                                                    contentScale = ContentScale.Crop,
                                                )
                                            }
                                        },
                                        modifier = Modifier.clickable(onClick = { onItemClick(item.name) }),
                                    )
                                    HorizontalDivider()
                                }
                            }
                        }
                    }

                    uiState.videos.isEmpty() -> Text(
                        "暂无作品", Modifier.padding(16.dp).align(Alignment.Center)
                    )

                    else -> {
                        Column(Modifier.fillMaxSize()) {
                            Text(
                                "共 ${uiState.total} 部 · 第 ${uiState.page} / ${uiState.totalPages} 页",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(16.dp),
                            )
                            VideoGrid(
                                videos = uiState.videos,
                                onVideoClick = onVideoClick,
                                serverUrl = serverUrl,
                                gridState = gridState,
                                modifier = Modifier.weight(1f),   // ★ 原来 fillMaxSize 会把分页条挤掉
                            )
                            if (uiState.totalPages > 1) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 6.dp),
                                    // ★ spacedBy + CenterHorizontally：间距均匀且整行真正居中
                                    horizontalArrangement = Arrangement.spacedBy(
                                        2.dp, Alignment.CenterHorizontally,
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PagerButton("«", uiState.page > 1, false) {
                                        viewModel.goPage(kind, name, 1)
                                    }
                                    PagerButton("‹", uiState.page > 1, false) {
                                        viewModel.goPage(kind, name, uiState.page - 1)
                                    }
                                    // ★ 靠边补齐：首页显示 1..5，末页显示末 5 页
                                    val window = 5
                                    var from = (uiState.page - 2).coerceAtLeast(1)
                                    var to = (uiState.page + 2).coerceAtMost(uiState.totalPages)
                                    if (from == 1) to = window.coerceAtMost(uiState.totalPages)
                                    if (to == uiState.totalPages) {
                                        from = (uiState.totalPages - window + 1).coerceAtLeast(1)
                                    }
                                    for (p in from..to) {
                                        PagerButton("$p", true, p == uiState.page) {
                                            viewModel.goPage(kind, name, p)
                                        }
                                    }
                                    PagerButton("›", uiState.page < uiState.totalPages, false) {
                                        viewModel.goPage(kind, name, uiState.page + 1)
                                    }
                                    PagerButton("»", uiState.page < uiState.totalPages, false) {
                                        viewModel.goPage(kind, name, uiState.totalPages)
                                    }
                                }
                            }
                        }
                    }
                }

                // ★ 只在总览态、且搜索未展开/未提交时显示右侧字母条
                if (!searchActive && submittedQuery == null &&
                    name == null && shownItems.isNotEmpty()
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
/** 紧凑分页按钮：固定 32dp，避免 TextButton 默认 64dp 把整行撑出屏幕 */
@Composable
private fun PagerButton(
    label: String,
    enabled: Boolean,
    current: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,      // ★ 与 PagerBar 同
            maxLines = 1,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                current -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}