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
import ru.semen.fishingspot.offline.util.DraftSpotStorage
import ru.semen.fishingspot.profile_avatar.repository.ProfileRepository
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.ProfileCache
import java.util.Calendar

class MessagesRepository(private val context: Context) {

    private val TAG = "APPWRITE_DIAG"

    private val DB_ID = "6ad5021a0029a2c88786"
    private val ANCHORS_COL_ID = "6b0c4d41002976ffb66e"
    private val REPLIES_COL_ID = "6b0c4f08003411920d3b"
    private val MESSAGES_COL_ID = "6b0c502f0032b82ce158"
    private val USERS_COL_ID = "6ad5022b003770d2864c"
    private val SPOTS_COL_ID = "6ad524e3001c9a28c3e5"

    companion object {
        const val ERROR_ALREADY_REPLIED = "ALREADY_REPLIED"
        const val ERROR_LIMIT_EXCEEDED = "LIMIT_EXCEEDED"
        const val RECEIVER_MODE_FRIEND = "friend"
        const val RECEIVER_MODE_ALL_FRIENDS = "all_friends"
        const val RECEIVER_MODE_COMMUNITY = "community"
    }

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
            isActive = d["isActive"] as? Boolean ?: true,
            receiverMode = d["receiverMode"] as? String ?: "",
            jointRole = d["jointRole"] as? String ?: ""
        )
    }

    /**
     * ✅ Свежесть элемента: max(createdAt якоря/сообщения, max(createdAt ЧУЖИХ ответов)).
     * Свои ответы (senderId == currentUserId) не учитываются.
     * Покрыты все 6 типов FeedItem.
     */
    private fun activityTimestamp(item: FeedItem, currentUserId: String): Long {
        val base = when (item) {
            is AnchorGroupItem -> item.anchor.createdAt
            is GoingFishingAnchorItem -> item.anchor.createdAt
            is JointTripAnchorItem -> item.anchor.createdAt
            is AnchorNotificationItem -> item.message.createdAt
            is SimpleMessageItem -> item.message.createdAt
            is AnchorReplyNotificationItem -> item.notification.createdAt
        }
        val latestForeignReply = when (item) {
            is AnchorGroupItem -> item.replies.filter { it.senderId != currentUserId }.maxOfOrNull { it.createdAt }
            is GoingFishingAnchorItem -> item.replies.filter { it.senderId != currentUserId }.maxOfOrNull { it.createdAt }
            is JointTripAnchorItem -> item.replies.filter { it.senderId != currentUserId }.maxOfOrNull { it.createdAt }
            is AnchorNotificationItem -> item.replies.filter { it.senderId != currentUserId }.maxOfOrNull { it.createdAt }
            else -> null
        }
        return maxOf(base, latestForeignReply ?: 0L)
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
                    senderAvatarUrl = d["senderAvatarUrl"] as? String ?: "",
                    recipientId = d["recipientId"] as? String ?: "",
                    type = MessageTypeV2.fromString(d["type"] as? String ?: ""),
                    anchorId = d["anchorId"] as? String ?: "",
                    isRead = d["isRead"] as? Boolean ?: false,
                    createdAt = (d["createdAt"] as? Number)?.toLong() ?: 0L,
                    relatedSpotId = d["relatedSpotId"] as? String,
                    highlightCommentId = d["highlightCommentId"] as? String,
                    contentText = d["contentText"] as? String,
                    relatedSpotTitle = d["relatedSpotTitle"] as? String
                )
            }
            Log.d(TAG, "📥 Входящих уведомлений: ${userMessages.size}")

            val friendAnchorIds = userMessages
                .filter { it.anchorId.isNotEmpty() && it.anchorId !in myAnchorIds }
                .filter { it.type in setOf(
                    MessageTypeV2.ANCHOR_ON_FISHING,
                    MessageTypeV2.ANCHOR_GOING_FISHING,
                    MessageTypeV2.ANCHOR_JOINT_TRIP,
                    MessageTypeV2.SPOT_REQUEST
                ) }
                .map { it.anchorId }.distinct()

            val allAnchorIds = (myAnchorIds + friendAnchorIds).distinct()

            val repliesByAnchor = mutableMapOf<String, List<AnchorReply>>()
            if (allAnchorIds.isNotEmpty()) {
                val repliesResp = AppwriteManager.databases.listDocuments(
                    DB_ID, REPLIES_COL_ID,
                    listOf(
                        Query.equal("anchorId", allAnchorIds),
                        Query.orderAsc("createdAt"),
                        Query.limit(200)
                    )
                )
                Log.d(TAG, "📥 Ответов на якоря: ${repliesResp.documents.size}")
                repliesResp.documents.groupBy { it.data["anchorId"] as? String ?: "" }.forEach { (aid, docs) ->
                    repliesByAnchor[aid] = docs.map { rDoc ->
                        val rd = rDoc.data
                        AnchorReply(
                            id = rDoc.id,
                            anchorId = rd["anchorId"] as? String ?: "",
                            anchorOwnerId = rd["anchorOwnerId"] as? String ?: "",
                            senderId = rd["senderId"] as? String ?: "",
                            senderName = rd["senderName"] as? String ?: "",
                            senderAvatarUrl = rd["senderAvatarUrl"] as? String ?: "",
                            type = ReplyType.fromString(rd["type"] as? String ?: ""),
                            replyText = rd["replyText"] as? String ?: "",
                            recSpotLat = (rd["recSpotLat"] as? Number)?.toDouble() ?: 0.0,
                            recSpotLon = (rd["recSpotLon"] as? Number)?.toDouble() ?: 0.0,
                            createdAt = (rd["createdAt"] as? Number)?.toLong() ?: 0L,
                            isRead = rd["isRead"] as? Boolean ?: false,
                            contact = rd["contact"] as? String ?: "",
                            parentReplyId = rd["parentReplyId"] as? String ?: ""
                        )
                    }
                }
            }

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
                when (anchor.type) {
                    AnchorType.GOING_FISHING -> feedItems.add(GoingFishingAnchorItem(anchor, replies))
                    AnchorType.JOINT_TRIP -> feedItems.add(JointTripAnchorItem(anchor, replies))
                    else -> feedItems.add(AnchorGroupItem(anchor, replies))
                }
            }

            for (msg in userMessages) {
                when (msg.type) {
                    MessageTypeV2.ANCHOR_ON_FISHING,
                    MessageTypeV2.ANCHOR_GOING_FISHING,
                    MessageTypeV2.ANCHOR_JOINT_TRIP,
                    MessageTypeV2.SPOT_REQUEST -> {
                        val friendAnchor = friendAnchorsMap[msg.anchorId]
                        if (friendAnchor != null) {
                            val replies = repliesByAnchor[msg.anchorId] ?: emptyList()
                            feedItems.add(AnchorNotificationItem(message = msg, anchor = friendAnchor, replies = replies))
                        } else {
                            feedItems.add(SimpleMessageItem(message = msg))
                        }
                    }
                    MessageTypeV2.COMMENT_ON_SPOT,
                    MessageTypeV2.REPLY_TO_COMMENT -> {
                        feedItems.add(SimpleMessageItem(message = msg))
                    }
                    else -> feedItems.add(SimpleMessageItem(message = msg))
                }
            }

            try {
                val drafts = DraftSpotStorage.getAll(context)
                if (drafts.isNotEmpty()) {
                    Log.d(TAG, "📥 Локальных черновиков: ${drafts.size}")
                    for (draft in drafts) {
                        val draftMessage = UserMessage(
                            id = draft.id,
                            senderId = draft.authorId,
                            senderName = draft.authorName.ifEmpty { "Черновик точки" },
                            senderAvatarUrl = "",
                            recipientId = userId,
                            type = MessageTypeV2.DRAFT_SPOT,
                            anchorId = "",
                            isRead = draft.isRead,
                            createdAt = draft.createdAt,
                            contentText = draft.name,
                            relatedSpotId = draft.id,
                            highlightCommentId = null,
                            relatedSpotTitle = draft.name
                        )
                        feedItems.add(SimpleMessageItem(message = draftMessage))
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Не удалось загрузить черновики: ${e.message}")
            }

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

            // ✅ Сортировка: свежие сверху, по activityTimestamp (чужие ответы учитываются, свои — нет)
            val sortedItems = feedItems.sortedWith(
                compareByDescending<FeedItem> { activityTimestamp(it, userId) }
                    .thenByDescending { it.timestamp }
            )

            Result.success(sortedItems)

        } catch (e: Exception) {
            logError("getFeedItems", e)
            Result.failure(e)
        }
    }

    suspend fun markAsRead(messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            AppwriteManager.databases.updateDocument(
                databaseId = DB_ID,
                collectionId = MESSAGES_COL_ID,
                documentId = messageId,
                data = mapOf("isRead" to true)
            )
            Result.success(Unit)
        } catch (e: Exception) {
            logError("markAsRead", e)
            Result.failure(e)
        }
    }

    suspend fun markRepliesAsRead(anchorId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val replies = AppwriteManager.databases.listDocuments(
                DB_ID, REPLIES_COL_ID,
                listOf(Query.equal("anchorId", anchorId), Query.equal("isRead", false))
            )

            for (reply in replies.documents) {
                AppwriteManager.databases.updateDocument(
                    databaseId = DB_ID,
                    collectionId = REPLIES_COL_ID,
                    documentId = reply.id,
                    data = mapOf("isRead" to true)
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            logError("markRepliesAsRead", e)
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

    suspend fun createAnchor(
        userId: String,
        userName: String,
        type: AnchorType,
        contentText: String,
        lat: Double,
        lon: Double,
        plannedDate: Long = 0L,
        receiverId: String = "",
        jointRole: String = "",
        contact: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val senderAvatarUrl = ProfileCache.getAvatar(userId) ?: ""

            val receiverMode = when (receiverId) {
                "community" -> RECEIVER_MODE_COMMUNITY
                "all" -> RECEIVER_MODE_ALL_FRIENDS
                else -> RECEIVER_MODE_FRIEND
            }

            if (receiverMode == RECEIVER_MODE_COMMUNITY) {
                val startOfDay = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis

                val todayAnchors = AppwriteManager.databases.listDocuments(
                    DB_ID, ANCHORS_COL_ID,
                    listOf(
                        Query.equal("userId", userId),
                        Query.equal("type", type.value),
                        Query.equal("receiverMode", RECEIVER_MODE_COMMUNITY),
                        Query.greaterThan("createdAt", startOfDay),
                        Query.limit(10)
                    )
                )
                if (todayAnchors.documents.size >= 7) {
                    Log.d(TAG, "⛔ Лимит запросов сообществу исчерпан (${todayAnchors.documents.size})")
                    return@withContext Result.failure(IllegalStateException(ERROR_LIMIT_EXCEEDED))
                }
            }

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
                    "isActive" to true,
                    "receiverMode" to receiverMode,
                    "jointRole" to jointRole
                )
            )
            Log.d(TAG, "✅ Якорь создан: $anchorId (mode=$receiverMode)")

            val recipients: List<String> = when (receiverMode) {
                RECEIVER_MODE_COMMUNITY -> findCommunityRecipients(lat, lon, userId)
                RECEIVER_MODE_ALL_FRIENDS -> {
                    try {
                        val userDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, userId)
                        (userDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                    } catch (e: Exception) {
                        Log.w(TAG, "⚠️ Не удалось получить друзей: ${e.message}")
                        emptyList()
                    }
                }
                else -> if (receiverId.isNotEmpty()) listOf(receiverId) else emptyList()
            }

            val msgType = when (type) {
                AnchorType.ON_FISHING -> MessageTypeV2.ANCHOR_ON_FISHING
                AnchorType.GOING_FISHING -> MessageTypeV2.ANCHOR_GOING_FISHING
                AnchorType.REQUEST_SPOT -> MessageTypeV2.SPOT_REQUEST
                AnchorType.JOINT_TRIP -> MessageTypeV2.ANCHOR_JOINT_TRIP
            }

            val notifContentText: String? = if (type == AnchorType.JOINT_TRIP) {
                "Для связи: $contact"
            } else null

            for (friendId in recipients) {
                try {
                    val msgData = mutableMapOf<String, Any>(
                        "senderId" to userId,
                        "senderName" to userName,
                        "senderAvatarUrl" to senderAvatarUrl,
                        "recipientId" to friendId,
                        "type" to msgType.value,
                        "anchorId" to anchorId,
                        "isRead" to false,
                        "createdAt" to System.currentTimeMillis()
                    )
                    if (notifContentText != null) {
                        msgData["contentText"] = notifContentText
                    }
                    AppwriteManager.databases.createDocument(
                        DB_ID, MESSAGES_COL_ID, io.appwrite.ID.unique(),
                        msgData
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

    private suspend fun findCommunityRecipients(lat: Double, lon: Double, excludeUserId: String): List<String> {
        val radiusKm = 500.0
        val latDelta = radiusKm / 111.0
        val lonDelta = radiusKm / (111.0 * kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.01))

        val minLat = lat - latDelta
        val maxLat = lat + latDelta
        val minLon = lon - lonDelta
        val maxLon = lon + lonDelta

        val spotsResp = try {
            AppwriteManager.databases.listDocuments(
                DB_ID, SPOTS_COL_ID,
                listOf(
                    Query.greaterThan("latitude", minLat),
                    Query.lessThan("latitude", maxLat),
                    Query.greaterThan("longitude", minLon),
                    Query.lessThan("longitude", maxLon),
                    Query.limit(500)
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Ошибка поиска точек по радиусу: ${e.message}")
            return emptyList()
        }

        val authors = mutableSetOf<String>()
        for (doc in spotsResp.documents) {
            val sLat = (doc.data["latitude"] as? Number)?.toDouble() ?: continue
            val sLon = (doc.data["longitude"] as? Number)?.toDouble() ?: continue
            val authorId = doc.data["authorId"] as? String ?: continue
            if (authorId.isEmpty() || authorId == excludeUserId) continue
            if (haversineKm(lat, lon, sLat, sLon) <= radiusKm) {
                authors.add(authorId)
            }
        }
        Log.d(TAG, "👥 Получателей по радиусу: ${authors.size}")
        return authors.toList()
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }

    suspend fun sendReply(
        userId: String,
        userName: String,
        userAvatar: String,
        anchorId: String,
        anchorOwnerId: String,
        replyType: ReplyType,
        replyText: String,
        recSpotLat: Double = 0.0,
        recSpotLon: Double = 0.0,
        contact: String = "",
        parentReplyId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            Log.d("REPLY_DEBUG", "📥 [sendReply] anchorId='$anchorId', anchorOwnerId='$anchorOwnerId', parentReplyId='$parentReplyId'")

            if (anchorOwnerId.isEmpty()) {
                Log.e("REPLY_DEBUG", "❌ ВНИМАНИЕ: anchorOwnerId ПУСТОЙ! Значит, он не дошел из UI.")
            }

            if (replyType == ReplyType.JOIN || replyType == ReplyType.WISH || replyType == ReplyType.TAKE) {
                val existing = AppwriteManager.databases.listDocuments(
                    DB_ID, REPLIES_COL_ID,
                    listOf(
                        Query.equal("anchorId", anchorId),
                        Query.equal("senderId", userId),
                        Query.limit(10)
                    )
                )
                val alreadyAnswered = existing.documents.any { doc ->
                    val t = doc.data["type"] as? String ?: ""
                    t == ReplyType.JOIN.value || t == ReplyType.WISH.value || t == ReplyType.TAKE.value
                }
                if (alreadyAnswered) {
                    Log.d(TAG, "⛔ [sendReply] Пользователь $userId уже ответил на якорь $anchorId")
                    return@withContext Result.failure(IllegalStateException(ERROR_ALREADY_REPLIED))
                }
            }

            val replyDocId = io.appwrite.ID.unique()

            // ✅ ВСЕГДА isRead = false при создании.
            //   Индикация «непрочитано» — на стороне получателя. Свои ответы не считаются
            //   не из-за isRead, а из-за фильтра senderId != currentUserId в updateUnreadCounts.
            //   (Раньше было (userId == anchorOwnerId) → ломало индикацию чужих ответов под входящими якорями.)
            val replyIsRead = false

            AppwriteManager.databases.createDocument(
                DB_ID, REPLIES_COL_ID, replyDocId,
                mapOf(
                    "anchorId" to anchorId,
                    "anchorOwnerId" to anchorOwnerId,
                    "senderId" to userId,
                    "senderName" to userName,
                    "senderAvatarUrl" to userAvatar,
                    "type" to replyType.value,
                    "replyText" to replyText,
                    "recSpotLat" to recSpotLat,
                    "recSpotLon" to recSpotLon,
                    "createdAt" to System.currentTimeMillis(),
                    "isRead" to replyIsRead,
                    "contact" to contact,
                    "parentReplyId" to parentReplyId
                )
            )
            Log.d(TAG, "✅ Ответ создан: $replyDocId (parentReplyId='$parentReplyId', isRead=$replyIsRead)")

            if (parentReplyId.isNotEmpty()) {
                try {
                    val parentDoc = AppwriteManager.databases.getDocument(DB_ID, REPLIES_COL_ID, parentReplyId)
                    val parentSenderId = parentDoc.data["senderId"] as? String ?: ""
                    if (parentSenderId.isNotEmpty() && parentSenderId != userId) {
                        val notifText = "$userName ответил на ваш ответ: $replyText"
                        AppwriteManager.databases.createDocument(
                            DB_ID, MESSAGES_COL_ID, io.appwrite.ID.unique(),
                            mapOf(
                                "senderId" to userId,
                                "senderName" to userName,
                                "senderAvatarUrl" to userAvatar,
                                "recipientId" to parentSenderId,
                                "type" to MessageTypeV2.REPLY_TO_ANCHOR_REPLY.value,
                                "anchorId" to anchorId,
                                "isRead" to false,
                                "createdAt" to System.currentTimeMillis(),
                                "contentText" to notifText
                            )
                        )
                        Log.d(TAG, "✅ Уведомление REPLY_TO_ANCHOR_REPLY отправлено: $parentSenderId")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "⚠️ Не удалось отправить уведомление автору ответа: ${e.message}")
                }
            }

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