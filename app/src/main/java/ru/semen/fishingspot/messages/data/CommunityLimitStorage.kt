package ru.semen.fishingspot.messages.data

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ✅ Локальный лимит запросов "Всему сообществу" — 2 раза в день.
 * Одно устройство = один пользователь, поэтому SharedPreferences достаточно.
 */
class CommunityLimitStorage(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("community_limit_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_DATE = "date"
        private const val KEY_COUNT = "count"
        const val DAILY_LIMIT = 2
        private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    }

    private fun today(): String = dateFormat.format(Date())

    /** Сбросить счётчик, если наступил новый день. Возвращает актуальный count. */
    private fun actualize(): Int {
        val savedDate = prefs.getString(KEY_DATE, null)
        val today = today()
        if (savedDate != today) {
            prefs.edit().putString(KEY_DATE, today).putInt(KEY_COUNT, 0).apply()
            return 0
        }
        return prefs.getInt(KEY_COUNT, 0)
    }

    /** Можно ли отправить ещё один запрос сообществу. */
    fun canSend(): Boolean = actualize() < DAILY_LIMIT

    /** Сколько осталось на сегодня. */
    fun remaining(): Int = (DAILY_LIMIT - actualize()).coerceAtLeast(0)

    /** Увеличить счётчик (вызывать при успешном создании якоря). */
    fun increment() {
        val current = actualize()
        prefs.edit().putString(KEY_DATE, today()).putInt(KEY_COUNT, current + 1).apply()
    }
}