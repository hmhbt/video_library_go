package com.example.videolibrary.data.api.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VideoDto(
    @SerialName("base_name") val id: String,
    @SerialName("title") val title: String? = null,
    @SerialName("num") val num: String? = null,
    @SerialName("poster_path") val posterUrl: String? = null,
    @SerialName("video_path") val videoUrl: String? = null,
    @SerialName("fanart_path") val fanartUrl: String? = null,
    @SerialName("extrafanart") val extraFanart: List<String>? = null,
    @SerialName("extras") val extras: List<ExtraVideoDto>? = null,
    @SerialName("plot") val plot: String? = null,
    @SerialName("runtime") val durationRaw: String? = null,
    @SerialName("mpaa") val mpaa: String? = null,
    @SerialName("premiered") val premiered: String? = null,
    @SerialName("country") val country: String? = null,
    @SerialName("director") val director: String? = null,
    @SerialName("genre") val genresRaw: String = "",
    @SerialName("actors") val actorsRaw: String = "",
    @SerialName("actor_infos") val actorInfos: List<ActorInfoDto>? = null,
    @SerialName("tag") val tag: String? = null,
    @SerialName("container") val container: String? = null,
    @SerialName("fileSize") val fileSize: String? = null,
    @SerialName("ModTime") val modTime: String? = null,
    @SerialName("play_count") val playCount: Int? = null,
    @SerialName("subtitles") val subtitles: List<SubtitleDto> = emptyList(),

) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: id

    val durationMinutes: Int?
        get() = durationRaw?.toIntOrNull()

    val genres: List<String>
        get() =
            if (genresRaw.isBlank()) {
                emptyList()
            } else {
                genresRaw.split("、", ",").map { it.trim() }.filter { it.isNotEmpty() }
            }

    val actors: List<String>
        get() =
            if (actorsRaw.isBlank()) {
                emptyList()
            } else {
                actorsRaw.split("、", ",").map { it.trim() }.filter { it.isNotEmpty() }
            }
}
@Serializable
data class ExtraVideoDto(
    @SerialName("title") val title: String = "",
    @SerialName("url") val url: String = "",
)