package ru.semen.fishingspot.friends

import android.content.Context
import android.util.Log
import io.appwrite.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.friends.data.Friend
import ru.semen.fishingspot.friends.data.User
import ru.semen.fishingspot.profile_avatar.repository.ProfileRepository
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager

class FriendsRepository(private val context: Context) {

    private val DB_ID = "6ad5021a0029a2c88786"
    private val USERS_COL_ID = "6ad5022b003770d2864c"
    private val MESSAGES_COL_ID = "6b0c502f0032b82ce158"

    private val currentUserId: String?
        get() = UserSessionManager.getCurrentUserId(context)

    sealed class FriendRequestStatus {
        object None : FriendRequestStatus()
        object Friend : FriendRequestStatus()
        data class Incoming(val messageId: String) : FriendRequestStatus()
        data class Outgoing(val messageId: String) : FriendRequestStatus()
    }

    suspend fun getFriends(): List<Friend> = withContext(Dispatchers.IO) {
        val userId = currentUserId ?: return@withContext emptyList()
        getFriendsInternal(userId)
    }

    // ✅ НОВЫЙ МЕТОД: друзья конкретного пользователя (для чужого профиля)
    suspend fun getFriendsOfUser(userId: String): List<Friend> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext emptyList()
        getFriendsInternal(userId)
    }

    private suspend fun getFriendsInternal(userId: String): List<Friend> {
        return try {
            val doc = AppwriteManager.databases.getDocument(
                databaseId = DB_ID,
                collectionId = USERS_COL_ID,
                documentId = userId
            )

            val friendIds = (doc.data["friends"] as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList()

            if (friendIds.isEmpty()) return emptyList()

            Log.d("FRIENDS_REPO", "📥 Запрашиваем профили для ${friendIds.size} друзей (userId=$userId)...")

            var friendsMap = mapOf<String, User>()
            ProfileRepository.getUsersByIds(friendIds).onSuccess { users ->
                ProfileCache.putAll(users.associate { it.id to it.avatarUrl })
                friendsMap = users.associateBy { it.id }
                Log.d("FRIENDS_REPO", "✅ Кэш профилей друзей обновлен")
            }

            val friendsList = mutableListOf<Friend>()
            for (id in friendIds) {
                val user = friendsMap[id]
                if (user != null) {
                    friendsList.add(
                        Friend(
                            id = user.id,
                            name = user.name,
                            status = "В друзьях",
                            avatarUrl = user.avatarUrl
                        )
                    )
                } else {
                    Log.w("FRIENDS_REPO", "Пользователь $id не найден в батч-ответе")
                }
            }
            friendsList
        } catch (e: Exception) {
            Log.e("FRIENDS_REPO", "Ошибка загрузки списка друзей ($userId)", e)
            emptyList()
        }
    }

    suspend fun searchUsers(query: String): List<User> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()

        val myId = currentUserId ?: return@withContext emptyList()

        try {
            val myDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, myId)
            val myFriends = (myDoc.data["friends"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()

            val result = AppwriteManager.databases.listDocuments(
                databaseId = DB_ID,
                collectionId = USERS_COL_ID,
                queries = listOf(Query.limit(100))
            )

            val queryLower = query.lowercase()
            result.documents.mapNotNull { doc ->
                if (doc.id == myId) return@mapNotNull null

                val nickname = doc.data["nickname"] as? String ?: return@mapNotNull null
                val isDeleted = doc.data["isProfileDeleted"] as? Boolean ?: false

                if (!isDeleted && nickname.lowercase().contains(queryLower)) {
                    User(
                        id = doc.id,
                        name = nickname,
                        avatarUrl = doc.data["avatarUrl"] as? String,
                        isAlreadyFriend = myFriends.contains(doc.id)
                    )
                } else null
            }
        } catch (e: Exception) {
            Log.e("SEARCH_DEBUG", "❌ Ошибка поиска", e)
            emptyList()
        }
    }

    suspend fun sendFriendRequest(friendId: String, friendName: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            val myId = currentUserId ?: return@withContext Result.failure(Exception("Не авторизован"))
            val myName = UserSessionManager.getCurrentNickname(context) ?: "Рыбак"
            val myAvatarUrl = ProfileCache.getAvatar(myId)

            try {
                val myDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, myId)
                val myFriends = (myDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()

                if (myFriends.contains(friendId)) {
                    return@withContext Result.failure(Exception("Вы уже друзья!"))
                }

                val messageData = mapOf(
                    "senderId" to myId,
                    "senderName" to myName,
                    "senderAvatarUrl" to myAvatarUrl,
                    "recipientId" to friendId,
                    "type" to "NEW_FRIEND",
                    "anchorId" to "",
                    "isRead" to false,
                    "createdAt" to System.currentTimeMillis()
                )

                Log.d("FRIENDS_REPO", "📤 Отправка заявки в друзья: $messageData")

                AppwriteManager.databases.createDocument(
                    databaseId = DB_ID,
                    collectionId = MESSAGES_COL_ID,
                    documentId = io.appwrite.ID.unique(),
                    data = messageData
                )

                Log.d("FRIENDS_REPO", "✅ Заявка отправлена $friendName (id=$friendId)")
                Result.success(true)
            } catch (e: Exception) {
                Log.e("FRIENDS_REPO", "❌ Ошибка отправки заявки: ${e.message}", e)
                Result.failure(e)
            }
        }

    suspend fun acceptFriendRequest(friendId: String, messageId: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            val myId = currentUserId ?: return@withContext Result.failure(Exception("Не авторизован"))
            val myName = UserSessionManager.getCurrentNickname(context) ?: "Рыбак"
            val myAvatarUrl = ProfileCache.getAvatar(myId)

            try {
                val myDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, myId)
                val friendDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, friendId)

                val myFriends = (myDoc.data["friends"] as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
                val friendFriends = (friendDoc.data["friends"] as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()

                if (!myFriends.contains(friendId)) myFriends.add(friendId)
                if (!friendFriends.contains(myId)) friendFriends.add(myId)

                AppwriteManager.databases.updateDocument(DB_ID, USERS_COL_ID, myId, mapOf("friends" to myFriends))
                AppwriteManager.databases.updateDocument(DB_ID, USERS_COL_ID, friendId, mapOf("friends" to friendFriends))

                val notificationData = mapOf(
                    "senderId" to myId,
                    "senderName" to myName,
                    "senderAvatarUrl" to myAvatarUrl,
                    "recipientId" to friendId,
                    "type" to "FRIEND_ACCEPTED",
                    "anchorId" to "",
                    "isRead" to false,
                    "createdAt" to System.currentTimeMillis()
                )

                Log.d("FRIENDS_REPO", "📤 Уведомление о принятии: $notificationData")

                AppwriteManager.databases.createDocument(
                    databaseId = DB_ID,
                    collectionId = MESSAGES_COL_ID,
                    documentId = io.appwrite.ID.unique(),
                    data = notificationData
                )

                AppwriteManager.databases.deleteDocument(DB_ID, MESSAGES_COL_ID, messageId)

                Log.d("FRIENDS_REPO", "✅ Дружба принята, заявка удалена")
                Result.success(true)
            } catch (e: Exception) {
                Log.e("FRIENDS_REPO", "❌ Ошибка принятия заявки: ${e.message}", e)
                Result.failure(e)
            }
        }

    suspend fun removeFriend(friendId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val myId = currentUserId ?: return@withContext Result.failure(Exception("Не авторизован"))

        try {
            val myDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, myId)
            val friendDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, friendId)

            val myFriends = (myDoc.data["friends"] as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val friendFriends = (friendDoc.data["friends"] as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()

            myFriends.remove(friendId)
            friendFriends.remove(myId)

            AppwriteManager.databases.updateDocument(DB_ID, USERS_COL_ID, myId, mapOf("friends" to myFriends))
            AppwriteManager.databases.updateDocument(DB_ID, USERS_COL_ID, friendId, mapOf("friends" to friendFriends))

            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getFriendRequestStatus(targetUserId: String): FriendRequestStatus = withContext(Dispatchers.IO) {
        val myId = currentUserId ?: return@withContext FriendRequestStatus.None
        try {
            val myDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, myId)
            val myFriends = (myDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            if (myFriends.contains(targetUserId)) return@withContext FriendRequestStatus.Friend

            val incoming = AppwriteManager.databases.listDocuments(
                DB_ID, MESSAGES_COL_ID,
                listOf(
                    Query.equal("recipientId", myId),
                    Query.equal("senderId", targetUserId),
                    Query.equal("type", "NEW_FRIEND"),
                    Query.limit(1)
                )
            )
            if (incoming.documents.isNotEmpty()) {
                return@withContext FriendRequestStatus.Incoming(incoming.documents.first().id)
            }

            val outgoing = AppwriteManager.databases.listDocuments(
                DB_ID, MESSAGES_COL_ID,
                listOf(
                    Query.equal("recipientId", targetUserId),
                    Query.equal("senderId", myId),
                    Query.equal("type", "NEW_FRIEND"),
                    Query.limit(1)
                )
            )
            if (outgoing.documents.isNotEmpty()) {
                return@withContext FriendRequestStatus.Outgoing(outgoing.documents.first().id)
            }

            FriendRequestStatus.None
        } catch (e: Exception) {
            Log.e("FRIENDS_REPO", "❌ Ошибка получения статуса заявки: ${e.message}", e)
            FriendRequestStatus.None
        }
    }
}