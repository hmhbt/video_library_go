package com.example.videolibrary.data.api

import android.content.Context
import com.example.videolibrary.BuildConfig
import com.example.videolibrary.data.repository.ConfigRepository
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

class ApiClient(
    context: Context,
) {
    private val configRepo = ConfigRepository(context.applicationContext)

    // kotlinx-serialization Json 实例
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

    // 暴露 ApiService 的 Flow，地址变了自动重建
    val apiService: Flow<ApiService> =
        configRepo.serverUrl.map { baseUrl ->
            buildRetrofit(baseUrl)
        }

    // 给不需要 Flow 的调用方用的快捷方法（取最新一次的值）
    private var _currentService: ApiService? = null
    val currentService: ApiService
        get() =
            _currentService
                ?: buildRetrofit(BuildConfig.DEFAULT_SERVER_URL).also { _currentService = it }

    // 启动后调用一次，预热
    suspend fun initialize() {
        configRepo.serverUrl.collect { url ->
            _currentService = buildRetrofit(url)
        }
    }

    private fun buildRetrofit(baseUrl: String): ApiService {
        val normalizedUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit
            .Builder()
            .baseUrl(normalizedUrl)
            .client(
                OkHttpClient
                    .Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build(),
            )
            // ↓ 之前是 GsonConverterFactory.create()
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(ApiService::class.java)
    }
}
