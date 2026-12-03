package ru.semen.fishingspot.feature_messages.repository

import android.content.Context
import android.util.Log
import io.appwrite.Query
import io.appwrite.exceptions.AppwriteException
import io.appwrite.models.Document
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.messages.data.*
import ru.semen.fishingspot.messages.data.enums.*
import ru.semen.fishingspot.messages.data.models.Anchor
import ru.semen.fishingspot.messages.data.models.AnchorReply
import ru.semen.fishingspot.messages.data.models.UserMessage
import ru.semen.fishingspot.profile_avatar.repository.ProfileRepository
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.ProfileCache

class MessagesRepository(private val context: Context) {

    private val TAG = "APPWRITE_DIAG"

    private val DB_ID = "6ad5021a0029a2c88786"
    private val ANCHORS_COL_ID = "6b0c4d41002976ffb66e"
    private val REPLIES_COL_ID = "6b0c4f08003411920d3b"
    private val MESSAGES_COL_ID = "6b0c502f0032b82ce158"
    private val USERS_COL_ID = "6ad5022b003770d2864c"

    private fun Anchor.from(doc: Document<Map<String, Any>>): Anchor {
        val d = doc.data
        return Anchor(
            id = doc.id,
            userId = d["userId"] as? String ?: "",
            userName = d["userName"] as? String ?: "",
            type = AnchorType.fromString(d["type"] as? String ?: ""),
            contentText = d["contentText"] as? String ?: "",
            lat = (d["lat"] as? Number)?.toDouble() ?: 0.0,
            lon = (d["lon"] as? Number)?.toDouble() ?: 0.0,
            zoom = (d["zoom"] as? Number)?.toDouble() ?: 15.0,
            plannedDate = (d["plannedDate"] as? Number)?.toLong() ?: 0L,
            createdAt = (d["createdAt"] as? Number)?.toLong() ?: 0L,
            isActive = d["isActive"] as? Boolean ?: true
        )
    }

