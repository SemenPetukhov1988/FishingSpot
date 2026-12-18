package ru.semen.fishingspot.diary.calendar

import android.util.Log
import io.appwrite.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.utils.AppwriteManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DiaryFilterManager {

    private const val TAG = "DIARY_FILTER"
    private const val DB_ID = "6ad5021a0029a2c88786"
    private const val SPOTS_COL_ID = "6ad524e3001c9a28c3e5"

    // ✅ ЛОКАЛЬНОЕ время (как DatePickerDialog в AddPointFragment)
    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }

    private val spotsByDateCache = mutableMapOf<String, MutableList<String>>()

    private var isMySpotsLoaded = false
    private var lastLoadedUserId: String? = null

    suspend fun loadMyCreatedSpotsMetadata(userId: String): Result<Unit> {
        return withContext(Dispatchers.IO) {
            try {
                if (lastLoadedUserId != userId) {
                    spotsByDateCache.clear()
                    isMySpotsLoaded = false
                    lastLoadedUserId = userId
                }

                if (isMySpotsLoaded) return@withContext Result.success(Unit)

                // ✅ Без ограничения по дате (или 10 лет — чтобы старые рыбалки попадали)
                val tenYearsAgo = Calendar.getInstance().apply {
                    add(Calendar.YEAR, -10)
                }.timeInMillis

                val response = AppwriteManager.databases.listDocuments(
                    databaseId = DB_ID,
                    collectionId = SPOTS_COL_ID,
                    queries = listOf(
                        Query.equal("authorId", userId),
                        Query.greaterThan("createdAt", tenYearsAgo),
                        Query.limit(1000)
                    )
                )

                spotsByDateCache.clear()

                for (doc in response.documents) {
                    val createdAt = (doc.data["createdAt"] as? Number)?.toLong() ?: continue
                    val dateKey = dateFormatter.format(Date(createdAt))
                    val spotId = doc.id

                    spotsByDateCache.getOrPut(dateKey) { mutableListOf() }.add(spotId)
                }

                isMySpotsLoaded = true
                Log.d(TAG, "✅ Загружено МЕТАДАННЫХ МОИХ ТОЧЕК для ${spotsByDateCache.size} дней")
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "❌ Ошибка загрузки моих точек: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    fun getDaysForMonth(year: Int, month: Int): List<CalendarDay> {
        val days = mutableListOf<CalendarDay>()
        val cal = Calendar.getInstance().apply {
            set(year, month, 1)
        }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val today = Calendar.getInstance()

        val isCurrentMonth = today.get(Calendar.YEAR) == year && today.get(Calendar.MONTH) == month

        for (dayNum in 1..maxDay) {
            cal.set(Calendar.DAY_OF_MONTH, dayNum)
            val dateKey = dateFormatter.format(cal.time)
            val spotIds = spotsByDateCache[dateKey] ?: emptyList()

            days.add(CalendarDay(
                dayNumber = dayNum,
                spotsCount = spotIds.size,
                isToday = isCurrentMonth && dayNum == today.get(Calendar.DAY_OF_MONTH)
            ))
        }
        return days
    }

    fun getSpotIdsForDate(timestampMillis: Long): List<String> {
        val dateKey = dateFormatter.format(Date(timestampMillis))
        return spotsByDateCache[dateKey] ?: emptyList()
    }

    fun clearCache() {
        spotsByDateCache.clear()
        isMySpotsLoaded = false
        lastLoadedUserId = null
    }
}