package com.aiplacementos.app.ui.jobhuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiplacementos.app.data.remote.JobApplicationDto
import com.aiplacementos.app.domain.repository.JobApplicationsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ApplicationsListUiState {
    val filter: String?

    data class Loading(override val filter: String?) : ApplicationsListUiState
    data class Error(override val filter: String?, val message: String, val isOffline: Boolean) : ApplicationsListUiState
    data class Ready(
        override val filter: String?,
        val applications: List<JobApplicationDto>,
        /** The last page came back full, so there may be more. */
        val canLoadMore: Boolean,
        val loadingMore: Boolean = false,
        val refreshing: Boolean = false,
        val notice: String? = null,
    ) : ApplicationsListUiState
}

/**
 * Every application, newest first, optionally narrowed to one status -- filtered by the
 * server, so the count shown is the real count and not a page's worth.
 */
class ApplicationsListViewModel(
    private val repository: JobApplicationsRepository,
    private val pageSize: Int = JobApplicationsRepository.MAX_PAGE_SIZE,
) : ViewModel() {
    private val _uiState = MutableStateFlow<ApplicationsListUiState>(ApplicationsListUiState.Loading(filter = null))
    val uiState: StateFlow<ApplicationsListUiState> = _uiState.asStateFlow()

    /** Reload the first page, keeping what is shown on screen while it loads. */
    fun load() {
        val filter = _uiState.value.filter
        val shown = (_uiState.value as? ApplicationsListUiState.Ready)?.takeIf { it.filter == filter }
        _uiState.value = shown?.copy(refreshing = true, notice = null) ?: ApplicationsListUiState.Loading(filter)
        viewModelScope.launch {
            try {
                val page = repository.listApplications(status = filter, limit = pageSize, offset = 0)
                if (_uiState.value.filter != filter) return@launch
                _uiState.value = ApplicationsListUiState.Ready(filter, page, canLoadMore = page.size >= pageSize)
            } catch (e: Exception) {
                if (_uiState.value.filter != filter) return@launch
                val message = e.jobHuntOsMessage("load your applications")
                _uiState.value = shown?.copy(refreshing = false, notice = message)
                    ?: ApplicationsListUiState.Error(filter, message, e.isOffline())
            }
        }
    }

    fun setFilter(status: String?) {
        if (status == _uiState.value.filter) return
        _uiState.value = ApplicationsListUiState.Loading(status)
        load()
    }

    fun loadMore() {
        val ready = _uiState.value as? ApplicationsListUiState.Ready ?: return
        if (!ready.canLoadMore || ready.loadingMore) return
        _uiState.value = ready.copy(loadingMore = true, notice = null)
        viewModelScope.launch {
            try {
                val page = repository.listApplications(
                    status = ready.filter,
                    limit = pageSize,
                    offset = ready.applications.size,
                )
                update(ready.filter) { state ->
                    // An application created meanwhile shifts the pages by one; never show a row twice.
                    val known = state.applications.mapTo(HashSet()) { it.id }
                    state.copy(
                        applications = state.applications + page.filterNot { it.id in known },
                        canLoadMore = page.size >= pageSize,
                    )
                }
            } catch (e: Exception) {
                val message = e.jobHuntOsMessage("load more applications")
                update(ready.filter) { it.copy(notice = message) }
            } finally {
                update(ready.filter) { it.copy(loadingMore = false) }
            }
        }
    }

    fun noticeShown() {
        update(_uiState.value.filter) { it.copy(notice = null) }
    }

    private fun update(filter: String?, transform: (ApplicationsListUiState.Ready) -> ApplicationsListUiState.Ready) {
        _uiState.update { state ->
            if (state is ApplicationsListUiState.Ready && state.filter == filter) transform(state) else state
        }
    }
}
