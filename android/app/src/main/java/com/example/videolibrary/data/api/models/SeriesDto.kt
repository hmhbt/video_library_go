package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SeriesDto(
    @SerialName("name") val name: String,
    @SerialName("video_count") val videoCount: Int = 0,
    @SerialName("cover_url") val coverUrl: String? = null,
    @SerialName("group") val group: String = "",
)
