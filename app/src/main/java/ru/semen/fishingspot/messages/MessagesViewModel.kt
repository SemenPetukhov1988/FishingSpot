package ru.semen.fishingspot.messages

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ru.semen.fishingspot.feature_messages.repository.MessagesRepository
import ru.semen.fishingspot.friends.FriendsRepository
import ru.semen.fishingspot.messages.data.*
import ru.semen.fishingspot.messages.data.enums.AnchorType
import ru.semen.fishingspot.messages.data.enums.MessageTypeV2
import ru.semen.fishingspot.messages.data.enums.ReplyType
import ru.semen.fishingspot.offline.util.DraftSpotStorage
import ru.semen.fishingspot.utils.UserSessionManager

sealed class MessagesUiState {
    object Loading : MessagesUiState()
    data class Success(
        val feedItems: List<FeedItem>,
        val isRefreshing: Boolean = false,
        // ✅ version — чтобы stateIn эмитил при каждом loadFeed, даже если данные равны
        val version: Long = 0L
    ) : MessagesUiState()
    data class Error(val message: String) : MessagesUiState()
}

enum class TabType { INCOMING, OUTGOING }

class MessagesViewModel(application: Application) : AndroidViewModel(application) {

    private val messagesRepository = MessagesRepository(application.applicationContext)
    private val friendsRepository = FriendsRepository(application.applicationContext)

    private val communityLimit = CommunityLimitStorage(application.applicationContext)

    private val _uiState = MutableStateFlow<MessagesUiState>(MessagesUiState.Loading)
    val uiState: StateFlow<MessagesUiState> = _uiState.asStateFlow()

    private val _currentTab = MutableStateFlow(TabType.INCOMING)
    val currentTab: StateFlow<TabType> = _currentTab.asStateFlow()

    private val _hiddenIds = MutableStateFlow<Set<String>>(emptySet())

    private val _unreadIncomingCount = MutableStateFlow(0)
    val unreadIncomingCount: StateFlow<Int> = _unreadIncomingCount.asStateFlow()

    private val _unreadOutgoingCount = MutableStateFlow(0)
    val unreadOutgoingCount: StateFlow<Int> = _unreadOutgoingCount.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var isLoading = false

    fun switchTab(tab: TabType) { _currentTab.value = tab }

    fun canSendCommunity(type: AnchorType): Boolean = communityLimit.canSend(type.value)

    fun loadFeed(silent: Boolean = false) {
        if (isLoading) return
        viewModelScope.launch {
            val userId = UserSessionManager.getCurrentUserId(getApplication())
            if (userId.isNullOrEmpty()) {
                _uiState.value = MessagesUiState.Error("Пользователь не авторизован")
                return@launch
            }

            isLoading = true
            val current = _uiState.value
            if (current is MessagesUiState.Success) {
                if (!silent) _uiState.value = current.copy(isRefreshing = true)
            } else {
                _uiState.value = MessagesUiState.Loading
            }

            messagesRepository.getFeedItems(userId)
                .onSuccess { items ->
                    val serverIds = items.mapNotNull { getItemId(it) }.toSet()
                    _hiddenIds.value = _hiddenIds.value intersect serverIds
                    // ✅ version = System.currentTimeMillis() → эмиссия гарантирована
                    _uiState.value = MessagesUiState.Success(
                        feedItems = items,
                        isRefreshing = false,
                        version = System.currentTimeMillis()
                    )
                    recalcUnreadCounts()
                }
                .onFailure { error ->
                    if (current is MessagesUiState.Success) {
                        _uiState.value = current.copy(isRefreshing = false)
                        _messages.emit("Ошибка обновления: ${error.message}")
                    } else {
                        _uiState.value = MessagesUiState.Error(error.message ?: "Ошибка загрузки")
                    }
                }
            isLoading = false
        }
    }

    fun markMessageAsRead(messageId: String) {
        val current = _uiState.value
        if (current is MessagesUiState.Success) {
            val updatedItems = current.feedItems.map { item ->
                when (item) {
                    is SimpleMessageItem -> if (item.message.id == messageId) item.copy(message = item.message.copy(isRead = true)) else item
                    is AnchorNotificationItem -> if (item.message.id == messageId) item.copy(message = item.message.copy(isRead = true)) else item
                    is AnchorReplyNotificationItem -> if (item.notification.id == messageId) item.copy(notification = item.notification.copy(isRead = true)) else item
                    else -> item
                }
            }
            _uiState.value = current.copy(feedItems = updatedItems)
            recalcUnreadCounts()
        }

        viewModelScope.launch {
            messagesRepository.markAsRead(messageId)
        }
    }

