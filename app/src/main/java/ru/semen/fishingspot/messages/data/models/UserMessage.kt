package ru.semen.fishingspot.messages.data.models

import ru.semen.fishingspot.messages.data.enums.MessageTypeV2

data class UserMessage(
    val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderAvatarUrl: String = "",
    val recipientId: String = "",
    val type: MessageTypeV2 = MessageTypeV2.SYSTEM,
    val anchorId: String = "",
    val isRead: Boolean = false,
    val createdAt: Long = 0L,
    val contentText: String? = null,
    val relatedSpotId: String? = null,
    val highlightCommentId: String? = null,
    val relatedSpotTitle: String? = null // ✅ НОВОЕ ПОЛЕ
)