package com.example.videolibrary.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.repository.VideoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val isLoading: Boolean = false,
    val video: VideoDto? = null,
    val error: String? = null,
)

class DetailViewModel(
    application: Application,
    savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    private val videoRepo = VideoRepository(application.applicationContext)

    // key 跟 NavGraph 路由参数名一致："videoId"
    private val videoId: String = savedStateHandle.get<String>("videoId") ?: ""

    private val _uiState = MutableStateFlow(DetailUiState(isLoading = true))
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    init {
        loadVideoDetail()
    }

    fun loadVideoDetail() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                if (videoId.isBlank()) {
                    throw IllegalArgumentException("缺少视频ID")
                }

                // ★ 从缓存取，不走网络
                val cached = videoRepo.getVideoFromCache(videoId)
                if (cached != null) {
                    _uiState.update {
                        it.copy(isLoading = false, video = cached)
                    }
                } else {
                    // 缓存没有（比如用户直接 deep link 进来没经过首页）
                    throw IllegalStateException("视频未加载，请返回首页重新进入")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "加载失败",
                    )
                }
            }
        }
    }
}
