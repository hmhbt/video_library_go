package com.example.videolibrary.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.videolibrary.data.repository.ConfigRepository
import com.example.videolibrary.BuildConfig
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configRepo = remember { ConfigRepository(context) }

    val currentUrl by configRepo.serverUrl.collectAsState(initial = BuildConfig.DEFAULT_SERVER_URL)
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }

    // ★ 明文提醒：只警告不硬拦截，10.0.2.2 是 NSC 已放行的模拟器调试地址
    val cleartextWarning =
        urlInput.startsWith("http://", ignoreCase = true) &&
                !urlInput.contains("10.0.2.2")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) { Text("←") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
        ) {
            Text("服务器地址", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("https://ip(域名):port/") },   // ★ 原来是 http://ip:port/
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "请填写 HTTPS 地址，例如 https://www.example.com:8000/\n" +
                        "• 换域名/ip/端口直接改这里，无需重装 App\n" +
                        "• 内网自签证书：需在手机安装根 CA，证书需包含此处的域名或 IP\n" +
                        "• 禁用明文 http:// 仅模拟器 10.0.2.2 可用，其他地址会被拦截",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (cleartextWarning) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚠️ 禁用明文 HTTP，请改用 https://",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    scope.launch {
                        configRepo.saveServerUrl(urlInput.trim())
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("保存")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "当前地址: $currentUrl",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
