package ru.semen.fishingspot.messages.data.models

import ru.semen.fishingspot.messages.data.enums.ReplyType

data class AnchorReply(
    val id: String = "",                // documentId из Appwrite
    val anchorId: String = "",          // Ссылка на якорь
    val senderId: String = "",          // Кто ответил
    val senderName: String = "",        // Имя ответившего
    val senderAvatarUrl: String = "",   // ✅ Аватарка ответившего
    val type: ReplyType = ReplyType.WISH,
    val replyText: String = "",         // Текст ответа
    val recSpotLat: Double = 0.0,       // Координаты рекомендованной точки
    val anchorOwnerId: String = "",
    val recSpotLon: Double = 0.0,
    val createdAt: Long = 0L,           // Время ответа (мс)
    val isRead: Boolean = false,        // ✅ Прочитан ли ответ автором якоря
    val contact: String = "",           // ✅ Способ связаться (номер/ник)
    val parentReplyId: String = ""      // ✅ НОВЫЙ: id родительского ответа (для вложенности, "" — корневой)
)