    suspend fun getFeedItems(userId: String): Result<List<FeedItem>> = withContext(Dispatchers.IO) {
        Log.d(TAG, "▶️ [getFeedItems] START. userId='$userId'")
        try {
            val anchorsResp = AppwriteManager.databases.listDocuments(
                DB_ID, ANCHORS_COL_ID,
                listOf(Query.equal("userId", userId), Query.orderDesc("createdAt"), Query.limit(100))
            )
            val myAnchors = anchorsResp.documents.map { Anchor().from(it) }
            val myAnchorIds = myAnchors.map { it.id }
            Log.d(TAG, "📥 Моих якорей: ${myAnchors.size}")

            val messagesResp = AppwriteManager.databases.listDocuments(
                DB_ID, MESSAGES_COL_ID,
                listOf(Query.equal("recipientId", userId), Query.orderDesc("createdAt"), Query.limit(100))
            )
            val userMessages = messagesResp.documents.map { doc ->
                val d = doc.data
                UserMessage(
                    id = doc.id,
                    senderId = d["senderId"] as? String ?: "",
                    senderName = d["senderName"] as? String ?: "",
                    // ✅ ЧИТАЕМ АВАТАРКУ ИЗ УВЕДОМЛЕНИЯ
                    senderAvatarUrl = d["senderAvatarUrl"] as? String ?: "",
                    recipientId = d["recipientId"] as? String ?: "",
                    type = MessageTypeV2.fromString(d["type"] as? String ?: ""),
                    anchorId = d["anchorId"] as? String ?: "",
                    isRead = d["isRead"] as? Boolean ?: false,
                    createdAt = (d["createdAt"] as? Number)?.toLong() ?: 0L
                )
            }
            Log.d(TAG, "📥 Входящих уведомлений: ${userMessages.size}")

            val repliesByAnchor = mutableMapOf<String, List<AnchorReply>>()
            if (myAnchorIds.isNotEmpty()) {
                val repliesResp = AppwriteManager.databases.listDocuments(
                    DB_ID, REPLIES_COL_ID,
                    listOf(
                        Query.equal("anchorId", myAnchorIds),
                        Query.orderAsc("createdAt"),
                        Query.limit(200)
                    )
                )
                Log.d(TAG, "📥 Ответов на мои якоря: ${repliesResp.documents.size}")
                repliesResp.documents.groupBy { it.data["anchorId"] as? String ?: "" }.forEach { (aid, docs) ->
                    repliesByAnchor[aid] = docs.map { rDoc ->
                        val rd = rDoc.data
                        AnchorReply(
                            id = rDoc.id, anchorId = rd["anchorId"] as? String ?: "",
                            senderId = rd["senderId"] as? String ?: "",
                            senderName = rd["senderName"] as? String ?: "",
                            senderAvatarUrl = rd["senderAvatarUrl"] as? String ?: "",
                            type = ReplyType.fromString(rd["type"] as? String ?: ""),
                            replyText = rd["replyText"] as? String ?: "",
                            recSpotLat = (rd["recSpotLat"] as? Number)?.toDouble() ?: 0.0,
                            recSpotLon = (rd["recSpotLon"] as? Number)?.toDouble() ?: 0.0,
                            createdAt = (rd["createdAt"] as? Number)?.toLong() ?: 0L
                        )
                    }
                }
            }

            val friendAnchorIds = userMessages
                .filter { it.anchorId.isNotEmpty() && it.anchorId !in myAnchorIds }
                .filter { it.type in setOf(MessageTypeV2.ANCHOR_ON_FISHING, MessageTypeV2.ANCHOR_GOING_FISHING, MessageTypeV2.SPOT_REQUEST) }
                .map { it.anchorId }.distinct()

            val friendAnchorsMap = mutableMapOf<String, Anchor>()
            if (friendAnchorIds.isNotEmpty()) {
                val friendAnchorsResp = AppwriteManager.databases.listDocuments(
                    DB_ID, ANCHORS_COL_ID,
                    listOf(
                        Query.equal("\$id", friendAnchorIds),
                        Query.limit(200)
                    )
                )
                for (doc in friendAnchorsResp.documents) {
                    friendAnchorsMap[doc.id] = Anchor().from(doc)
                }
            }

            val feedItems = mutableListOf<FeedItem>()
            for (anchor in myAnchors) {
                val replies = repliesByAnchor[anchor.id] ?: emptyList()
                if (anchor.type == AnchorType.GOING_FISHING) {
                    feedItems.add(GoingFishingAnchorItem(anchor, replies))
                } else {
                    feedItems.add(AnchorGroupItem(anchor, replies))
                }
            }
            for (msg in userMessages) {
                when (msg.type) {
                    MessageTypeV2.ANCHOR_ON_FISHING,
                    MessageTypeV2.ANCHOR_GOING_FISHING,
                    MessageTypeV2.SPOT_REQUEST -> {
                        val friendAnchor = friendAnchorsMap[msg.anchorId]
                        if (friendAnchor != null) {
                            feedItems.add(AnchorNotificationItem(message = msg, anchor = friendAnchor))
                        } else {
                            feedItems.add(SimpleMessageItem(message = msg))
                        }
                    }
                    MessageTypeV2.ANCHOR_REPLY -> feedItems.add(AnchorReplyNotificationItem(notification = msg))
                    else -> feedItems.add(SimpleMessageItem(message = msg))
                }
            }

            // ✅ ПРЕДЗАГРУЗКА АВАТАРОК ДЛЯ КЭША (страховка для старых уведомлений)
            try {
                val senderIds = feedItems.mapNotNull {
                    when (it) {
                        is AnchorNotificationItem -> it.message.senderId
                        is SimpleMessageItem -> it.message.senderId
                        is AnchorReplyNotificationItem -> it.notification.senderId
                        else -> null
                    }
                }.distinct()
                if (senderIds.isNotEmpty()) {
                    ProfileRepository.getUsersByIds(senderIds).onSuccess { users ->
                        ProfileCache.putAll(users.associate { it.id to it.avatarUrl })
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Не удалось предзагрузить аватарки: ${e.message}")
            }

            Result.success(feedItems.sortedByDescending { it.timestamp })

        } catch (e: Exception) {
            logError("getFeedItems", e)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AppwriteManager.databases.deleteDocument(DB_ID, MESSAGES_COL_ID, messageId)
            Log.d(TAG, "🗑️ Сообщение удалено: $messageId")
            Result.success(Unit)
        } catch (e: Exception) {
            logError("deleteMessage", e)
            Result.failure(e)
        }
    }

    suspend fun deleteAnchor(anchorId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "🗑️ [deleteAnchor] Начинаем каскадное удаление якоря: $anchorId")

            try {
                val replies = AppwriteManager.databases.listDocuments(
                    DB_ID, REPLIES_COL_ID,
                    listOf(Query.equal("anchorId", anchorId), Query.limit(500))
                )
                Log.d(TAG, "🗑️ [deleteAnchor] Найдено ответов: ${replies.documents.size}")
                for (reply in replies.documents) {
                    AppwriteManager.databases.deleteDocument(DB_ID, REPLIES_COL_ID, reply.id)
                }
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ [deleteAnchor] Ошибка удаления ответов: ${e.message}")
            }

            try {
                val messages = AppwriteManager.databases.listDocuments(
                    DB_ID, MESSAGES_COL_ID,
                    listOf(Query.equal("anchorId", anchorId), Query.limit(500))
                )
                Log.d(TAG, "🗑️ [deleteAnchor] Найдено уведомлений: ${messages.documents.size}")
                for (msg in messages.documents) {
                    AppwriteManager.databases.deleteDocument(DB_ID, MESSAGES_COL_ID, msg.id)
                }
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ [deleteAnchor] Ошибка удаления уведомлений: ${e.message}")
            }

            AppwriteManager.databases.deleteDocument(DB_ID, ANCHORS_COL_ID, anchorId)
            Log.d(TAG, "✅ [deleteAnchor] Якорь удалён: $anchorId")

            Result.success(Unit)
        } catch (e: Exception) {
            logError("deleteAnchor", e)
            Result.failure(e)
        }
    }

