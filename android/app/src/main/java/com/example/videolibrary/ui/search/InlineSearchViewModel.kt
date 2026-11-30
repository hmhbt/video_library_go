package com.example.videolibrary.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.repository.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InlineSearchUiState(
    val active: Boolean = false,
    val query: String = "",
    val submitted: String? = null,
    val isLoading: Boolean = false,
    val results: List<VideoDto> = emptyList(),
    val error: String? = null,
    val total: Int = 0,
    val page: Int = 1,
    val perPage: Int = 24,
    val totalPages: Int = 1,
)

class InlineSearchViewModel(
    application: Application,
) : AndroidViewModel(application) {
    companion object { const val PAGE_SIZE = 24 }

    private val repo = VideoRepository(application.applicationContext)
    private val _uiState = MutableStateFlow(InlineSearchUiState())
    val uiState: StateFlow<InlineSearchUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var currentQuery = ""

    fun open() {
        _uiState.update { it.copy(active = true) }
    }

    fun onQueryChange(q: String) {
        _uiState.update { it.copy(query = q) }
    }

    fun close() {
        loadJob?.cancel()
        currentQuery = ""
        _uiState.value = InlineSearchUiState()
    }

    fun submit() {
        val q = _uiState.value.query.trim()
        if (q.isEmpty()) return
        currentQuery = q
        load(1)
    }

    fun goPage(p: Int) {
        val s = _uiState.value
        val target = p.coerceIn(1, s.totalPages)
        if (target == s.page && !s.isLoading) return
        load(target)
    }

    private fun load(page: Int) {
        loadJob?.cancel()
        val q = currentQuery
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    submitted = q,
                    isLoading = page == 1,
                    error = null,
                    results = if (page == 1) emptyList() else it.results,
                )
            }
            try {
                val r = repo.searchVideos(q, page, PAGE_SIZE)
                val pp = r.perPage.takeIf { it > 0 } ?: PAGE_SIZE
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        results = r.videos,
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
                    it.copy(isLoading = false, error = e.message ?: "搜索失败")
                }
            }
        }
    }
}