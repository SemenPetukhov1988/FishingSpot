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
import ru.semen.fishingspot.messages.data.enums.ReplyType
import ru.semen.fishingspot.utils.UserSessionManager

sealed class MessagesUiState {
    object Loading : MessagesUiState()
    data class Success(
        val feedItems: List<FeedItem>,
        val isRefreshing: Boolean = false
    ) : MessagesUiState()
    data class Error(val message: String) : MessagesUiState()
}

enum class TabType { INCOMING, OUTGOING }

class MessagesViewModel(application: Application) : AndroidViewModel(application) {

    private val messagesRepository = MessagesRepository(application.applicationContext)
    private val friendsRepository = FriendsRepository(application.applicationContext)

    private val _uiState = MutableStateFlow<MessagesUiState>(MessagesUiState.Loading)
    val uiState: StateFlow<MessagesUiState> = _uiState.asStateFlow()

    private val _currentTab = MutableStateFlow(TabType.INCOMING)
    val currentTab: StateFlow<TabType> = _currentTab.asStateFlow()

    private val _hiddenIds = MutableStateFlow<Set<String>>(emptySet())

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var isLoading = false

    fun switchTab(tab: TabType) { _currentTab.value = tab }

    fun loadFeed() {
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
                _uiState.value = current.copy(isRefreshing = true)
            } else {
                _uiState.value = MessagesUiState.Loading
            }

            messagesRepository.getFeedItems(userId)
                .onSuccess { items ->
                    val serverIds = items.mapNotNull { getItemId(it) }.toSet()
                    _hiddenIds.value = _hiddenIds.value intersect serverIds
                    _uiState.value = MessagesUiState.Success(items, isRefreshing = false)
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

    // ✅ Каскадное удаление при свайпе
    fun hideItem(item: FeedItem) {
        val id = getItemId(item) ?: return
        _hiddenIds.value = _hiddenIds.value + id

        viewModelScope.launch {
            when (item) {
                is SimpleMessageItem -> {
                    messagesRepository.deleteMessage(item.message.id)
                        .onFailure {
                            _hiddenIds.value = _hiddenIds.value - id
                            _messages.emit("Не удалось удалить сообщение")
                        }
                }
                is AnchorNotificationItem -> {
                    messagesRepository.deleteMessage(item.message.id)
                        .onFailure {
                            _hiddenIds.value = _hiddenIds.value - id
                            _messages.emit("Не удалось удалить уведомление")
                        }
                }
                is AnchorReplyNotificationItem -> {
                    messagesRepository.deleteMessage(item.notification.id)
                        .onFailure {
                            _hiddenIds.value = _hiddenIds.value - id
                            _messages.emit("Не удалось удалить уведомление")
                        }
                }
                is AnchorGroupItem -> {
                    messagesRepository.deleteAnchor(item.anchor.id)
                        .onSuccess { _messages.emit("Якорь удалён 🗑️") }
                        .onFailure {
                            _hiddenIds.value = _hiddenIds.value - id
                            _messages.emit("Не удалось удалить якорь")
                        }
                }
                is GoingFishingAnchorItem -> {
                    messagesRepository.deleteAnchor(item.anchor.id)
                        .onSuccess { _messages.emit("Якорь удалён 🗑️") }
                        .onFailure {
                            _hiddenIds.value = _hiddenIds.value - id
                            _messages.emit("Не удалось удалить якорь")
                        }
                }
            }
        }
    }

    fun createAnchor(
        type: AnchorType,
        contentText: String,
        lat: Double,
        lon: Double,
        plannedDate: Long = 0L,
        receiverId: String = ""
    ) {
        viewModelScope.launch {
            val userId = UserSessionManager.getCurrentUserId(getApplication()) ?: return@launch
            val userName = getCurrentUserName()

            messagesRepository.createAnchor(
                userId, userName, type, contentText, lat, lon, plannedDate, receiverId
            )
                .onSuccess {
                    loadFeed()
                    _messages.emit("Якорь создан! 🎣")
                }
                .onFailure { error ->
                    _messages.emit("Ошибка создания якоря: ${error.message}")
                }
        }
    }

    fun sendWish(anchorId: String) {
        sendReply(anchorId, ReplyType.WISH, "Хорошей рыбалки! 🎣")
    }

    fun sendReply(anchorId: String, replyType: ReplyType, replyText: String, recSpotLat: Double = 0.0, recSpotLon: Double = 0.0) {
        viewModelScope.launch {
            val userId = UserSessionManager.getCurrentUserId(getApplication()) ?: return@launch
            val userName = getCurrentUserName()
            val userAvatar = getCurrentUserAvatar()

            messagesRepository.sendReply(userId, userName, userAvatar, anchorId, replyType, replyText, recSpotLat, recSpotLon)
                .onSuccess {
                    loadFeed()
                    _messages.emit("Ответ отправлен! 🎣")
                }
                .onFailure { error ->
                    _messages.emit("Ошибка отправки: ${error.message}")
                }
        }
    }

    fun acceptFriendRequest(senderId: String, messageId: String) {
        viewModelScope.launch {
            _hiddenIds.value = _hiddenIds.value + messageId
            friendsRepository.acceptFriendRequest(senderId, messageId)
                .onSuccess { loadFeed() }
                .onFailure {
                    _hiddenIds.value = _hiddenIds.value - messageId
                    _messages.emit("Ошибка принятия заявки: ${it.message}")
                }
        }
    }

    fun declineFriendRequest(messageId: String) {
        viewModelScope.launch {
            _hiddenIds.value = _hiddenIds.value + messageId
            messagesRepository.deleteMessage(messageId)
                .onFailure {
                    _hiddenIds.value = _hiddenIds.value - messageId
                    _messages.emit("Не удалось отклонить заявку")
                }
        }
    }

    fun refresh() { loadFeed() }

    private fun getItemId(item: FeedItem): String? = when (item) {
        is SimpleMessageItem -> item.message.id
        is AnchorGroupItem -> item.anchor.id
        is GoingFishingAnchorItem -> item.anchor.id
        is AnchorNotificationItem -> item.message.id
        is AnchorReplyNotificationItem -> item.notification.id
    }

    private fun isOutgoingItem(item: FeedItem): Boolean =
        item is AnchorGroupItem || item is GoingFishingAnchorItem

    private fun isIncomingItem(item: FeedItem): Boolean = !isOutgoingItem(item)

    private fun getCurrentUserName(): String = UserSessionManager.getCurrentNickname(getApplication()) ?: "Рыбак"
    private fun getCurrentUserAvatar(): String = ""
}