package com.techwin.statushd.feature.preview

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MessageSourceFilter {
    ALL,
    WHATSAPP,
    WHATSAPP_BUSINESS
}

class PrivateMessageViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val collectionRepo = PrivateInboxCollectionRepository.getInstance(application)

    private val _isAccessGranted = MutableStateFlow(false)
    val isAccessGranted: StateFlow<Boolean> = _isAccessGranted.asStateFlow()

    val isUserCollectionEnabled: StateFlow<Boolean> = collectionRepo.isCollectionEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = false
    )

    val collectionState: StateFlow<PrivateInboxCollectionState> = combine(
        _isAccessGranted,
        isUserCollectionEnabled
    ) { granted, userEnabled ->
        PrivateInboxCollectionPolicy.calculateState(granted, userEnabled)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = PrivateInboxCollectionState.DISABLED
    )

    private val _sourceFilter = MutableStateFlow(MessageSourceFilter.ALL)
    val sourceFilter: StateFlow<MessageSourceFilter> = _sourceFilter.asStateFlow()

    private val _timeFilter = MutableStateFlow(PrivateInboxTimeFilter.ALL_AVAILABLE)
    val timeFilter: StateFlow<PrivateInboxTimeFilter> = _timeFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(PrivateInboxSort.NEWEST_FIRST)
    val sortOrder: StateFlow<PrivateInboxSort> = _sortOrder.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedConversationId = MutableStateFlow<String?>(null)
    val selectedConversationId: StateFlow<String?> = _selectedConversationId.asStateFlow()

    private val _isPrivacySettingsExpanded = MutableStateFlow(false)
    val isPrivacySettingsExpanded: StateFlow<Boolean> = _isPrivacySettingsExpanded.asStateFlow()

    val rawMessages: StateFlow<List<PrivateMessagePreview>> = PrivateMessagePreviewStore.messages

    val inboxConversations: StateFlow<List<PrivateInboxConversation>> = combine(
        rawMessages,
        _timeFilter,
        _sourceFilter,
        _searchQuery,
        _sortOrder
    ) { msgs, time, source, query, sort ->
        PrivateInboxPolicy.processInbox(
            rawMessages = msgs,
            timeFilter = time,
            sourceFilter = source,
            searchQuery = query,
            sortOrder = sort
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val selectedConversation: StateFlow<PrivateInboxConversation?> = combine(
        rawMessages,
        _selectedConversationId
    ) { msgs, convId ->
        if (convId == null) null
        else {
            val conversations = PrivateInboxPolicy.groupIntoConversations(msgs)
            conversations.find { it.id == convId }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = null
    )

    fun checkAccessState(context: Context) {
        val granted = PrivateMessageAccessPolicy.isNotificationAccessGranted(context)
        _isAccessGranted.value = granted
        if (!granted) {
            PrivateMessagePreviewStore.onPermissionRevoked()
            _selectedConversationId.value = null
        }
    }

    fun setCollectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            collectionRepo.setCollectionEnabled(enabled)
            if (!enabled) {
                PrivateMessagePreviewStore.clearPreviews()
                _selectedConversationId.value = null
            }
        }
    }

    fun setSourceFilter(filter: MessageSourceFilter) {
        _sourceFilter.value = filter
    }

    fun setTimeFilter(filter: PrivateInboxTimeFilter) {
        _timeFilter.value = filter
    }

    fun setSortOrder(sort: PrivateInboxSort) {
        _sortOrder.value = sort
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectConversation(conversationId: String?) {
        _selectedConversationId.value = conversationId
    }

    fun setPrivacySettingsExpanded(expanded: Boolean) {
        _isPrivacySettingsExpanded.value = expanded
    }

    fun resetFilters() {
        _sourceFilter.value = MessageSourceFilter.ALL
        _timeFilter.value = PrivateInboxTimeFilter.ALL_AVAILABLE
        _searchQuery.value = ""
        _sortOrder.value = PrivateInboxSort.NEWEST_FIRST
    }

    fun clearPreviews() {
        PrivateMessagePreviewStore.clearPreviews()
        _selectedConversationId.value = null
    }
}
