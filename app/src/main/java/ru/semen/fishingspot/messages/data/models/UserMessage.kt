package ru.semen.fishingspot.messages.data.models

import ru.semen.fishingspot.messages.data.enums.MessageTypeV2

data class UserMessage(
    val id: String = "",                // documentId из Appwrite
    val senderId: String = "",          // Отправитель
    val senderName: String = "",        // Имя отправителя
    val senderAvatarUrl: String = "",   // Аватарка отправителя
    val recipientId: String = "",       // Получатель
    val type: MessageTypeV2 = MessageTypeV2.SYSTEM,
    val anchorId: String = "",          // Ссылка на якорь/комментарий (зависит от типа)
    val isRead: Boolean = false,        // Прочитано
    val createdAt: Long = 0L,
    val contentText: String? = null,    // Текст комментария (для превью)
    val relatedSpotId: String? = null,  // ✅ Прямой ID точки для навигации
    val highlightCommentId: String? = null // ✅ НОВОЕ: Точный ID комментария для подсветки
)