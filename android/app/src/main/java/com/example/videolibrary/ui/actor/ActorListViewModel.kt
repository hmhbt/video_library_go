package com.example.videolibrary.ui.actor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videolibrary.data.api.models.ActorDto
import com.example.videolibrary.data.repository.ActorRepository
import com.example.videolibrary.ui.components.groupSortKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActorListUiState(
    val isLoading: Boolean = false,
    // 已按首字母排好序的分组；对齐 Web 的 actors.html
    val groups: List<Pair<String, List<ActorDto>>> = emptyList(),
    val error: String? = null,
)

class ActorListViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val repo = ActorRepository(application.applicationContext)
    private val _uiState = MutableStateFlow(ActorListUiState())
    val uiState: StateFlow<ActorListUiState> = _uiState.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _uiState.value = ActorListUiState(isLoading = true)
            try {
                val list = repo.getActors()
                val groups =
                    list
                        .groupBy { it.group.ifBlank { "#" } }
                        // ★ 0 最前、A-Z、# 最后，和右侧字母栏一致
                        .toSortedMap(compareBy<String> { groupSortKey(it) }.thenBy { it })
                        .map { (k, v) -> k to v }
                _uiState.value = ActorListUiState(isLoading = false, groups = groups)
            } catch (e: Exception) {
                _uiState.value = ActorListUiState(isLoading = false, error = e.message ?: "加载失败")
            }
        }
    }
}