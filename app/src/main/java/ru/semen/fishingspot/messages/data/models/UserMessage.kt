package ru.semen.fishingspot.messages.data.models

import ru.semen.fishingspot.messages.data.enums.MessageTypeV2

data class UserMessage(
    val id: String = "",                // documentId из Appwrite
    val senderId: String = "",          // Отправитель
    val senderName: String = "",        // Имя отправителя
    val senderAvatarUrl: String = "",   // ✅ Аватарка отправителя
    val recipientId: String = "",       // Получатель
    val type: MessageTypeV2 = MessageTypeV2.SYSTEM,
    val anchorId: String = "",          // Ссылка на якорь (если тип ANCHOR_*)
    val isRead: Boolean = false,        // Прочитано (nullable логика на стороне клиента)
    val createdAt: Long = 0L,
    val contentText: String? = null )