package com.aiplacementos.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.LearningActivityEntryDto
import com.aiplacementos.app.domain.repository.LearningRepository
import com.aiplacementos.app.ui.common.UiState
import com.aiplacementos.app.ui.common.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LearningActivityData(
    /** The server's count for the current filter, which can exceed the page held here. */
    val total: Int,
    val entries: List<LearningActivityEntryDto>,
    val stateFilter: String?,
)

/**
 * Everything the student has started, in their own words.
 *
 * Profile-owned throughout: this reads one endpoint that is scoped to the authenticated profile
 * server-side, and there is no parameter on it that could widen the scope to anybody else.
 */
class LearningActivityViewModel(
    private val learningRepository: LearningRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<LearningActivityData>>(UiState.Loading)
    val uiState: StateFlow<UiState<LearningActivityData>> = _uiState.asStateFlow()

    private val _stateFilter = MutableStateFlow<String?>(null)
    val stateFilter: StateFlow<String?> = _stateFilter.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            val filter = _stateFilter.value
            try {
                val body = learningRepository.learningActivity(state = filter)
                _uiState.value = if (body.entries.isEmpty()) {
                    UiState.Empty
                } else {
                    UiState.Success(
                        LearningActivityData(
                            total = body.total,
                            entries = body.entries,
                            stateFilter = filter,
                        ),
                    )
                }
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.toUserMessage("load your learning activity"))
            }
        }
    }

    /** [state] null clears the filter. Re-selecting the active filter clears it too. */
    fun setFilter(state: String?) {
        val next = if (state == _stateFilter.value) null else state
        if (next == _stateFilter.value) return
        _stateFilter.value = next
        load()
    }
}
