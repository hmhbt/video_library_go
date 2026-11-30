package com.example.videolibrary.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.repository.ConfigRepository
import com.example.videolibrary.data.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = false,
    val videos: List<VideoDto> = emptyList(),
    val error: String? = null,
    val serverUrl: String = "",
    val total: Int = 0,
    val page: Int = 1,
    val perPage: Int = 24,
    val totalPages: Int = 1,
)

class HomeViewModel(
    application: Application,
) : AndroidViewModel(application) {
    companion object { const val PAGE_SIZE = 24 }

    private val videoRepo = VideoRepository(application.applicationContext)
    private val configRepo = ConfigRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        // ★ 收集 serverUrl 是常驻协程，不受 loadJob 影响
        viewModelScope.launch {
            configRepo.serverUrl.collect { url ->
                _uiState.update { it.copy(serverUrl = url) }
            }
        }
        loadVideos(1)
    }

    fun loadVideos(page: Int = 1) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = page == 1, error = null) }
            try {
                val r = videoRepo.getVideos(page, PAGE_SIZE)
                val pp = r.perPage.takeIf { it > 0 } ?: PAGE_SIZE
                _uiState.update {
                    it.copy(
                        isLoading = false,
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
        loadVideos(target)
    }
}
