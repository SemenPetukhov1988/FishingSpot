package ru.semen.fishingspot.friends

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.semen.fishingspot.friends.data.Friend
import ru.semen.fishingspot.friends.data.User

class FriendsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FriendsRepository(application.applicationContext)

    private val _friends = MutableLiveData<List<Friend>>()
    val friends: LiveData<List<Friend>> = _friends

    private val _message = MutableLiveData<String>()
    val message: LiveData<String> = _message

    fun loadFriends() {
        viewModelScope.launch {
            val list = repository.getFriends()
            _friends.value = list
        }
    }

    fun sendFriendRequest(friendId: String, friendName: String) {
        viewModelScope.launch {
            val result = repository.sendFriendRequest(friendId, friendName)
            result.onSuccess { _message.value = "✅ Запрос в друзья отправлен!" }
            result.onFailure { error -> _message.value = "❌ Ошибка: ${error.message}" }
        }
    }

    suspend fun searchUsers(query: String): List<User> {
        return repository.searchUsers(query)
    }

    fun acceptFriendRequest(friendId: String, messageId: String) {
        viewModelScope.launch {
            val result = repository.acceptFriendRequest(friendId, messageId)
            result.onSuccess {
                _message.value = "✅ Теперь вы друзья!"
                loadFriends()
            }
            result.onFailure { error -> _message.value = "❌ Ошибка: ${error.message}" }
        }
    }

    fun removeFriend(friendId: String, friendName: String) {
        viewModelScope.launch {
            val result = repository.removeFriend(friendId)
            result.onSuccess {
                _message.value = "❌ $friendName удален из друзей"
                loadFriends()
            }
            result.onFailure { error -> _message.value = "❌ Ошибка удаления: ${error.message}" }
        }
    }

    suspend fun getFriendRequestStatus(targetUserId: String): FriendsRepository.FriendRequestStatus {
        return repository.getFriendRequestStatus(targetUserId)
    }

    suspend fun getFriendsOfUser(userId: String): List<Friend> {
        return repository.getFriendsOfUser(userId)
    }

    // ✅ SUSPEND-версии с ожиданием результата (для шторки друзей)
    suspend fun sendFriendRequestAndWait(friendId: String, friendName: String): Result<Boolean> {
        return repository.sendFriendRequest(friendId, friendName)
    }

    suspend fun acceptFriendRequestAndWait(friendId: String, messageId: String): Result<Boolean> {
        return repository.acceptFriendRequest(friendId, messageId)
    }

    suspend fun removeFriendAndWait(friendId: String): Result<Boolean> {
        return repository.removeFriend(friendId)
    }
}