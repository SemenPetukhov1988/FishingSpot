package ru.semen.fishingspot.messages.adapter

import android.graphics.Color
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.navigation.NavOptions
import androidx.navigation.Navigation.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.*
import ru.semen.fishingspot.messages.data.*
import ru.semen.fishingspot.messages.data.enums.AnchorType
import ru.semen.fishingspot.messages.data.enums.MessageTypeV2
import ru.semen.fishingspot.messages.data.enums.ReplyType
import ru.semen.fishingspot.messages.data.models.AnchorReply
import ru.semen.fishingspot.utils.loadUserAvatar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MessagesAdapter(
    private val onSenderClick: ((FeedItem) -> Unit)? = null,
    private val onShowMapClick: ((FeedItem) -> Unit)? = null,
    private val onWishGoodFishingClick: ((String) -> Unit)? = null,
    private val onAcceptFriendClick: ((senderId: String, messageId: String) -> Unit)? = null,
    private val onDeleteMessageClick: ((messageId: String) -> Unit)? = null,
    private val onShowDetailsClick: ((lat: Double, lon: Double, dateMillis: Long?) -> Unit)? = null,
    private val onReplyToGoingFishingClick: ((lat: Double, lon: Double, anchorId: String, senderId: String) -> Unit)? = null,
    private val onRecommendSpotClick: ((anchorId: String) -> Unit)? = null,
    private val onShowRecommendationMapClick: ((lat: Double, lon: Double, senderName: String) -> Unit)? = null
) : ListAdapter<FeedItem, RecyclerView.ViewHolder>(FeedItemDiffCallback()) {

    companion object {
        const val VIEW_TYPE_SIMPLE_MESSAGE = 0
        const val VIEW_TYPE_FRIEND_REQUEST = 1
        const val VIEW_TYPE_ANCHOR_GROUP = 2
        const val VIEW_TYPE_REPLY_NOTIFICATION = 3
        const val VIEW_TYPE_ANCHOR_NOTIFICATION = 4
        const val VIEW_TYPE_GOING_FISHING_ANCHOR = 5
        const val VIEW_TYPE_COMMENT_NOTIFICATION = 6
    }

    fun getItemAt(position: Int): FeedItem? =
        if (position in 0 until itemCount) getItem(position) else null

    override fun getItemViewType(position: Int): Int = when (val item = getItem(position)) {
        is SimpleMessageItem -> when (item.message.type) {
            MessageTypeV2.NEW_FRIEND -> VIEW_TYPE_FRIEND_REQUEST
            MessageTypeV2.COMMENT_ON_SPOT,
            MessageTypeV2.REPLY_TO_COMMENT -> VIEW_TYPE_COMMENT_NOTIFICATION
            else -> VIEW_TYPE_SIMPLE_MESSAGE
        }
        is AnchorGroupItem -> VIEW_TYPE_ANCHOR_GROUP
        is GoingFishingAnchorItem -> VIEW_TYPE_GOING_FISHING_ANCHOR
        is AnchorNotificationItem -> VIEW_TYPE_ANCHOR_NOTIFICATION
        is AnchorReplyNotificationItem -> VIEW_TYPE_REPLY_NOTIFICATION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        VIEW_TYPE_SIMPLE_MESSAGE -> SimpleMsgViewHolder(ItemMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_FRIEND_REQUEST -> FriendRequestViewHolder(ItemFriendRequestBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_ANCHOR_GROUP -> AnchorGroupViewHolder(ItemAnchorSignalBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_GOING_FISHING_ANCHOR -> GoingFishingAnchorViewHolder(ItemGoingFishingAnchorBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_ANCHOR_NOTIFICATION -> IncomingSignalViewHolder(ItemOnFishingSignalBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_REPLY_NOTIFICATION -> ReplyNotifViewHolder(ItemMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_COMMENT_NOTIFICATION -> CommentNotifViewHolder(
            ItemCommentNotificationBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )
        else -> throw IllegalArgumentException("Unknown view type: $viewType")
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is SimpleMsgViewHolder -> holder.bind(item as SimpleMessageItem)
            is FriendRequestViewHolder -> holder.bind(item as SimpleMessageItem)
            is AnchorGroupViewHolder -> holder.bind(item as AnchorGroupItem)
            is GoingFishingAnchorViewHolder -> holder.bind(item as GoingFishingAnchorItem)
            is IncomingSignalViewHolder -> holder.bind(item as AnchorNotificationItem)
            is ReplyNotifViewHolder -> holder.bind(item as AnchorReplyNotificationItem)
            is CommentNotifViewHolder -> holder.bind(item as SimpleMessageItem)
        }
    }

    // 1. Simple message
    inner class SimpleMsgViewHolder(private val binding: ItemMessageBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message
            binding.ivMessageIcon.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            when (msg.type.value) {
                "FRIEND_ACCEPTED" -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = "принял(а) заявку в друзья! 🤝"
                }
                else -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = msg.type.value.replace("_", " ").lowercase()
                }
            }

            binding.tvMessageTime.text = getTimeAgo(msg.createdAt)
            binding.viewUnreadIndicator.visibility = if (msg.isRead) View.GONE else View.VISIBLE
            binding.root.setOnClickListener { onSenderClick?.invoke(item) }
        }
    }

    // 2. Friend request
    inner class FriendRequestViewHolder(private val binding: ItemFriendRequestBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message
            binding.ivFriendReqAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)
            binding.tvFriendReqAuthorName.text = msg.senderName.ifEmpty { "Рыбак" }
            binding.tvFriendReqTime.text = getTimeAgo(msg.createdAt)
            binding.btnAcceptFriend.setOnClickListener { onAcceptFriendClick?.invoke(msg.senderId, msg.id) }
            binding.btnDeclineFriend.setOnClickListener { onDeleteMessageClick?.invoke(msg.id) }
        }
    }

    // 3. Мой якорь
    inner class AnchorGroupViewHolder(private val binding: ItemAnchorSignalBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AnchorGroupItem) {
            val anchor = item.anchor
            binding.tvAnchorText.text = anchor.contentText.ifEmpty { "Без описания" }
            binding.tvAnchorTime.text = getTimeAgo(anchor.createdAt)

            when (anchor.type) {
                AnchorType.ON_FISHING -> {
                    binding.ivAnchorIcon.setImageResource(android.R.drawable.ic_menu_compass)
                    binding.ivAnchorIcon.setColorFilter(Color.parseColor("#2688EB"))
                }
                AnchorType.REQUEST_SPOT -> {
                    binding.ivAnchorIcon.setImageResource(android.R.drawable.ic_menu_myplaces)
                    binding.ivAnchorIcon.setColorFilter(Color.parseColor("#2688EB"))
                }
                else -> {
                    binding.ivAnchorIcon.setImageResource(android.R.drawable.ic_menu_compass)
                    binding.ivAnchorIcon.setColorFilter(Color.parseColor("#2688EB"))
                }
            }

            binding.containerReplies.removeAllViews()
            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            item.replies.forEach { reply ->
                binding.containerReplies.addView(createReplyView(reply, binding.containerReplies))
            }

            binding.root.setOnClickListener { onSenderClick?.invoke(item) }
        }
    }

    // 4. Мой якорь (GOING_FISHING)
    inner class GoingFishingAnchorViewHolder(private val binding: ItemGoingFishingAnchorBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: GoingFishingAnchorItem) {
            val anchor = item.anchor
            binding.tvAnchorTitle.text = anchor.contentText.ifEmpty { "Без описания" }

            binding.ivAnchorIcon.setImageResource(android.R.drawable.ic_menu_today)
            binding.ivAnchorIcon.setColorFilter(Color.parseColor("#2688EB"))

            binding.containerReplies.removeAllViews()
            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            item.replies.forEach { reply ->
                binding.containerReplies.addView(createReplyView(reply, binding.containerReplies))
            }

            binding.tvRepliesCount.text = "${item.replies.size} ответ(ов)"
            binding.tvRepliesCount.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE

            binding.btnShowDetails.setOnClickListener {
                onShowDetailsClick?.invoke(anchor.lat, anchor.lon, anchor.plannedDate)
            }

            binding.root.setOnClickListener { onSenderClick?.invoke(item) }
        }
    }

    // 5. Чужой якорь
    inner class IncomingSignalViewHolder(private val binding: ItemOnFishingSignalBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AnchorNotificationItem) {
            val msg = item.message
            val anchor = item.anchor
            binding.tvTime.text = getTimeAgo(msg.createdAt)
            binding.btnShowOnMap.visibility = View.GONE
            binding.btnWishGoodFishing.visibility = View.GONE

            binding.ivSenderAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            when (anchor.type) {
                AnchorType.ON_FISHING -> {
                    binding.tvSenderName.text = "${msg.senderName} сейчас на рыбалке! 🎣"
                    binding.btnShowOnMap.visibility = View.VISIBLE
                    binding.btnShowOnMap.setOnClickListener { onShowMapClick?.invoke(item) }
                    binding.btnWishGoodFishing.visibility = View.VISIBLE
                    binding.btnWishGoodFishing.text = "Хорошей рыбалки!"
                    binding.btnWishGoodFishing.setOnClickListener { onWishGoodFishingClick?.invoke(msg.anchorId) }
                }
                AnchorType.GOING_FISHING -> {
                    binding.tvSenderName.text = "${msg.senderName} спрашивает: стоит ли туда ехать на рыбалку? 🎣"
                    binding.btnShowOnMap.visibility = View.GONE
                    binding.btnWishGoodFishing.visibility = View.VISIBLE
                    binding.btnWishGoodFishing.text = "Посмотреть на карте и ответить"
                    binding.btnWishGoodFishing.setOnClickListener {
                        onReplyToGoingFishingClick?.invoke(anchor.lat, anchor.lon, msg.anchorId, msg.senderId)
                    }
                }
                AnchorType.REQUEST_SPOT -> {
                    binding.tvSenderName.text = "${msg.senderName} просит дать точку для рыбалки 🎣"
                    binding.btnShowOnMap.visibility = View.GONE
                    binding.btnWishGoodFishing.visibility = View.VISIBLE
                    binding.btnWishGoodFishing.text = "Отправить рекомендацию"
                    binding.btnWishGoodFishing.setOnClickListener { onRecommendSpotClick?.invoke(msg.anchorId) }
                }
            }

            binding.root.setOnClickListener { onSenderClick?.invoke(item) }
        }
    }

    // 6. Уведомление об ответе на якорь
    inner class ReplyNotifViewHolder(private val binding: ItemMessageBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AnchorReplyNotificationItem) {
            val notif = item.notification
            binding.ivMessageIcon.loadUserAvatar(notif.senderAvatarUrl, notif.senderId)

            binding.tvSenderName.text = "${notif.senderName} ответил на твой якорь 💬"
            binding.tvMessageAction.text = "Посмотреть ответ"
            binding.tvMessageTime.text = getTimeAgo(notif.createdAt)
            binding.viewUnreadIndicator.visibility = if (notif.isRead) View.GONE else View.VISIBLE
            binding.root.setOnClickListener { onSenderClick?.invoke(item) }
        }
    }

    // ✅ 7. НОВЫЙ VIEWHOLDER ДЛЯ УВЕДОМЛЕНИЙ О КОММЕНТАРИЯХ С ИСПРАВЛЕННОЙ ПОДСВЕТКОЙ
    inner class CommentNotifViewHolder(private val binding: ItemCommentNotificationBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message

            // 1. Загружаем аватарку автора комментария
            binding.ivCommentAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            // 2. Формируем единый заголовок: "Имя + Действие"
            val actionText = when (msg.type) {
                MessageTypeV2.COMMENT_ON_SPOT -> "прокомментировал(а) вашу точку"
                MessageTypeV2.REPLY_TO_COMMENT -> "ответил(а) на ваш комментарий"
                else -> ""
            }
            binding.tvCommentHeader.text = "${msg.senderName.ifEmpty { "Рыбак" }} $actionText"

            // 3. Время
            binding.tvCommentTime.text = getTimeAgo(msg.createdAt)

            // 4. Превью текста комментария
            if (!msg.contentText.isNullOrEmpty()) {
                binding.tvCommentPreview.text = "«${msg.contentText}»"
                binding.tvCommentPreview.visibility = View.VISIBLE
            } else {
                binding.tvCommentPreview.visibility = View.GONE
            }

            // 5. ✅ РЕАЛЬНАЯ ЛОГИКА КЛИКА И ПЕРЕХОДА
            binding.root.setOnClickListener {
                val spotId = msg.relatedSpotId

                if (!spotId.isNullOrBlank()) {
                    try {
                        val navController = findNavController(binding.root)

                        // ✅ ИСПОЛЬЗУЕМ НОВОЕ ПОЛЕ highlightCommentId ВМЕСТО anchorId
                        val highlightCommentId = msg.highlightCommentId

                        val bundle = Bundle().apply {
                            putString("document_id", spotId)
                            putInt("source_tab", R.id.mainTabsFragment)
                            highlightCommentId?.let {
                                putString("highlight_comment_id", it)
                            }
                        }

                        navController.navigate(
                            R.id.spotDetailsFragment,
                            bundle,
                            NavOptions.Builder()
                                .setPopUpTo(R.id.mainTabsFragment, inclusive = false)
                                .build()
                        )

                        Log.d("COMMENT_NOTIF", "✅ Переход к точке $spotId (подсветка: $highlightCommentId)")
                    } catch (e: Exception) {
                        Log.e("COMMENT_NOTIF", "❌ Ошибка навигации: ${e.message}", e)
                        Toast.makeText(binding.root.context, "Не удалось открыть точку", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Log.w("COMMENT_NOTIF", "⚠️ relatedSpotId пустой для уведомления ${msg.id}")
                }
            }
        }
    }

    // ============================================================================================
    // Helpers
    // ============================================================================================

    private fun createReplyView(reply: AnchorReply, parent: ViewGroup): View {
        return if (reply.type == ReplyType.SPOT_REC) {
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_spot_recommendation_reply, parent, false).apply {

                    findViewById<ImageView>(R.id.ivRecAvatar)
                        .loadUserAvatar(reply.senderAvatarUrl, reply.senderId)

                    val recTextView = findViewById<TextView>(R.id.tvRecText)
                    val fullText = "${reply.senderName}: ${reply.replyText}"
                    val spannable = SpannableString(fullText)
                    spannable.setSpan(
                        ForegroundColorSpan(Color.parseColor("#0288D1")),
                        0,
                        reply.senderName.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    recTextView.text = spannable

                    findViewById<TextView>(R.id.btnShowRecMap).setOnClickListener {
                        onShowRecommendationMapClick?.invoke(reply.recSpotLat, reply.recSpotLon, reply.senderName)
                    }
                }
        } else {
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_reply_signal, parent, false).apply {
                    val tvText = findViewById<TextView>(R.id.tvReplyText)
                    val tvTime = findViewById<TextView>(R.id.tvReplyTime)

                    findViewById<ImageView>(R.id.ivReplyAvatar)
                        .loadUserAvatar(reply.senderAvatarUrl, reply.senderId)

                    tvText.text = when (reply.type) {
                        ReplyType.WISH -> "${reply.senderName} пожелал хорошей рыбалки! 🎣"
                        ReplyType.ADVICE -> "${reply.senderName}: \"${reply.replyText}\""
                        else -> "${reply.senderName}: ${reply.replyText}"
                    }
                    tvTime.text = getTimeAgo(reply.createdAt)
                }
        }
    }

    class FeedItemDiffCallback : DiffUtil.ItemCallback<FeedItem>() {
        override fun areItemsTheSame(oldItem: FeedItem, newItem: FeedItem): Boolean =
            getItemId(oldItem) == getItemId(newItem)
        override fun areContentsTheSame(oldItem: FeedItem, newItem: FeedItem): Boolean =
            oldItem == newItem
        private fun getItemId(item: FeedItem): String? = when (item) {
            is SimpleMessageItem -> item.message.id
            is AnchorGroupItem -> item.anchor.id
            is GoingFishingAnchorItem -> item.anchor.id
            is AnchorNotificationItem -> item.message.id
            is AnchorReplyNotificationItem -> item.notification.id
        }
    }

    private fun getTimeAgo(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        return when {
            diff < TimeUnit.MINUTES.toMillis(1) -> "только что"
            diff < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(diff)} мин назад"
            diff < TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(diff)} ч назад"
            diff < TimeUnit.DAYS.toMillis(2) -> "вчера"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
        }
    }
}