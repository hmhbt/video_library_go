package com.example.videolibrary.data.repository

import android.content.Context
import com.example.videolibrary.data.api.ApiClient
import com.example.videolibrary.data.api.models.ActorDetailDto
import com.example.videolibrary.data.api.models.ActorDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ActorRepository(
    context: Context,
) {
    private val apiClient = ApiClient(context.applicationContext)

    suspend fun getActors(): List<ActorDto> =
        withContext(Dispatchers.IO) {
            apiClient.apiService.first().getActors()
        }

    suspend fun getActorDetail(id: Long): ActorDetailDto =
        withContext(Dispatchers.IO) {
            apiClient.apiService.first().getActorDetail(id)
        }
}