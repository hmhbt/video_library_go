package com.example.videolibrary.data.repository

import android.content.Context
import com.example.videolibrary.data.api.ApiClient
import com.example.videolibrary.data.api.models.CategoryDetailDto
import com.example.videolibrary.data.api.models.GenreDto
import com.example.videolibrary.data.api.models.SeriesDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class CategoryRepository(
    context: Context,
) {
    private val apiClient = ApiClient(context.applicationContext)

    suspend fun getGenres(): List<GenreDto> =
        withContext(Dispatchers.IO) { apiClient.apiService.first().getGenres() }

    suspend fun getSeries(): List<SeriesDto> =
        withContext(Dispatchers.IO) { apiClient.apiService.first().getSeries() }

    suspend fun getGenreDetail(name: String, page: Int, perPage: Int): CategoryDetailDto =
        withContext(Dispatchers.IO) {
            val dto = apiClient.apiService.first().getGenreDetail(name, page, perPage)
            VideoCache.putAll(dto.videos) // ★ 当前页写缓存：详情页命中完整 DTO（含 posterUrl）
            dto
        }

    suspend fun getSeriesDetail(name: String, page: Int, perPage: Int): CategoryDetailDto =
        withContext(Dispatchers.IO) {
            val dto = apiClient.apiService.first().getSeriesDetail(name, page, perPage)
            VideoCache.putAll(dto.videos)
            dto
        }
}