    /**
     * Создание якоря + отправка уведомлений друзьям
     * ✅ ТЕПЕРЬ СОХРАНЯЕТ SENDERAVATARURL В УВЕДОМЛЕНИЯХ
     */
    suspend fun createAnchor(
        userId: String,
        userName: String,
        type: AnchorType,
        contentText: String,
        lat: Double,
        lon: Double,
        plannedDate: Long = 0L,
        receiverId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // ✅ ПОЛУЧАЕМ АВАТАРКУ ОТПРАВИТЕЛЯ ПЕРЕД СОЗДАНИЕМ
            val senderAvatarUrl = ProfileCache.getAvatar(userId)

            val anchorId = io.appwrite.ID.unique()
            AppwriteManager.databases.createDocument(
                DB_ID, ANCHORS_COL_ID, anchorId,
                mapOf(
                    "userId" to userId,
                    "userName" to userName,
                    "type" to type.value,
                    "contentText" to contentText,
                    "lat" to lat,
                    "lon" to lon,
                    "plannedDate" to plannedDate,
                    "createdAt" to System.currentTimeMillis(),
                    "isActive" to true
                )
            )
            Log.d(TAG, "✅ Якорь создан: $anchorId")

            val recipients = if (receiverId == "all") {
                try {
                    val userDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, userId)
                    (userDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                } catch (e: Exception) {
                    Log.w(TAG, "⚠️ Не удалось получить друзей: ${e.message}")
                    emptyList()
                }
            } else if (receiverId.isNotEmpty()) {
                listOf(receiverId)
            } else {
                emptyList()
            }

            Log.d(TAG, "👥 Получателей: ${recipients.size} -> $recipients")

            val msgType = when (type) {
                AnchorType.ON_FISHING -> MessageTypeV2.ANCHOR_ON_FISHING
                AnchorType.GOING_FISHING -> MessageTypeV2.ANCHOR_GOING_FISHING
                AnchorType.REQUEST_SPOT -> MessageTypeV2.SPOT_REQUEST
            }

            for (friendId in recipients) {
                try {
                    AppwriteManager.databases.createDocument(
                        DB_ID, MESSAGES_COL_ID, io.appwrite.ID.unique(),
                        mapOf(
                            "senderId" to userId,
                            "senderName" to userName,
                            // ✅ ДОБАВЛЕНО ПОЛЕ АВАТАРКИ
                            "senderAvatarUrl" to senderAvatarUrl,
                            "recipientId" to friendId,
                            "type" to msgType.value,
                            "anchorId" to anchorId,
                            "isRead" to false,
                            "createdAt" to System.currentTimeMillis()
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "⚠️ Не удалось отправить $friendId: ${e.message}")
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            logError("createAnchor", e)
            Result.failure(e)
        }
    }

    /**
     * Отправка ответа на якорь + уведомление автору
     * ✅ ТЕПЕРЬ СОХРАНЯЕТ SENDERAVATARURL В УВЕДОМЛЕНИИ ОБ ОТВЕТЕ
     */
    suspend fun sendReply(
        userId: String,
        userName: String,
        userAvatar: String,
        anchorId: String,
        replyType: ReplyType,
        replyText: String,
        recSpotLat: Double = 0.0,
        recSpotLon: Double = 0.0
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AppwriteManager.databases.createDocument(
                DB_ID, REPLIES_COL_ID, io.appwrite.ID.unique(),
                mapOf(
                    "anchorId" to anchorId,
                    "senderId" to userId,
                    "senderName" to userName,
                    "senderAvatarUrl" to userAvatar,
                    "type" to replyType.value,
                    "replyText" to replyText,
                    "recSpotLat" to recSpotLat,
                    "recSpotLon" to recSpotLon,
                    "createdAt" to System.currentTimeMillis()
                )
            )

            try {
                val anchorDoc = AppwriteManager.databases.getDocument(DB_ID, ANCHORS_COL_ID, anchorId)
                val authorId = anchorDoc.data["userId"] as? String ?: ""
                if (authorId.isNotEmpty() && authorId != userId) {
                    // ✅ ПОЛУЧАЕМ АВАТАРКУ ОТВЕТИВШЕГО ДЛЯ УВЕДОМЛЕНИЯ
                    val replySenderAvatar = ProfileCache.getAvatar(userId)

                    AppwriteManager.databases.createDocument(
                        DB_ID, MESSAGES_COL_ID, io.appwrite.ID.unique(),
                        mapOf(
                            "senderId" to userId,
                            "senderName" to userName,
                            // ✅ ДОБАВЛЕНО ПОЛЕ АВАТАРКИ В УВЕДОМЛЕНИЕ
                            "senderAvatarUrl" to replySenderAvatar,
                            "recipientId" to authorId,
                            "type" to MessageTypeV2.ANCHOR_REPLY.value,
                            "anchorId" to anchorId,
                            "isRead" to false,
                            "createdAt" to System.currentTimeMillis()
                        )
                    )
                }
            } catch (_: Exception) { }

            Result.success(Unit)
        } catch (e: Exception) {
            logError("sendReply", e)
            Result.failure(e)
        }
    }

    private fun logError(method: String, e: Exception) {
        Log.e(TAG, "❌ [$method] ${e.message}", e)
        if (e is AppwriteException) {
            Log.e(TAG, "   code=${e.code}, type=${e.type}, response=${e.response}")
        }
    }
}