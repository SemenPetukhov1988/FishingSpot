package ru.semen.fishingspot.messages.data.enums

/**
 * Типы якорей (событий) в коллекции anchors_v2
 */
enum class AnchorType(val value: String) {
    ON_FISHING("on_fishing"),       // Сейчас на рыбалке
    GOING_FISHING("going_fishing"), // Планирую поездку
    REQUEST_SPOT("request_spot"),   // Прошу порекомендовать место
    JOINT_TRIP("joint_trip");       // ✅ Совместный выезд

    companion object {
        fun fromString(value: String): AnchorType {
            return entries.find { it.value == value } ?: REQUEST_SPOT
        }
    }
}

/**
 * Типы ответов на якоря в коллекции anchor_replies_v2
 */
enum class ReplyType(val value: String) {
    WISH("WISH"),           // Пожелание / отказ («Не смогу приехать»)
    ADVICE("ADVICE"),       // Совет текстом / ответ на вопрос
    SPOT_REC("SPOT_REC"),   // Рекомендация точки (с координатами)
    JOIN("JOIN"),           // Друг принял приглашение («Я приеду» / «Я с тобой»)
    TAKE("TAKE"),           // ✅ Готов взять («Готов взять попутчика»)
    QUESTION("QUESTION");   // ✅ НОВЫЙ: уточняющий вопрос (тред)

    companion object {
        fun fromString(value: String): ReplyType {
            return entries.find { it.value == value } ?: WISH
        }
    }
}

/**
 * Типы личных уведомлений в коллекции user_messages_v2
 */
enum class MessageTypeV2(val value: String) {
    NEW_FRIEND("NEW_FRIEND"),
    FRIEND_ACCEPTED("FRIEND_ACCEPTED"),
    ANCHOR_ON_FISHING("ANCHOR_ON_FISHING"),
    ANCHOR_GOING_FISHING("ANCHOR_GOING_FISHING"),
    ANCHOR_JOINT_TRIP("ANCHOR_JOINT_TRIP"),
    SPOT_REQUEST("SPOT_REQUEST"),
    ANCHOR_REPLY("ANCHOR_REPLY"),
    REPLY_TO_ANCHOR_REPLY("REPLY_TO_ANCHOR_REPLY"),   // ✅ НОВЫЙ: ответ на ответ/вопрос (тред)
    SYSTEM("SYSTEM"),

    // ✅ ТИПЫ ДЛЯ КОММЕНТАРИЕВ
    COMMENT_ON_SPOT("COMMENT_ON_SPOT"),
    REPLY_TO_COMMENT("REPLY_TO_COMMENT"),

    // ✅ НОВЫЕ ТИПЫ ДЛЯ МОДЕРАЦИИ ТОЧЕК
    SPOT_APPROVED("SPOT_APPROVED"),
    SPOT_REJECTED("SPOT_REJECTED"),

    // ✅ НОВЫЙ ТИП: Точка создана для друзей
    SPOT_FRIEND_CREATED("SPOT_FRIEND_CREATED"),
    SPOT_BECAME_PUBLIC("SPOT_BECAME_PUBLIC"),

    // ✅ НОВЫЙ ТИП: Локальный черновик точки (не хранится на сервере)
    DRAFT_SPOT("DRAFT_SPOT");

    companion object {
        fun fromString(value: String): MessageTypeV2 {
            return entries.find { it.value == value } ?: SYSTEM
        }
    }
}