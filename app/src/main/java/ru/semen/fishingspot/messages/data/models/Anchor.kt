package ru.semen.fishingspot.messages.data.models

import ru.semen.fishingspot.messages.data.enums.AnchorType

data class Anchor(
    val id: String = "",                // documentId из Appwrite
    val userId: String = "",            // Автор якоря
    val userName: String = "",          // Имя автора
    val type: AnchorType = AnchorType.REQUEST_SPOT,
    val contentText: String = "",       // Текст события
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val zoom: Double = 15.0,
    val plannedDate: Long = 0L,         // Дата поездки (мс)
    val createdAt: Long = 0L,           // Время создания (мс)
    val isActive: Boolean = true,       // Активен ли якорь
    val receiverMode: String = "",      // ✅ Режим получателя: friend / all_friends / community
    val jointRole: String = ""          // ✅ НОВЫЙ: роль в совместном выезде: take / join
)