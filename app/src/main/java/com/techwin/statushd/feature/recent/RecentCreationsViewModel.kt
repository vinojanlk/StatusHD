package com.techwin.statushd.feature.recent

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RecentCreationsViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: RecentCreationsRepository = RecentCreationsRepository.getInstance(application)
) : AndroidViewModel(application) {

    val creations: StateFlow<List<RecentCreation>> = repository.creations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _selectedFilter = MutableStateFlow(RecentCreationsPolicy.Filter.ALL)
    val selectedFilter: StateFlow<RecentCreationsPolicy.Filter> = _selectedFilter.asStateFlow()

    val filteredCreations: StateFlow<List<RecentCreation>> = combine(creations, _selectedFilter) { list, filter ->
        RecentCreationsPolicy.filterEntries(list, filter)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun setFilter(filter: RecentCreationsPolicy.Filter) {
        _selectedFilter.value = filter
    }

    fun reconcileAvailability() {
        viewModelScope.launch {
            repository.reconcileAvailability()
        }
    }

    fun removeFromHistory(id: String) {
        viewModelScope.launch {
            repository.removeFromHistory(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }
}
