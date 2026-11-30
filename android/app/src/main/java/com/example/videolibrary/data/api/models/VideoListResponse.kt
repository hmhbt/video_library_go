package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VideoListResponse(
    @SerialName("videos") val videos: List<VideoDto> = emptyList(),
    @SerialName("total") val total: Int = 0,
    @SerialName("page") val page: Int = 1,
    @SerialName("per_page") val perPage: Int = 100,
    @SerialName("letter") val letter: String? = null,
    @SerialName("sort") val sort: String? = null,
)
