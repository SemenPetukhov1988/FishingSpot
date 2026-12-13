package ru.semen.fishingspot.utils

import android.content.Context
import androidx.core.content.edit

object UserSessionManager {
    private const val PREFS_NAME = "user_session_prefs"
    private const val KEY_USER_ID = "current_user_id"
    private const val KEY_NICKNAME = "current_nickname"
    private const val KEY_IS_FIRST_LAUNCH = "is_first_launch"

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_USER_ID, null) != null
    }

    fun saveUserSession(context: Context, userId: String, nickname: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_USER_ID, userId)
            putString(KEY_NICKNAME, nickname)
            putBoolean(KEY_IS_FIRST_LAUNCH, false)
        }
    }

    fun getCurrentUserId(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_USER_ID, null)
    }

    fun getCurrentNickname(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_NICKNAME, null)
    }

    fun clearSession(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            clear()
        }
    }

    // ✅ НОВЫЙ МЕТОД: Проверка, является ли текущий пользователь админом
    suspend fun isAdmin(): Boolean {
        return try {
            val user = AppwriteManager.account.get()
            user.labels.contains("admin")
        } catch (e: Exception) {
            false
        }
    }
}