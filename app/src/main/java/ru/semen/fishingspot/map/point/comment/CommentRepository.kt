package ru.semen.fishingspot.map.point.comment

import android.content.Context
import android.util.Log
import io.appwrite.ID
import io.appwrite.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.messages.data.enums.MessageTypeV2
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager

class CommentRepository {

    private val TAG = "COMMENT_REPO"
    private val NOTIF_TAG = "COMMENT_NOTIF"

    private val DATABASE_ID = "6ad5021a0029a2c88786"
    private val COMMENTS_COL_ID = "6adcf7ad002d061647dc"
    private val SPOTS_COL_ID = "6ad524e3001c9a28c3e5"
    private val MESSAGES_COL_ID = "6b0c502f0032b82ce158"

    suspend fun getCommentsForSpot(spotId: String): List<Comment> = withContext(Dispatchers.IO) {
        try {
            val result = AppwriteManager.databases.listDocuments(
                databaseId = DATABASE_ID,
                collectionId = COMMENTS_COL_ID,
                queries = listOf(
                    Query.equal("spotId", spotId),
                    Query.orderAsc("createdAt"),
                    Query.limit(100)
                )
            )

            val flatList = result.documents.map { doc ->
                val data = doc.data
                Comment(
                    id = doc.id,
                    spotId = (data["spotId"] as? String) ?: "",
                    parentId = (data["parentId"] as? String)?.takeIf { it != "null" && it.isNotEmpty() },
                    userId = (data["userId"] as? String) ?: "",
                    userName = (data["userName"] as? String) ?: "Рыбак",
                    text = (data["text"] as? String) ?: "",
                    createdAt = (data["createdAt"] as? Long) ?: 0L,
                    authorAvatarUrl = data["authorAvatarUrl"] as? String
                )
            }

            buildThreadedComments(flatList)

        } catch (e: Exception) {
            Log.e(TAG, "Ошибка загрузки: ${e.message}", e)
            emptyList()
        }
    }

    suspend fun addComment(context: Context, spotId: String, text: String, parentId: String?): Result<Boolean> =
        withContext(Dispatchers.IO) {
            Log.d(TAG, "🚀 [START] addComment вызван. SpotId=$spotId, ParentId=$parentId")

            try {
                val userId = UserSessionManager.getCurrentUserId(context)
                    ?: throw Exception("Не авторизован")
                val userName = UserSessionManager.getCurrentNickname(context) ?: "Рыбак"
                val myAvatarUrl = ProfileCache.getAvatar(userId)

                Log.d(TAG, "👤 Пользователь: $userId ($userName)")

                val newCommentId = ID.unique()

                Log.d(TAG, "💾 Сохраняем комментарий в коллекцию...")
                AppwriteManager.databases.createDocument(
                    databaseId = DATABASE_ID,
                    collectionId = COMMENTS_COL_ID,
                    documentId = newCommentId,
                    data = mapOf(
                        "spotId" to spotId,
                        "parentId" to (parentId ?: "null"),
                        "userId" to userId,
                        "userName" to userName,
                        "text" to text,
                        "createdAt" to System.currentTimeMillis(),
                        "authorAvatarUrl" to myAvatarUrl
                    )
                )
                Log.d(TAG, "✅ Комментарий успешно сохранен! ID: $newCommentId")

                Log.d(TAG, "🔔 Запускаем создание уведомления...")
                createCommentNotification(userId, userName, myAvatarUrl, spotId, parentId, text, newCommentId)

                Result.success(true)
            } catch (e: Exception) {
                Log.e(TAG, "❌ [FATAL] Ошибка отправки комментария: ${e.message}", e)
                Result.failure(e)
            }
        }

