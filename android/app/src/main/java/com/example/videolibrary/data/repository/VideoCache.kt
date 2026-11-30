package com.example.videolibrary.data.repository

import com.example.videolibrary.data.api.models.VideoDto

object VideoCache {
    private val videoMap = mutableMapOf<String, VideoDto>()

    fun putAll(videos: List<VideoDto>) {
        videos.forEach { videoMap[it.id] = it }
    }

    fun get(videoId: String): VideoDto? = videoMap[videoId]

    fun clear() = videoMap.clear()
}
