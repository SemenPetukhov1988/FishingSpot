package ru.semen.fishingspot.messages.data

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ✅ Локальный лимит запросов "Всему сообществу" — 2 раза в день, ОТДЕЛЬНО для каждого типа якоря.
 * Одно устройство = один пользователь, поэтому SharedPreferences достаточно.
 */
class CommunityLimitStorage(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("community_limit_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_DATE = "date"
        private const val KEY_COUNT = "count"
        const val DAILY_LIMIT = 7
        private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    }

    private fun today(): String = dateFormat.format(Date())

    private fun dateKey(type: String): String = "${type}_$KEY_DATE"
    private fun countKey(type: String): String = "${type}_$KEY_COUNT"

    /** Сбросить счётчик, если наступил новый день. Возвращает актуальный count для типа. */
    private fun actualize(type: String): Int {
        val savedDate = prefs.getString(dateKey(type), null)
        val today = today()
        if (savedDate != today) {
            prefs.edit().putString(dateKey(type), today).putInt(countKey(type), 0).apply()
            return 0
        }
        return prefs.getInt(countKey(type), 0)
    }

    /** Можно ли отправить ещё один запрос сообществу для типа. */
    fun canSend(type: String): Boolean = actualize(type) < DAILY_LIMIT

    /** Сколько осталось на сегодня для типа. */
    fun remaining(type: String): Int = (DAILY_LIMIT - actualize(type)).coerceAtLeast(0)

    /** Увеличить счётчик для типа (вызывать при успешном создании якоря). */
    fun increment(type: String) {
        val current = actualize(type)
        if (current >= DAILY_LIMIT) return
        prefs.edit().putString(dateKey(type), today()).putInt(countKey(type), current + 1).apply()
    }
}