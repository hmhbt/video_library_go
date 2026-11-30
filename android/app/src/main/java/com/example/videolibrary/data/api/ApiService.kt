package com.example.videolibrary.data.api

import com.example.videolibrary.data.api.models.ActorDetailDto
import com.example.videolibrary.data.api.models.ActorDto
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.api.models.VideoListResponse
import com.example.videolibrary.data.api.models.CategoryDetailDto
import com.example.videolibrary.data.api.models.GenreDto
import com.example.videolibrary.data.api.models.SeriesDto
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {
    @GET("/api/videos")
    suspend fun getVideos(
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
        @Query("sort") sort: String = "time",
    ): VideoListResponse

    @GET("/api/videos/{id}")
    suspend fun getVideoDetail(
        @Path("id") id: String,
    ): VideoDto

    @GET("/api/videos")
    suspend fun searchVideos(
        @Query("q") query: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
        @Query("sort") sort: String = "time",
    ): VideoListResponse

    @GET("/api/videos")
    suspend fun getVideosByActor(
        @Query("actor") actor: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
        @Query("sort") sort: String = "time",
    ): VideoListResponse

    @GET("/api/actors")
    suspend fun getActors(): List<ActorDto>

    @GET("/api/actors/{id}")
    suspend fun getActorDetail(
        @Path("id") id: Long,
    ): ActorDetailDto

    @GET("/api/genres")
    suspend fun getGenres(): List<GenreDto>

    @GET("/api/genres/{name}")
    suspend fun getGenreDetail(
        @Path("name") name: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
    ): CategoryDetailDto

    @GET("/api/series")
    suspend fun getSeries(): List<SeriesDto>

    @GET("/api/series/{name}")
    suspend fun getSeriesDetail(
        @Path("name") name: String,
        @Query("page") page: Int,
        @Query("per_page") perPage: Int,
    ): CategoryDetailDto

    @POST("/api/play/{id}")
    suspend fun reportPlay(
        @Path("id") id: String,
    )
}
