package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 对应后端 SubtitleTrack；Path 字段后端标了 json:"-" 不会下发 */
@Serializable
data class SubtitleDto(
    @SerialName("url") val url: String = "",
    @SerialName("label") val label: String = "",
    @SerialName("language") val language: String = "",
    @SerialName("format") val format: String = "",   // 源格式：srt / vtt / ass
    @SerialName("default") val default: Boolean = false,
)