    fun markDraftAsRead(draftId: String) {
        val current = _uiState.value
        if (current is MessagesUiState.Success) {
            val updatedItems = current.feedItems.map { item ->
                if (item is SimpleMessageItem &&
                    item.message.type == MessageTypeV2.DRAFT_SPOT &&
                    item.message.id == draftId
                ) {
                    item.copy(message = item.message.copy(isRead = true))
                } else item
            }
            _uiState.value = current.copy(feedItems = updatedItems)
            recalcUnreadCounts()
        }

        DraftSpotStorage.markAsRead(getApplication(), draftId)
    }

    fun markAnchorRepliesAsRead(anchorId: String) {
        val current = _uiState.value
        if (current is MessagesUiState.Success) {
            val updatedItems = current.feedItems.map { item ->
                when (item) {
                    is AnchorGroupItem -> if (item.anchor.id == anchorId) item.copy(replies = item.replies.map { it.copy(isRead = true) }) else item
                    is GoingFishingAnchorItem -> if (item.anchor.id == anchorId) item.copy(replies = item.replies.map { it.copy(isRead = true) }) else item
                    is JointTripAnchorItem -> if (item.anchor.id == anchorId) item.copy(replies = item.replies.map { it.copy(isRead = true) }) else item
                    is AnchorNotificationItem -> if (item.anchor.id == anchorId) item.copy(replies = item.replies.map { it.copy(isRead = true) }) else item
                    else -> item
                }
            }
            _uiState.value = current.copy(feedItems = updatedItems)
            recalcUnreadCounts()
        }

        viewModelScope.launch {
            messagesRepository.markRepliesAsRead(anchorId)
        }
    }

    private fun updateUnreadCounts(items: List<FeedItem>) {
        val currentUserId = UserSessionManager.getCurrentUserId(getApplication()).orEmpty()

        _unreadIncomingCount.value = items.count { item ->
            when (item) {
                is SimpleMessageItem -> !item.message.isRead
                is AnchorNotificationItem -> !item.message.isRead ||
                        item.replies.any { !it.isRead && it.senderId != currentUserId }
                is AnchorReplyNotificationItem -> !item.notification.isRead
                else -> false
            }
        }

        _unreadOutgoingCount.value = items.count { item ->
            when (item) {
                is AnchorGroupItem -> item.replies.any { !it.isRead && it.senderId != currentUserId }
                is GoingFishingAnchorItem -> item.replies.any { !it.isRead && it.senderId != currentUserId }
                is JointTripAnchorItem -> item.replies.any { !it.isRead && it.senderId != currentUserId }
                else -> false
            }
        }
    }

    private fun recalcUnreadCounts() {
        val current = _uiState.value
        if (current is MessagesUiState.Success) {
            val visible = current.feedItems.filter { getItemId(it) !in _hiddenIds.value }
            updateUnreadCounts(visible)
        }
    }

