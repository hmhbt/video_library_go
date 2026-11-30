package com.example.videolibrary.ui.actor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.repository.ActorRepository
import com.example.videolibrary.data.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActorUiState(
    val isLoading: Boolean = false,
    val actorName: String = "",
    val imageUrl: String? = null,
    val videos: List<VideoDto> = emptyList(),
    val error: String? = null,
    val total: Int = 0,
    val page: Int = 1,
    val perPage: Int = 24,
    val totalPages: Int = 1,
)

class ActorViewModel(
    application: Application,
) : AndroidViewModel(application) {
    companion object { const val PAGE_SIZE = 24 }

    private val actorRepo = ActorRepository(application.applicationContext)
    private val videoRepo = VideoRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(ActorUiState())
    val uiState: StateFlow<ActorUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var currentActor = ""
    private var cachedImageUrl: String? = null

    fun loadActor(actorName: String, page: Int = 1) {
        currentActor = actorName
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = page == 1, actorName = actorName, error = null)
            }
            try {
                // ★ 头像：/api/actors 总览与 /api/actors/{id} 用的是同一个封面子查询，质量不降
                if (page == 1 || cachedImageUrl == null) {
                    val actors = try {
                        actorRepo.getActors()
                    } catch (e: CancellationException) {
                        throw e                    // ★ 取消必须继续传播
                    } catch (e: Exception) {
                        null                       // 头像失败不影响主流程
                    }
                    cachedImageUrl = actors
                        ?.firstOrNull { it.name == actorName }
                        ?.imageUrl
                        ?.takeIf { it.isNotBlank() }
                }
                val r = videoRepo.getVideosByActor(actorName, page, PAGE_SIZE)
                val pp = r.perPage.takeIf { it > 0 } ?: PAGE_SIZE
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        imageUrl = cachedImageUrl,
                        videos = r.videos,
                        total = r.total,
                        page = r.page,
                        perPage = pp,
                        totalPages = ((r.total + pp - 1) / pp).coerceAtLeast(1),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = e.message ?: "加载失败")
                }
            }
        }
    }

    fun goPage(p: Int) {
        val s = _uiState.value
        val target = p.coerceIn(1, s.totalPages)
        if (target == s.page && !s.isLoading) return
        loadActor(currentActor, target)
    }
}