    private suspend fun createCommentNotification(
        senderId: String,
        senderName: String,
        senderAvatarUrl: String?,
        spotId: String,
        parentId: String?,
        commentText: String,
        newCommentId: String
    ) {
        Log.d(NOTIF_TAG, "🔍 [NOTIF START] Определение получателя...")

        try {
            val recipientId: String?
            val notificationType: String
            val targetId: String
            var spotTitle: String = "Без названия"

            val highlightId: String? = newCommentId

            if (!parentId.isNullOrEmpty() && parentId != "null") {
                Log.d(NOTIF_TAG, "📝 Сценарий Б: Ответ на комментарий $parentId")

                val parentDoc = AppwriteManager.databases.getDocument(
                    DATABASE_ID, COMMENTS_COL_ID, parentId
                )
                val parentUserId = parentDoc.data["userId"] as? String
                Log.d(NOTIF_TAG, "👤 Автор родительского коммента: $parentUserId")

                if (parentUserId != null && parentUserId != senderId) {
                    recipientId = parentUserId
                    notificationType = MessageTypeV2.REPLY_TO_COMMENT.value
                    targetId = parentId

                    try {
                        val spotDoc = AppwriteManager.databases.getDocument(DATABASE_ID, SPOTS_COL_ID, spotId)
                        spotTitle = spotDoc.data["name"] as? String ?: "Без названия"
                    } catch (e: Exception) { }

                    Log.d(NOTIF_TAG, "✅ Получатель найден: $recipientId (Тип: REPLY_TO_COMMENT)")
                } else {
                    Log.w(NOTIF_TAG, "⏭️ Пропуск: Сам себе или автор не найден")
                    return
                }
            } else {
                Log.d(NOTIF_TAG, "📍 Сценарий А: Комментарий к точке $spotId")

                val spotDoc = AppwriteManager.databases.getDocument(
                    DATABASE_ID, SPOTS_COL_ID, spotId
                )
                val spotAuthorId = spotDoc.data["authorId"] as? String
                spotTitle = spotDoc.data["name"] as? String ?: "Без названия"

                Log.d(NOTIF_TAG, "👤 Владелец точки: $spotAuthorId")

                if (spotAuthorId != null && spotAuthorId != senderId) {
                    recipientId = spotAuthorId
                    notificationType = MessageTypeV2.COMMENT_ON_SPOT.value
                    targetId = spotId
                    Log.d(NOTIF_TAG, "✅ Получатель найден: $recipientId (Тип: COMMENT_ON_SPOT)")
                } else {
                    Log.w(NOTIF_TAG, "⏭️ Пропуск: Сам себе или authorId пустой")
                    return
                }
            }

            Log.d(NOTIF_TAG, "📤 Отправка документа в user_messages_v2...")
            AppwriteManager.databases.createDocument(
                databaseId = DATABASE_ID,
                collectionId = MESSAGES_COL_ID,
                documentId = ID.unique(),
                data = mapOf(
                    "senderId" to senderId,
                    "senderName" to senderName,
                    "senderAvatarUrl" to senderAvatarUrl,
                    "recipientId" to recipientId,
                    "type" to notificationType,
                    "anchorId" to targetId,
                    "contentText" to commentText,
                    "relatedSpotTitle" to spotTitle, // ✅ НОВОЕ ПОЛЕ
                    "isRead" to false,
                    "createdAt" to System.currentTimeMillis(),
                    "relatedSpotId" to spotId,
                    "highlightCommentId" to highlightId
                )
            )
            Log.d(NOTIF_TAG, "🎉 УВЕДОМЛЕНИЕ УСПЕШНО СОЗДАНО ДЛЯ $recipientId")

        } catch (e: Exception) {
            Log.e(NOTIF_TAG, "💥 ОШИБКА ПРИ СОЗДАНИИ УВЕДОМЛЕНИЯ: ${e.message}", e)
        }
    }

    private fun buildThreadedComments(comments: List<Comment>): List<Comment> {
        val commentMap = comments.associateBy { it.id }
        val roots = mutableListOf<Comment>()
        val childrenMap = mutableMapOf<String, MutableList<Comment>>()

        for (comment in comments) {
            if (comment.parentId == null || !commentMap.containsKey(comment.parentId)) {
                roots.add(comment)
            } else {
                childrenMap.getOrPut(comment.parentId) { mutableListOf() }.add(comment)
            }
        }

        val result = mutableListOf<Comment>()
        fun addWithChildren(parent: Comment) {
            result.add(parent)
            childrenMap[parent.id]?.forEach { child ->
                addWithChildren(child)
            }
        }

        roots.forEach { root -> addWithChildren(root) }
        return result
    }
}