package com.example.videolibrary.data.repository

import android.content.Context
import com.example.videolibrary.data.api.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class PlayStatsRepository(
    context: Context,
) {
    private val apiClient = ApiClient(context.applicationContext)

    suspend fun reportPlay(videoId: String) =
        withContext(Dispatchers.IO) {
            apiClient.apiService.first().reportPlay(videoId)
        }
}
