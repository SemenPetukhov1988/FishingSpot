package ru.semen.fishingspot.offline.data

/**
 * Локальный черновик точки, созданный без интернета.
 * Хранится в DraftSpotStorage (JSON-файл в filesDir + фото в filesDir/drafts/).
 *
 * Поля совпадают с тем, что нужно для публикации через SpotAppwriteRepository.createSpot,
 * чтобы при публикации можно было передать данные 1-в-1.
 */
data class DraftSpot(
    val id: String = "",                       // UUID, генерируется локально
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val name: String = "",
    val description: String = "",              // metaInfo (дата, место, снасть, наживка, рыба)
    val postText: String = "",                 // текст поста от пользователя
    val catchWeight: Double = 0.0,
    val fishType: String? = null,
    val visibility: String = "private",        // "private" | "friends" | "public"
    val createdAt: Long = System.currentTimeMillis(),
    val authorId: String = "",
    val authorName: String = "Неизвестно",
    val authorLat: Double = 0.0,
    val authorLon: Double = 0.0,
    val photoLocalPath: String? = null,        // путь к локальному файлу фото (в filesDir/drafts/)
    val photoUrl: String? = null,              // заполняется после публикации (не используется в черновике)
    val isRead: Boolean = false                // ✅ НОВОЕ: прочитан ли черновик (для индикатора)
)