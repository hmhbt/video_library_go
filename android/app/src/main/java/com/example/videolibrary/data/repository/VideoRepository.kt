package com.example.videolibrary.data.repository

import android.content.Context
import com.example.videolibrary.data.api.ApiClient
import com.example.videolibrary.data.api.models.VideoDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.example.videolibrary.data.api.models.VideoListResponse

class VideoRepository(
    context: Context,
) {
    private val apiClient = ApiClient(context.applicationContext)

    suspend fun getVideos(page: Int, perPage: Int): VideoListResponse =
        withContext(Dispatchers.IO) {
            val r = apiClient.apiService.first()
                .getVideos(page, perPage, "time")
            VideoCache.putAll(r.videos)
            r
        }

    // 不走网络，直接从全局缓存取
    fun getVideoFromCache(videoId: String): VideoDto? = VideoCache.get(videoId)

    suspend fun getVideoDetail(videoId: String): VideoDto =
        withContext(Dispatchers.IO) {
            // 先查缓存
            VideoCache.get(videoId)?.let { return@withContext it }
            // 缓存没有才走网络
            apiClient.apiService.first().getVideoDetail(videoId)
        }

    suspend fun searchVideos(query: String, page: Int, perPage: Int): VideoListResponse =
        withContext(Dispatchers.IO) {
            val r = apiClient.apiService.first()
                .searchVideos(query, page, perPage, "time")
            VideoCache.putAll(r.videos)
            r
        }

    suspend fun getVideosByActor(actor: String, page: Int, perPage: Int): VideoListResponse =
        withContext(Dispatchers.IO) {
            val r = apiClient.apiService.first()
                .getVideosByActor(actor, page, perPage, "time")
            // ★ 原来这里没写缓存 → 演员页第 31 部之后点详情会命中残缺 DTO、只剩文字
            VideoCache.putAll(r.videos)
            r
        }
}
