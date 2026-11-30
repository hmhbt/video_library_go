package com.example.videolibrary.ui.category

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.VideoDto
import com.example.videolibrary.data.repository.CategoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.example.videolibrary.ui.components.groupSortKey

enum class CategoryKind { GENRE, SERIES }

data class CategoryItem(
    val name: String,
    val videoCount: Int,
    val coverUrl: String?,
    val group: String = "",   // ★ 首字母（0 / A-Z / #）
)

data class CategoryUiState(
    val isLoading: Boolean = false,
    val title: String = "",
    val items: List<CategoryItem> = emptyList(),   // 总览用
    val videos: List<VideoDto> = emptyList(),      // 详情用
    val error: String? = null,
    // ★ 作品墙分页
    val page: Int = 1,
    val perPage: Int = 24,
    val total: Int = 0,
    val totalPages: Int = 1,
)

class CategoryViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val repo = CategoryRepository(application.applicationContext)
    companion object {
        const val PAGE_SIZE = 24
    }
    private val _uiState = MutableStateFlow(CategoryUiState())
    val uiState: StateFlow<CategoryUiState> = _uiState.asStateFlow()

    fun loadList(kind: CategoryKind) {
        viewModelScope.launch {
            _uiState.value = CategoryUiState(
                isLoading = true,
                title = if (kind == CategoryKind.GENRE) "类型" else "系列",
            )
            try {
                val items =
                    when (kind) {
                        CategoryKind.GENRE -> repo.getGenres().map { CategoryItem(it.name, it.videoCount, it.coverUrl, it.group) }
                        CategoryKind.SERIES -> repo.getSeries().map { CategoryItem(it.name, it.videoCount, it.coverUrl, it.group) }
                    }.sortedWith(
                        compareBy<CategoryItem> { groupSortKey(it.group) }.thenBy { it.name },
                    )
                _uiState.value = CategoryUiState(title = titleOf(kind), items = items)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e   // ★ 取消必须继续向上传播，不能转成 error 状态
            } catch (e: Exception) {
                _uiState.value = CategoryUiState(title = titleOf(kind), error = e.message ?: "加载失败")
            }
        }
    }

    fun loadDetail(kind: CategoryKind, name: String, page: Int = 1) {
        viewModelScope.launch {
            _uiState.value = CategoryUiState(isLoading = true, title = name, page = page)
            try {
                val dto =
                    when (kind) {
                        CategoryKind.GENRE -> repo.getGenreDetail(name, page, PAGE_SIZE)
                        CategoryKind.SERIES -> repo.getSeriesDetail(name, page, PAGE_SIZE)
                    }
                _uiState.value = CategoryUiState(
                    title = name,
                    videos = dto.videos,
                    page = dto.page,
                    perPage = dto.perPage,
                    total = dto.total,
                    totalPages = dto.totalPages.coerceAtLeast(1),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = CategoryUiState(title = name, error = e.message ?: "加载失败")
            }
        }
    }

    fun goPage(kind: CategoryKind, name: String, page: Int) {
        val last = _uiState.value.totalPages.coerceAtLeast(1)
        val p = page.coerceIn(1, last)
        if (p == _uiState.value.page && !_uiState.value.isLoading) return
        loadDetail(kind, name, p)
    }

    private fun titleOf(kind: CategoryKind) = if (kind == CategoryKind.GENRE) "类型" else "系列"
}