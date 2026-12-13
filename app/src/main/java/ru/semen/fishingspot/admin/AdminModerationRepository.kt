package ru.semen.fishingspot.admin

import android.content.Context
import android.util.Log
import io.appwrite.Query
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.utils.AppwriteManager

class AdminModerationRepository(private val context: Context) {

    private val databaseId = "6ad5021a0029a2c88786"
    private val spotsCollectionId = "6ad524e3001c9a28c3e5"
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

            // ✅ ДОБАВЛЕНЫ КООРДИНАТЫ АВТОРА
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
            AppwriteManager.databases.updateDocument(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                documentId = documentId,
                data = mapOf("isApproved" to true)
            )
            Log.d(TAG, "✅ Точка $documentId одобрена")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка одобрения", e)
            Result.failure(e)
        }
    }

    suspend fun rejectSpot(documentId: String): Result<Unit> {
        return try {
            AppwriteManager.databases.deleteDocument(
                databaseId = databaseId,
                collectionId = spotsCollectionId,
                documentId = documentId
            )
            Log.d(TAG, "🗑️ Точка $documentId отклонена и удалена")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка отклонения", e)
            Result.failure(e)
        }
    }
}