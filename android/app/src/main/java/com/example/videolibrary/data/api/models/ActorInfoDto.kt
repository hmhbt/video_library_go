package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ActorInfoDto(
    @SerialName("id") val id: Long = 0,
    @SerialName("name") val name: String = "",
    @SerialName("role") val role: String = "",
    @SerialName("thumb") val thumb: String? = null, // omitempty，无图时字段不存在
)