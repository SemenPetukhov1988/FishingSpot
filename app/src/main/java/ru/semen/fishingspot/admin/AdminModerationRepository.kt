package ru.semen.fishingspot.admin

import android.content.Context
import android.util.Log
import io.appwrite.Query
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.messages.data.enums.MessageTypeV2
import ru.semen.fishingspot.utils.AppwriteManager

class AdminModerationRepository(private val context: Context) {

    private val databaseId = "6ad5021a0029a2c88786"
    private val spotsCollectionId = "6ad524e3001c9a28c3e5"
    private val messagesCollectionId = "6b0c502f0032b82ce158" // user_messages_v2
    private val TAG = "ADMIN_MODERATION"

    private fun toSpot(documentId: String, data: Map<String, Any?>): FishingSpot {
        return FishingSpot(
            documentId = documentId,
            latitude = (data["latitude"] as? Number)?.toDouble() ?: 0.0,
            longitude = (data["longitude"] as? Number)?.toDouble() ?: 0.0,
            name = data["name"] as? String ?: "Без названия",
            description = data["description"] as? String ?: "",
            catchWeight = (data["catchWeight"] as? Number)?.toDouble() ?: 0.0,
            fishType = data["fishType"] as? String,
            photoUrl = data["photoUrl"] as? String,
            isVerified = data["isVerified"] as? Boolean ?: false,
            authorId = data["authorId"] as? String ?: "",
            authorName = data["authorName"] as? String ?: "Неизвестно",
            visibility = data["visibility"] as? String ?: "private",
            isPublicOnMap = data["isPublicOnMap"] as? Boolean ?: false,
            createdAt = (data["createdAt"] as? Number)?.toLong() ?: 0L,
            postText = data["postText"] as? String ?: "",
            isApproved = data["isApproved"] as? Boolean ?: false,
            authorLat = (data["authorLat"] as? Number)?.toDouble() ?: 0.0,
            authorLon = (data["authorLon"] as? Number)?.toDouble() ?: 0.0
        )
    }

    suspend fun getPendingSpots(): Result<List<FishingSpot>> {
        return try {
            val response = AppwriteManager.databases.listDocuments(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                queries = listOf(
                    Query.equal("isApproved", false),
                    Query.equal("visibility", "public"),
                    Query.orderDesc("createdAt")
                )
            )
            val spots = response.documents.map { toSpot(it.id, it.data) }
            Log.d(TAG, "📥 Загружено на модерацию: ${spots.size}")
            Result.success(spots)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка загрузки модерации", e)
            Result.failure(e)
        }
    }

    suspend fun approveSpot(documentId: String): Result<Unit> {
        return try {
            Log.d(TAG, "Попытка одобрить точку: $documentId")

            // 1. Получаем данные точки
            val spotDoc = AppwriteManager.databases.getDocument(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                documentId = documentId
            )
            val authorId = spotDoc.data["authorId"] as? String ?: ""
            val spotName = spotDoc.data["name"] as? String ?: "Без названия"
            val authorName = spotDoc.data["authorName"] as? String ?: "Рыбак"

            // 2. Обновляем статус точки
            AppwriteManager.databases.updateDocument(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                documentId = documentId,
                data = mapOf("isApproved" to true)
            )
            Log.d(TAG, "✅ Точка $documentId одобрена")

            // 3. Отправляем уведомление автору (твой существующий код)
            if (authorId.isNotEmpty()) {
                try {
                    val notificationData = mapOf(
                        "senderId" to "admin",
                        "senderName" to "Модератор",
                        "recipientId" to authorId,
                        "type" to "SPOT_APPROVED",
                        "contentText" to "Ваша точка \"$spotName\" успешно прошла модерацию и опубликована на карте!",
                        "relatedSpotId" to documentId,
                        "anchorId" to "",
                        "isRead" to false,
                        "createdAt" to System.currentTimeMillis()
                    )

                    AppwriteManager.databases.createDocument(
                        databaseId = databaseId,
                        collectionId = messagesCollectionId,
                        documentId = io.appwrite.ID.unique(),
                        data = notificationData
                    )
                    Log.d(TAG, "📩 Уведомление об одобрении отправлено автору $authorId")
                } catch (e: Exception) {
                    Log.e(TAG, "❌ Ошибка отправки уведомления об одобрении: ${e.message}", e)
                }
            }

            // ✅ 4. НОВАЯ ЛОГИКА: Рассылка друзьям о публикации точки
            // ✅ 4. Рассылка друзьям о публикации точки
            if (authorId.isNotEmpty()) {
                try {
                    val userDoc = AppwriteManager.databases.getDocument(
                        databaseId = databaseId,
                        collectionId = "6ad5022b003770d2864c",
                        documentId = authorId
                    )
                    val friendIds = (userDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()

                    if (friendIds.isNotEmpty()) {
                        val authorAvatar = ru.semen.fishingspot.utils.ProfileCache.getAvatar(authorId)

                        for (friendId in friendIds) {
                            try {
                                AppwriteManager.databases.createDocument(
                                    databaseId = databaseId,
                                    collectionId = messagesCollectionId,
                                    documentId = io.appwrite.ID.unique(),
                                    data = mapOf(
                                        "senderId" to authorId,
                                        "senderName" to authorName,
                                        "senderAvatarUrl" to authorAvatar,
                                        "recipientId" to friendId,
                                        // ✅ ИСПОЛЬЗУЕМ НОВЫЙ ТИП ИЗ ENUM
                                        "type" to MessageTypeV2.SPOT_BECAME_PUBLIC.value,
                                        "contentText" to "$authorName опубликовал точку \"$spotName\" на общей карте!",
                                        "relatedSpotId" to documentId,
                                        "anchorId" to "",
                                        "isRead" to false,
                                        "createdAt" to System.currentTimeMillis()
                                    )
                                )
                            } catch (e: Exception) {
                                Log.e(TAG, "❌ Ошибка отправки другу $friendId: ${e.message}")
                            }
                        }
                        Log.d(TAG, "📤 Уведомления о публикации отправлены ${friendIds.size} друзьям")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "⚠️ Не удалось получить друзей для рассылки: ${e.message}")
                }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка одобрения точки $documentId: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun rejectSpot(documentId: String, reason: String): Result<Unit> {
        return try {
            val spotDoc = AppwriteManager.databases.getDocument(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                documentId = documentId
            )
            val authorId = spotDoc.data["authorId"] as? String ?: ""
            val spotName = spotDoc.data["name"] as? String ?: "Без названия"

            if (authorId.isNotEmpty()) {
                AppwriteManager.databases.updateDocument(
                    databaseId = databaseId,
                    collectionId = spotsCollectionId,
                    documentId = documentId,
                    data = mapOf(
                        "visibility" to "private",
                        "isPublicOnMap" to false
                    )
                )

                val notificationData = mapOf(
                    "senderId" to "admin",
                    "senderName" to "Модератор",
                    "recipientId" to authorId,
                    "type" to "SPOT_REJECTED",
                    "contentText" to "Ваша точка \"$spotName\" отклонена. Причина: $reason",
                    "relatedSpotId" to documentId,
                    "anchorId" to "", // ✅ ДОБАВЛЕНО (обязательное поле)
                    "isRead" to false,
                    "createdAt" to System.currentTimeMillis()
                )

                AppwriteManager.databases.createDocument(
                    databaseId = databaseId,
                    collectionId = messagesCollectionId,
                    documentId = io.appwrite.ID.unique(),
                    data = notificationData
                )
                Log.d(TAG, "📩 Уведомление об отклонении отправлено автору $authorId")
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка отклонения", e)
            Result.failure(e)
        }
    }
}