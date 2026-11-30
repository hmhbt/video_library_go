package com.example.videolibrary.util
import com.example.videolibrary.BuildConfig

object Constants {
    // 不再硬编码，从 BuildConfig 读（构建时注入）
    const val DEFAULT_SERVER_URL = BuildConfig.DEFAULT_SERVER_URL

    // 分页
    const val DEFAULT_PAGE_SIZE = 100
    const val MAX_PAGE_SIZE = 500

    // 图片缓存
    const val POSTER_CACHE_SIZE = 256 * 1024 * 1024L // 256MB

    // DataStore keys
    const val PREF_SERVER_URL = "server_url"
    const val PREF_API_TOKEN = "api_token"
}
