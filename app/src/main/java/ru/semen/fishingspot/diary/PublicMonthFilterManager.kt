package ru.semen.fishingspot.diary.calendar

import android.util.Log
import io.appwrite.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.utils.AppwriteManager
import java.util.Calendar
import java.util.TimeZone

/**
 * Кэш публичных точек по месяцам (для фильтра на публичной карте).
 * Ключ: "YYYY-MM" (UTC). Значение: список ID точек.
 * Учитываются только публичные и одобренные точки (visibility=public, isApproved=true).
 */
object PublicMonthFilterManager {

    private const val TAG = "PUBLIC_MONTH_FILTER"
    private const val DB_ID = "6ad5021a0029a2c88786"
    private const val SPOTS_COL_ID = "6ad524e3001c9a28c3e5"

    private val spotsByMonthCache = mutableMapOf<String, MutableList<String>>()
    private var isLoaded = false

    private fun monthKey(year: Int, month: Int): String =
        String.format("%04d-%02d", year, month + 1) // month 0-based

    private fun monthKeyFromMillis(millis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return monthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
    }

    suspend fun loadPublicSpotsMetadata(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (isLoaded) return@withContext Result.success(Unit)

            val twoYearsAgo = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                add(Calendar.YEAR, -2)
            }.timeInMillis

            val response = AppwriteManager.databases.listDocuments(
                databaseId = DB_ID,
                collectionId = SPOTS_COL_ID,
                queries = listOf(
                    Query.equal("visibility", "public"),
                    Query.equal("isApproved", true),
                    Query.greaterThan("createdAt", twoYearsAgo),
                    Query.limit(500)
                )
            )

            spotsByMonthCache.clear()

            for (doc in response.documents) {
                val createdAt = (doc.data["createdAt"] as? Number)?.toLong() ?: continue
                val key = monthKeyFromMillis(createdAt)
                spotsByMonthCache.getOrPut(key) { mutableListOf() }.add(doc.id)
            }

            isLoaded = true
            Log.d(TAG, "✅ Загружено публичных точек по ${spotsByMonthCache.size} месяцам")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка загрузки публичных точек: ${e.message}", e)
            Result.failure(e)
        }
    }

    /** Список месяцев (year, month 0-based), где есть публичные точки, по возрастанию. */
    fun getMonthsWithSpots(): List<Pair<Int, Int>> {
        return spotsByMonthCache.keys.mapNotNull { key ->
            val parts = key.split("-")
            val y = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val m = parts.getOrNull(1)?.toIntOrNull()?.minus(1) ?: return@mapNotNull null
            y to m
        }.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /** ID публичных точек за месяц (year, month 0-based). */
    fun getSpotIdsForMonth(year: Int, month: Int): List<String> {
        return spotsByMonthCache[monthKey(year, month)] ?: emptyList()
    }

    fun clearCache() {
        spotsByMonthCache.clear()
        isLoaded = false
    }
}