    fun getFilteredFeed(): Flow<List<FeedItem>> = combine(_uiState, _currentTab, _hiddenIds) { state, tab, hidden ->
        when (state) {
            is MessagesUiState.Success -> {
                val visible = state.feedItems.filter { getItemId(it) !in hidden }
                when (tab) {
                    TabType.INCOMING -> visible.filter { isIncomingItem(it) }
                    TabType.OUTGOING -> visible.filter { isOutgoingItem(it) }
                }
            }
            else -> emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun hideItem(item: FeedItem) {
        val id = getItemId(item) ?: return
        _hiddenIds.value = _hiddenIds.value + id
        recalcUnreadCounts()

        viewModelScope.launch {
            when (item) {
                is SimpleMessageItem -> messagesRepository.deleteMessage(item.message.id)
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
                is AnchorNotificationItem -> messagesRepository.deleteMessage(item.message.id)
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
                is AnchorReplyNotificationItem -> messagesRepository.deleteMessage(item.notification.id)
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
                is AnchorGroupItem -> messagesRepository.deleteAnchor(item.anchor.id)
                    .onSuccess { _messages.emit("Якорь удалён 🗑️") }
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
                is GoingFishingAnchorItem -> messagesRepository.deleteAnchor(item.anchor.id)
                    .onSuccess { _messages.emit("Якорь удалён 🗑️") }
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
                is JointTripAnchorItem -> messagesRepository.deleteAnchor(item.anchor.id)
                    .onSuccess { _messages.emit("Якорь удалён 🗑️") }
                    .onFailure {
                        _hiddenIds.value = _hiddenIds.value - id
                        recalcUnreadCounts()
                        _messages.emit("Не удалось удалить")
                    }
            }
        }
    }

    fun createAnchor(type: AnchorType, contentText: String, lat: Double, lon: Double, plannedDate: Long = 0L, receiverId: String = "", jointRole: String = "", contact: String = "") {
        viewModelScope.launch {
            val userId = UserSessionManager.getCurrentUserId(getApplication()) ?: return@launch
            val userName = getCurrentUserName()
            messagesRepository.createAnchor(userId, userName, type, contentText, lat, lon, plannedDate, receiverId, jointRole, contact)
                .onSuccess {
                    if (receiverId == "community") {
                        communityLimit.increment(type.value)
                    }
                    loadFeed(silent = true)
                    _messages.emit("Якорь создан! 🎣")
                }
                .onFailure { error ->
                    _uiState.value = MessagesUiState.Error(error.message ?: "Ошибка создания")
                }
        }
    }

    fun sendWish(anchorId: String, anchorOwnerId: String) {
        sendReply(anchorId, anchorOwnerId, ReplyType.WISH, "Хорошей рыбалки! 🎣")
    }

    fun sendReply(
        anchorId: String,
        anchorOwnerId: String,
        replyType: ReplyType,
        replyText: String,
        recSpotLat: Double = 0.0,
        recSpotLon: Double = 0.0,
        contact: String = "",
        parentReplyId: String = ""
    ) {
        viewModelScope.launch {
            val userId = UserSessionManager.getCurrentUserId(getApplication()) ?: return@launch
            val userName = getCurrentUserName()
            val userAvatar = getCurrentUserAvatar()
            messagesRepository.sendReply(
                userId,
                userName,
                userAvatar,
                anchorId,
                anchorOwnerId,
                replyType,
                replyText,
                recSpotLat,
                recSpotLon,
                contact,
                parentReplyId
            )
                .onSuccess {
                    loadFeed(silent = true)
                    _messages.emit("Ответ отправлен! 🎣")
                }
                .onFailure { error ->
                    if (error.message == MessagesRepository.ERROR_ALREADY_REPLIED) {
                        _messages.emit("Вы уже ответили на это приглашение")
                    } else {
                        _messages.emit("Ошибка отправки: ${error.message}")
                    }
                }
        }
    }

    fun acceptFriendRequest(senderId: String, messageId: String) {
        viewModelScope.launch {
            _hiddenIds.value = _hiddenIds.value + messageId
            recalcUnreadCounts()
            friendsRepository.acceptFriendRequest(senderId, messageId)
                .onSuccess { loadFeed(silent = true) }
                .onFailure {
                    _hiddenIds.value = _hiddenIds.value - messageId
                    recalcUnreadCounts()
                    _messages.emit("Ошибка: ${it.message}")
                }
        }
    }

    fun declineFriendRequest(messageId: String) {
        viewModelScope.launch {
            _hiddenIds.value = _hiddenIds.value + messageId
            recalcUnreadCounts()
            messagesRepository.deleteMessage(messageId)
                .onFailure {
                    _hiddenIds.value = _hiddenIds.value - messageId
                    recalcUnreadCounts()
                    _messages.emit("Не удалось отклонить")
                }
        }
    }

    fun refresh() { loadFeed(silent = false) }

    private fun getItemId(item: FeedItem): String? = when (item) {
        is SimpleMessageItem -> item.message.id
        is AnchorGroupItem -> item.anchor.id
        is GoingFishingAnchorItem -> item.anchor.id
        is JointTripAnchorItem -> item.anchor.id
        is AnchorNotificationItem -> item.message.id
        is AnchorReplyNotificationItem -> item.notification.id
    }

    private fun isOutgoingItem(item: FeedItem): Boolean =
        item is AnchorGroupItem || item is GoingFishingAnchorItem || item is JointTripAnchorItem

    private fun isIncomingItem(item: FeedItem): Boolean = !isOutgoingItem(item)
    private fun getCurrentUserName(): String = UserSessionManager.getCurrentNickname(getApplication()) ?: "Рыбак"
    private fun getCurrentUserAvatar(): String = ""
}