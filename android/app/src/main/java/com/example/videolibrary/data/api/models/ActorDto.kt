package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ActorDto(
    @SerialName("id") val id: Long = 0,              // 详情路由要用
    @SerialName("name") val name: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("video_count") val videoCount: Int = 0,
    @SerialName("group") val group: String = "",      // 首字母分组
)

//  ActorDetailDto，字段已和后端对齐
@Serializable
data class ActorDetailDto(
    @SerialName("name") val name: String,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("videos") val videos: List<VideoDto> = emptyList(),
)
