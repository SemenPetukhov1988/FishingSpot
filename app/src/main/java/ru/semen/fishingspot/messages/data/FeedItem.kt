package ru.semen.fishingspot.messages.data

import ru.semen.fishingspot.messages.data.models.Anchor
import ru.semen.fishingspot.messages.data.models.AnchorReply
import ru.semen.fishingspot.messages.data.models.UserMessage

sealed interface FeedItem {
    val timestamp: Long
}

data class SimpleMessageItem(
    val message: UserMessage
) : FeedItem {
    override val timestamp: Long = message.createdAt
}

data class AnchorGroupItem(
    val anchor: Anchor,
    val replies: List<AnchorReply> = emptyList(),
    // ✅ Сортируем по свежести: либо время создания якоря, либо время последнего ответа
    override val timestamp: Long = maxOf(anchor.createdAt, replies.maxOfOrNull { it.createdAt } ?: 0L)
) : FeedItem

data class GoingFishingAnchorItem(
    val anchor: Anchor,
    val replies: List<AnchorReply> = emptyList(),
    // ✅ То же самое для GOING_FISHING
    override val timestamp: Long = maxOf(anchor.createdAt, replies.maxOfOrNull { it.createdAt } ?: 0L)
) : FeedItem

data class AnchorNotificationItem(
    val message: UserMessage,
    val anchor: Anchor,
    val replies: List<AnchorReply> = emptyList()   // ✅ НОВЫЙ: тред (ответы под сообщением)
) : FeedItem {
    override val timestamp: Long = message.createdAt
}

data class AnchorReplyNotificationItem(
    val notification: UserMessage,
    val reply: AnchorReply? = null
) : FeedItem {
    override val timestamp: Long = notification.createdAt
}

data class JointTripAnchorItem(
    val anchor: Anchor,
    val replies: List<AnchorReply> = emptyList(),
    override val timestamp: Long = maxOf(anchor.createdAt, replies.maxOfOrNull { it.createdAt } ?: 0L)
) : FeedItem