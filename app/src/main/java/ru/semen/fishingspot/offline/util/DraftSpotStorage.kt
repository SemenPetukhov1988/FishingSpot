package ru.semen.fishingspot.offline.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import ru.semen.fishingspot.offline.data.DraftSpot
import java.io.File
import java.util.UUID

/**
 * Локальное хранилище черновиков точек.
 *
 * - JSON-файл: filesDir/drafts.json (список DraftSpot)
 * - Фото: filesDir/drafts/<draftId>.jpg
 *
 * Использует Gson (уже подключён в проекте).
 */
object DraftSpotStorage {

    private const val TAG = "DRAFT_STORAGE"
    private const val DRAFTS_FILE_NAME = "drafts.json"
    private const val DRAFTS_DIR_NAME = "drafts"

    private val gson = Gson()

    // ---------- Публичные методы ----------

    /**
     * Сохраняет черновик.
     * Если у черновика пустой id — генерирует UUID.
     * Если передан photoUri — копирует фото в filesDir/drafts/<id>.jpg
     * и сохраняет путь в photoLocalPath.
     *
     * Возвращает сохранённый DraftSpot (с заполненным id и photoLocalPath).
     */
    fun save(context: Context, draft: DraftSpot, photoUri: Uri? = null): DraftSpot {
        val appContext = context.applicationContext
        val id = draft.id.ifEmpty { UUID.randomUUID().toString() }

        // 1. Копируем фото (если есть)
        var photoLocalPath = draft.photoLocalPath
        if (photoUri != null) {
            photoLocalPath = copyPhotoToDraftsDir(appContext, id, photoUri)
        }

        val toSave = draft.copy(
            id = id,
            photoLocalPath = photoLocalPath
        )

        // 2. Читаем текущий список, заменяем/добавляем, пишем обратно
        val all = getAll(context).toMutableList()
        val existingIndex = all.indexOfFirst { it.id == toSave.id }
        if (existingIndex >= 0) {
            all[existingIndex] = toSave
        } else {
            all.add(toSave)
        }
        writeAll(appContext, all)

        Log.d(TAG, "💾 Черновик сохранён: id=${toSave.id}, name=${toSave.name}, photo=$photoLocalPath")
        return toSave
    }

    /**
     * Возвращает все черновики (от новых к старым).
     */
    fun getAll(context: Context): List<DraftSpot> {
        val file = File(context.applicationContext.filesDir, DRAFTS_FILE_NAME)
        if (!file.exists()) return emptyList()

        return try {
            val json = file.readText()
            if (json.isBlank()) return emptyList()
            val type = object : TypeToken<List<DraftSpot>>() {}.type
            val list: List<DraftSpot> = gson.fromJson(json, type) ?: emptyList()
            list.sortedByDescending { it.createdAt }
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка чтения черновиков: ${e.message}", e)
            emptyList()
        }
    }

    /**
     * Есть ли хотя бы один черновик.
     */
    fun hasDrafts(context: Context): Boolean = getAll(context).isNotEmpty()

    /**
     * Помечает черновик как прочитанный (isRead = true).
     */
    fun markAsRead(context: Context, draftId: String) {
        val appContext = context.applicationContext
        val all = getAll(appContext).toMutableList()
        val idx = all.indexOfFirst { it.id == draftId }
        if (idx >= 0) {
            all[idx] = all[idx].copy(isRead = true)
            writeAll(appContext, all)
            Log.d(TAG, "👁️ Черновик помечен прочитанным: id=$draftId")
        }
    }

    /**
     * Удаляет черновик по id (запись в JSON + файл фото).
     */
    fun delete(context: Context, draftId: String) {
        val appContext = context.applicationContext
        val all = getAll(appContext).toMutableList()
        val removed = all.firstOrNull { it.id == draftId }
        all.removeAll { it.id == draftId }
        writeAll(appContext, all)

        // Удаляем фото
        removed?.photoLocalPath?.let { path ->
            try {
                val f = File(path)
                if (f.exists()) f.delete()
            } catch (e: Exception) {
                Log.w(TAG, "⚠️ Не удалось удалить фото черновика: ${e.message}")
            }
        }
        Log.d(TAG, "🗑️ Черновик удалён: id=$draftId")
    }

    /**
     * Возвращает один черновик по id (или null).
     */
    fun getById(context: Context, draftId: String): DraftSpot? =
        getAll(context).firstOrNull { it.id == draftId }

    // ---------- Внутренние методы ----------

    private fun writeAll(context: Context, drafts: List<DraftSpot>) {
        try {
            val file = File(context.filesDir, DRAFTS_FILE_NAME)
            file.writeText(gson.toJson(drafts))
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка записи черновиков: ${e.message}", e)
        }
    }

    /**
     * Копирует фото из photoUri в filesDir/drafts/<draftId>.jpg
     * Возвращает абсолютный путь к скопированному файлу (или null при ошибке).
     */
    private fun copyPhotoToDraftsDir(context: Context, draftId: String, photoUri: Uri): String? {
        return try {
            val dir = File(context.filesDir, DRAFTS_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()

            val destFile = File(dir, "$draftId.jpg")
            context.contentResolver.openInputStream(photoUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            destFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка копирования фото: ${e.message}", e)
            null
        }
    }
}