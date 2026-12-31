package ru.semen.fishingspot.messages.adapter

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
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
import ru.semen.fishingspot.utils.UserSessionManager
import ru.semen.fishingspot.utils.loadUserAvatar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MessagesAdapter(
    private val onSenderClick: ((FeedItem) -> Unit)? = null,
    private val onShowMapClick: ((FeedItem) -> Unit)? = null,
    private val onWishGoodFishingClick: ((anchorId: String, anchorOwnerId: String) -> Unit)? = null,
    private val onAcceptFriendClick: ((senderId: String, messageId: String) -> Unit)? = null,
    private val onDeleteMessageClick: ((messageId: String) -> Unit)? = null,
    private val onShowDetailsClick: ((lat: Double, lon: Double, dateMillis: Long?) -> Unit)? = null,
    private val onReplyToGoingFishingClick: ((lat: Double, lon: Double, anchorId: String, senderId: String) -> Unit)? = null,
    private val onRecommendSpotClick: ((anchorId: String, anchorOwnerId: String) -> Unit)? = null,
    private val onShowRecommendationMapClick: ((lat: Double, lon: Double, senderName: String) -> Unit)? = null,
    private val onMarkAsRead: ((FeedItem) -> Unit)? = null,
    private val onOpenSpotDetails: ((spotId: String, highlightCommentId: String?) -> Unit)? = null,
    private val onPublishDraft: ((draftId: String) -> Unit)? = null,
    private val onShowDraftOnMap: ((draftId: String) -> Unit)? = null,
    private val onReplyAuthorClick: ((senderId: String) -> Unit)? = null,
    private val onJoinFishingClick: ((anchorId: String, anchorOwnerId: String) -> Unit)? = null,
    private val onJointTripReplyClick: ((anchorId: String, anchorOwnerId: String, replyType: ReplyType) -> Unit)? = null,
    private val onReplyToReplyClick: ((anchorId: String, anchorOwnerId: String, parentReplyId: String, parentSenderName: String) -> Unit)? = null
) : ListAdapter<FeedItem, RecyclerView.ViewHolder>(FeedItemDiffCallback()) {

    companion object {
        const val VIEW_TYPE_SIMPLE_MESSAGE = 0
        const val VIEW_TYPE_FRIEND_REQUEST = 1
        const val VIEW_TYPE_ANCHOR_GROUP = 2
        const val VIEW_TYPE_REPLY_NOTIFICATION = 3
        const val VIEW_TYPE_ANCHOR_NOTIFICATION = 4
        const val VIEW_TYPE_GOING_FISHING_ANCHOR = 5
        const val VIEW_TYPE_COMMENT_NOTIFICATION = 6
        const val VIEW_TYPE_JOINT_TRIP_ANCHOR = 7

        private const val COLOR_ACCENT = "#0288D1"
        private const val COLOR_TEXT = "#222222"
    }

    private val answeredFishingAnchors: MutableSet<String> = mutableSetOf()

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
        is JointTripAnchorItem -> VIEW_TYPE_JOINT_TRIP_ANCHOR
        is AnchorNotificationItem -> VIEW_TYPE_ANCHOR_NOTIFICATION
        is AnchorReplyNotificationItem -> VIEW_TYPE_REPLY_NOTIFICATION
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder = when (viewType) {
        VIEW_TYPE_SIMPLE_MESSAGE -> SimpleMsgViewHolder(ItemMessageBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_FRIEND_REQUEST -> FriendRequestViewHolder(ItemFriendRequestBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_ANCHOR_GROUP -> AnchorGroupViewHolder(ItemAnchorSignalBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_GOING_FISHING_ANCHOR -> GoingFishingAnchorViewHolder(ItemGoingFishingAnchorBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        VIEW_TYPE_JOINT_TRIP_ANCHOR -> JointTripAnchorViewHolder(ItemJointTripAnchorBinding.inflate(LayoutInflater.from(parent.context), parent, false))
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
            is JointTripAnchorViewHolder -> holder.bind(item as JointTripAnchorItem)
            is IncomingSignalViewHolder -> holder.bind(item as AnchorNotificationItem)
            is ReplyNotifViewHolder -> holder.bind(item as AnchorReplyNotificationItem)
            is CommentNotifViewHolder -> holder.bind(item as SimpleMessageItem)
        }
    }

    private fun fadeOutView(view: View) {
        view.animate().alpha(0f).setDuration(300).withEndAction { view.visibility = View.GONE }.start()
    }

    // 1. Simple message
    inner class SimpleMsgViewHolder(private val binding: ItemMessageBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message
            binding.ivMessageIcon.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            binding.btnViewSpotDetails.isVisible = false
            binding.btnDraftOnMap.isVisible = false
            binding.btnMarkAsRead.isVisible = false

            when (msg.type) {
                MessageTypeV2.FRIEND_ACCEPTED -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = "принял(а) заявку в друзья! 🤝"
                }
                MessageTypeV2.SPOT_APPROVED -> {
                    binding.tvSenderName.text = "Модератор"
                    binding.tvMessageAction.text = msg.contentText ?: "Ваша точка прошла модерацию и опубликована на карте! 🎣"

                    if (!msg.isRead) {
                        binding.btnMarkAsRead.isVisible = true
                        binding.btnMarkAsRead.setOnClickListener {
                            fadeOutView(binding.viewUnreadIndicator)
                            onMarkAsRead?.invoke(item)
                            binding.btnMarkAsRead.isVisible = false
                        }
                    }
                }
                MessageTypeV2.SPOT_REJECTED -> {
                    binding.tvSenderName.text = "Модератор"
                    binding.tvMessageAction.text = msg.contentText ?: "Ваша точка отклонена."

                    if (!msg.isRead) {
                        binding.btnMarkAsRead.isVisible = true
                        binding.btnMarkAsRead.setOnClickListener {
                            fadeOutView(binding.viewUnreadIndicator)
                            onMarkAsRead?.invoke(item)
                            binding.btnMarkAsRead.isVisible = false
                        }
                    }
                }
                MessageTypeV2.SPOT_FRIEND_CREATED -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = msg.contentText ?: "Создана новая точка для друзей"

                    val spotId = msg.relatedSpotId
                    if (!spotId.isNullOrBlank()) {
                        binding.btnViewSpotDetails.isVisible = true
                        binding.btnViewSpotDetails.text = "Посмотреть детали"
                        binding.btnViewSpotDetails.setOnClickListener {
                            if (!msg.isRead) {
                                fadeOutView(binding.viewUnreadIndicator)
                                onMarkAsRead?.invoke(item)
                            }
                            onOpenSpotDetails?.invoke(spotId, null)
                        }
                    }
                }
                MessageTypeV2.SPOT_BECAME_PUBLIC -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = msg.contentText ?: "Опубликовал точку на общей карте 🌍"

                    val spotId = msg.relatedSpotId
                    if (!spotId.isNullOrBlank()) {
                        binding.btnViewSpotDetails.isVisible = true
                        binding.btnViewSpotDetails.text = "Посмотреть детали"
                        binding.btnViewSpotDetails.setOnClickListener {
                            if (!msg.isRead) {
                                fadeOutView(binding.viewUnreadIndicator)
                                onMarkAsRead?.invoke(item)
                            }
                            onOpenSpotDetails?.invoke(spotId, null)
                        }
                    }
                }
                MessageTypeV2.DRAFT_SPOT -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Черновик точки" }
                    val draftName = msg.contentText?.takeIf { it.isNotBlank() } ?: "Без названия"
                    binding.tvMessageAction.text = "Черновик точки: «$draftName»"

                    val draftId = msg.relatedSpotId
                    if (!draftId.isNullOrBlank()) {
                        binding.btnViewSpotDetails.isVisible = true
                        binding.btnViewSpotDetails.text = "Опубликовать"
                        binding.btnViewSpotDetails.setOnClickListener {
                            if (!msg.isRead) {
                                fadeOutView(binding.viewUnreadIndicator)
                                onMarkAsRead?.invoke(item)
                            }
                            onPublishDraft?.invoke(draftId)
                        }

                        binding.btnDraftOnMap.isVisible = true
                        binding.btnDraftOnMap.setOnClickListener {
                            if (!msg.isRead) {
                                fadeOutView(binding.viewUnreadIndicator)
                                onMarkAsRead?.invoke(item)
                            }
                            onShowDraftOnMap?.invoke(draftId)
                        }
                    }
                }
                MessageTypeV2.REPLY_TO_ANCHOR_REPLY -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = msg.contentText ?: "ответил на ваш ответ"
                }
                else -> {
                    binding.tvSenderName.text = msg.senderName.ifEmpty { "Рыбак" }
                    binding.tvMessageAction.text = msg.type.value.replace("_", " ").lowercase()
                }
            }

            binding.tvMessageTime.text = getTimeAgo(msg.createdAt)

            binding.viewUnreadIndicator.apply {
                alpha = 1f
                visibility = if (msg.isRead) View.GONE else View.VISIBLE
            }

            binding.root.setOnClickListener {
                if (!msg.isRead) {
                    fadeOutView(binding.viewUnreadIndicator)
                    onMarkAsRead?.invoke(item)
                }
                if (msg.type != MessageTypeV2.DRAFT_SPOT) {
                    onSenderClick?.invoke(item)
                }
            }
        }
    }

    // 2. Friend request
    inner class FriendRequestViewHolder(private val binding: ItemFriendRequestBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message
            binding.ivFriendReqAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)
            binding.tvFriendReqAuthorName.text = msg.senderName.ifEmpty { "Рыбак" }
            binding.tvFriendReqTime.text = getTimeAgo(msg.createdAt)
            binding.btnAcceptFriend.setOnClickListener {
                onAcceptFriendClick?.invoke(msg.senderId, msg.id)
            }
            binding.btnDeclineFriend.setOnClickListener { onDeleteMessageClick?.invoke(msg.id) }
        }
    }

    // 3. Мой якорь
    inner class AnchorGroupViewHolder(private val binding: ItemAnchorSignalBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AnchorGroupItem) {
            val anchor = item.anchor

            when (anchor.type) {
                AnchorType.ON_FISHING -> {
                    binding.tvAnchorType.visibility = View.VISIBLE
                    binding.tvAnchorType.text = "Приглашение на рыбалку"
                    binding.tvAnchorText.visibility = View.GONE

                    val extra = anchor.contentText?.trim().orEmpty()
                    if (extra.isNotEmpty()) {
                        binding.tvAnchorMessage.visibility = View.VISIBLE
                        binding.tvAnchorMessage.text = "💬 «$extra»"
                    } else {
                        binding.tvAnchorMessage.visibility = View.GONE
                    }

                    binding.ivAnchorIcon.setImageResource(R.drawable._20cc2113790b39148d11ad4e406f375)
                    binding.ivAnchorIcon.clearColorFilter()
                }
                AnchorType.REQUEST_SPOT -> {
                    binding.tvAnchorType.visibility = View.VISIBLE
                    binding.tvAnchorType.text = "Запрос места для рыбалки"
                    binding.tvAnchorText.visibility = View.GONE

                    val extra = anchor.contentText?.trim().orEmpty()
                    if (extra.isNotEmpty()) {
                        binding.tvAnchorMessage.visibility = View.VISIBLE
                        binding.tvAnchorMessage.text = "💬 «$extra»"
                    } else {
                        binding.tvAnchorMessage.visibility = View.GONE
                    }

                    binding.ivAnchorIcon.setImageResource(R.drawable._ef67f658e193449e07defb140414f9f)
                    binding.ivAnchorIcon.clearColorFilter()
                }
                else -> {
                    binding.tvAnchorType.visibility = View.GONE
                    binding.tvAnchorMessage.visibility = View.GONE
                    binding.tvAnchorText.visibility = View.VISIBLE
                    binding.tvAnchorText.text = anchor.contentText.ifEmpty { "Без описания" }
                }
            }

            binding.tvAnchorTime.text = getTimeAgo(anchor.createdAt)

            binding.ivInfo.setOnClickListener {
                onShowDetailsClick?.invoke(anchor.lat, anchor.lon, anchor.plannedDate)
            }

            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            populateReplies(binding.containerReplies, item.replies)

            binding.root.setOnClickListener(null)
            binding.root.isClickable = false
        }
    }

    // 4. Мой якорь (GOING_FISHING)
    inner class GoingFishingAnchorViewHolder(private val binding: ItemGoingFishingAnchorBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: GoingFishingAnchorItem) {
            val anchor = item.anchor

            binding.tvAnchorType.visibility = View.VISIBLE
            binding.tvAnchorType.text = "Запрос информации о месте"

            binding.tvAnchorText.visibility = View.GONE

            val extra = anchor.contentText?.trim().orEmpty()
            if (extra.isNotEmpty()) {
                binding.tvAnchorMessage.visibility = View.VISIBLE
                binding.tvAnchorMessage.text = "💬 «$extra»"
            } else {
                binding.tvAnchorMessage.visibility = View.GONE
            }

            binding.ivAnchorIcon.setImageResource(R.drawable.a19ffde66e841bc056c05a05d0f5bd63)
            binding.ivAnchorIcon.clearColorFilter()

            binding.tvAnchorTime.text = getTimeAgo(anchor.createdAt)

            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            populateReplies(binding.containerReplies, item.replies)

            binding.ivInfo.setOnClickListener {
                onShowDetailsClick?.invoke(anchor.lat, anchor.lon, anchor.plannedDate)
            }

            binding.root.setOnClickListener(null)
            binding.root.isClickable = false
        }
    }

    // 4.1. Мой якорь (JOINT_TRIP)
    inner class JointTripAnchorViewHolder(private val binding: ItemJointTripAnchorBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: JointTripAnchorItem) {
            val anchor = item.anchor

            binding.tvAnchorType.visibility = View.VISIBLE
            binding.tvAnchorType.text = "Совместный выезд"

            binding.tvJointRole.visibility = View.VISIBLE
            binding.tvJointRole.text = when (anchor.jointRole) {
                "take" -> "Возьму попутчика"
                "join" -> "Хочу быть попутчиком"
                else -> ""
            }

            val extra = anchor.contentText?.trim().orEmpty()
            if (extra.isNotEmpty()) {
                binding.tvAnchorMessage.visibility = View.VISIBLE
                binding.tvAnchorMessage.text = "💬 «$extra»"
            } else {
                binding.tvAnchorMessage.visibility = View.GONE
            }

            binding.ivAnchorIcon.setImageResource(R.drawable.trirfinal)
            binding.ivAnchorIcon.clearColorFilter()

            binding.tvAnchorTime.text = getTimeAgo(anchor.createdAt)

            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            populateReplies(binding.containerReplies, item.replies)

            binding.ivInfo.setOnClickListener {
                onShowDetailsClick?.invoke(anchor.lat, anchor.lon, anchor.plannedDate)
            }

            binding.root.setOnClickListener(null)
            binding.root.isClickable = false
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
            binding.btnDeclineFishing.visibility = View.GONE
            binding.tvReplyAction.visibility = View.GONE

            binding.ivSenderAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            binding.viewUnreadIndicator.apply {
                alpha = 1f
                visibility = if (msg.isRead) View.GONE else View.VISIBLE
            }

            binding.ivInfo.setOnClickListener {
                onShowDetailsClick?.invoke(anchor.lat, anchor.lon, anchor.plannedDate)
            }

            val hasThread = item.replies.isNotEmpty()

            when (anchor.type) {
                AnchorType.ON_FISHING -> {
                    val inviteText = "${msg.senderName} сейчас на рыбалке, приглашает приехать"
                    val extra = anchor.contentText?.trim().orEmpty()
                    binding.tvSenderName.text = inviteText

                    if (extra.isNotEmpty()) {
                        binding.tvMessageText.visibility = View.VISIBLE
                        binding.tvMessageText.text = "💬 «$extra»"
                    } else {
                        binding.tvMessageText.visibility = View.GONE
                    }

                    if (!hasThread) {
                        binding.btnShowOnMap.visibility = View.VISIBLE
                        binding.btnShowOnMap.text = "Своё сообщение"
                        binding.btnShowOnMap.setOnClickListener {
                            if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                            onReplyToReplyClick?.invoke(msg.anchorId, anchor.userId, "", "")
                        }

                        binding.btnDeclineFishing.visibility = View.VISIBLE
                        binding.btnDeclineFishing.text = "Не смогу"
                        binding.btnDeclineFishing.setOnClickListener {
                            if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                            handleFishingReply(binding, msg.anchorId, anchor.userId) {
                                onWishGoodFishingClick?.invoke(msg.anchorId, anchor.userId)
                            }
                        }

                        binding.btnWishGoodFishing.visibility = View.VISIBLE
                        binding.btnWishGoodFishing.text = "Приеду"
                        binding.btnWishGoodFishing.setOnClickListener {
                            if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                            handleFishingReply(binding, msg.anchorId, anchor.userId) {
                                onJoinFishingClick?.invoke(msg.anchorId, anchor.userId)
                            }
                        }
                    }
                }
                AnchorType.GOING_FISHING -> {
                    val dateStr = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
                        .format(Date(anchor.plannedDate)) + " года"
                    binding.tvSenderName.text = "${msg.senderName} собирается на рыбалку $dateStr — нужна актуальная информация о месте"

                    val extra = anchor.contentText?.trim().orEmpty()
                    if (extra.isNotEmpty()) {
                        binding.tvMessageText.visibility = View.VISIBLE
                        binding.tvMessageText.text = "💬 «$extra»"
                    } else {
                        binding.tvMessageText.visibility = View.GONE
                    }

                    if (!hasThread) {
                        binding.btnShowOnMap.visibility = View.GONE
                        binding.btnWishGoodFishing.visibility = View.VISIBLE
                        binding.btnWishGoodFishing.text = "Посмотреть на карте и ответить"
                        binding.btnWishGoodFishing.setOnClickListener {
                            if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                            onReplyToGoingFishingClick?.invoke(anchor.lat, anchor.lon, msg.anchorId, msg.senderId)
                        }
                    }
                }
                AnchorType.REQUEST_SPOT -> {
                    binding.tvSenderName.text = "${msg.senderName} ищет место для рыбалки — нужна рекомендация"

                    val extra = anchor.contentText?.trim().orEmpty()
                    if (extra.isNotEmpty()) {
                        binding.tvMessageText.visibility = View.VISIBLE
                        binding.tvMessageText.text = "💬 «$extra»"
                    } else {
                        binding.tvMessageText.visibility = View.GONE
                    }

                    if (!hasThread) {
                        binding.btnShowOnMap.visibility = View.GONE
                        binding.btnWishGoodFishing.visibility = View.VISIBLE
                        binding.btnWishGoodFishing.text = "Отправить рекомендацию"
                        binding.btnWishGoodFishing.setOnClickListener {
                            if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                            onRecommendSpotClick?.invoke(msg.anchorId, anchor.userId)
                        }
                    }
                }
                AnchorType.JOINT_TRIP -> {
                    val roleText = when (anchor.jointRole) {
                        "take" -> "готов взять попутчика"
                        "join" -> "ищет попутчика"
                        else -> "совместный выезд"
                    }
                    val dateStr = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
                        .format(Date(anchor.plannedDate)) + " года"
                    binding.tvSenderName.text = "${msg.senderName} $roleText на рыбалку $dateStr"

                    val extra = anchor.contentText?.trim().orEmpty()
                    val contactLine = msg.contentText?.trim().orEmpty()
                    if (extra.isNotEmpty() || contactLine.isNotEmpty()) {
                        binding.tvMessageText.visibility = View.VISIBLE
                        binding.tvMessageText.text = buildString {
                            if (extra.isNotEmpty()) append("💬 «$extra»")
                            if (extra.isNotEmpty() && contactLine.isNotEmpty()) append("\n\n")
                            if (contactLine.isNotEmpty()) append(contactLine)
                        }
                    } else {
                        binding.tvMessageText.visibility = View.GONE
                    }

                    if (!hasThread) {
                        binding.btnShowOnMap.visibility = View.GONE
                        binding.btnDeclineFishing.visibility = View.GONE
                        binding.btnWishGoodFishing.visibility = View.VISIBLE

                        if (anchor.jointRole == "take") {
                            binding.btnWishGoodFishing.text = "Я с тобой"
                            binding.btnWishGoodFishing.setOnClickListener {
                                if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                                onJointTripReplyClick?.invoke(msg.anchorId, anchor.userId, ReplyType.JOIN)
                            }
                        } else {
                            binding.btnWishGoodFishing.text = "Готов взять"
                            binding.btnWishGoodFishing.setOnClickListener {
                                if (!msg.isRead) { fadeOutView(binding.viewUnreadIndicator); onMarkAsRead?.invoke(item) }
                                onJointTripReplyClick?.invoke(msg.anchorId, anchor.userId, ReplyType.TAKE)
                            }
                        }
                    }
                }
            }

            binding.containerReplies.visibility = if (item.replies.isEmpty()) View.GONE else View.VISIBLE
            populateReplies(binding.containerReplies, item.replies)

            binding.root.setOnClickListener {
                onSenderClick?.invoke(item)
            }
        }

        private fun handleFishingReply(
            binding: ItemOnFishingSignalBinding,
            anchorId: String,
            anchorOwnerId: String,
            action: () -> Unit
        ) {
            if (answeredFishingAnchors.contains(anchorId)) {
                Toast.makeText(binding.root.context, "Вы уже ответили на это приглашение", Toast.LENGTH_SHORT).show()
                return
            }
            answeredFishingAnchors.add(anchorId)
            action()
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

            binding.btnViewSpotDetails.isVisible = false
            binding.btnDraftOnMap.isVisible = false
            binding.btnMarkAsRead.isVisible = false

            binding.viewUnreadIndicator.apply {
                alpha = 1f
                visibility = if (notif.isRead) View.GONE else View.VISIBLE
            }

            binding.root.setOnClickListener {
                if (!notif.isRead) {
                    fadeOutView(binding.viewUnreadIndicator)
                    onMarkAsRead?.invoke(item)
                }
                onSenderClick?.invoke(item)
            }
        }
    }

    // 7. Уведомления о комментариях
    inner class CommentNotifViewHolder(private val binding: ItemCommentNotificationBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SimpleMessageItem) {
            val msg = item.message
            binding.ivCommentAvatar.loadUserAvatar(msg.senderAvatarUrl, msg.senderId)

            val actionText = when (msg.type) {
                MessageTypeV2.COMMENT_ON_SPOT -> "прокомментировал(а) вашу точку"
                MessageTypeV2.REPLY_TO_COMMENT -> "ответил(а) на комментарий к точке"
                else -> ""
            }

            val spotTitle = msg.relatedSpotTitle
            val titleSuffix = if (!spotTitle.isNullOrBlank()) " — «$spotTitle»" else ""

            binding.tvCommentHeader.text = "${msg.senderName.ifEmpty { "Рыбак" }} $actionText$titleSuffix"
            binding.tvCommentTime.text = getTimeAgo(msg.createdAt)

            if (!msg.contentText.isNullOrEmpty()) {
                binding.tvCommentPreview.text = "«${msg.contentText}»"
                binding.tvCommentPreview.visibility = View.VISIBLE
            } else {
                binding.tvCommentPreview.visibility = View.GONE
            }

            binding.viewUnreadIndicator.apply {
                alpha = 1f
                visibility = if (msg.isRead) View.GONE else View.VISIBLE
            }

            binding.btnViewSpotDetails.setOnClickListener {
                if (!msg.isRead) {
                    fadeOutView(binding.viewUnreadIndicator)
                    onMarkAsRead?.invoke(item)
                }

                val spotId = msg.relatedSpotId
                if (!spotId.isNullOrBlank()) {
                    onOpenSpotDetails?.invoke(spotId, msg.highlightCommentId)
                } else {
                    Toast.makeText(binding.root.context, "Не удалось открыть точку", Toast.LENGTH_SHORT).show()
                }
            }

            binding.root.setOnClickListener(null)
            binding.root.isClickable = false
        }
    }

    // Helpers

    private fun populateReplies(container: LinearLayout, replies: List<AnchorReply>) {
        container.removeAllViews()
        if (replies.isEmpty()) return

        val byId = replies.associateBy { it.id }
        val rootIds = replies.filter { it.parentReplyId.isEmpty() }.map { it.id }.toSet()

        fun findRootId(reply: AnchorReply): String {
            var cur = reply
            var guard = 0
            while (cur.parentReplyId.isNotEmpty() && guard < 10) {
                if (cur.parentReplyId in rootIds) return cur.parentReplyId
                val parent = byId[cur.parentReplyId] ?: break
                cur = parent
                guard++
            }
            return if (reply.parentReplyId.isEmpty()) reply.id else cur.id
        }

        val roots = replies.filter { it.parentReplyId.isEmpty() }
        for (root in roots) {
            container.addView(createReplyView(root, container))
            val children = replies.filter { it.parentReplyId.isNotEmpty() && findRootId(it) == root.id }
            for (child in children) {
                container.addView(createReplyView(child, container))
            }
        }

        val shownIds = mutableSetOf<String>()
        roots.forEach { shownIds.add(it.id) }
        replies.filter { it.parentReplyId.isNotEmpty() && findRootId(it) !in rootIds }.forEach { orphan ->
            if (shownIds.add(orphan.id)) {
                container.addView(createReplyView(orphan, container))
            }
        }
    }

    private fun createReplyView(reply: AnchorReply, parent: ViewGroup): View {
        return if (reply.type == ReplyType.SPOT_REC) {
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_spot_recommendation_reply, parent, false).apply {
                    applyReplyIndent(reply.parentReplyId, parent)

                    val avatar = findViewById<ImageView>(R.id.ivRecAvatar)
                    avatar.loadUserAvatar(reply.senderAvatarUrl, reply.senderId)
                    avatar.setOnClickListener {
                        if (reply.senderId.isNotBlank()) {
                            onReplyAuthorClick?.invoke(reply.senderId)
                        }
                    }

                    val recTextView = findViewById<TextView>(R.id.tvRecText)
                    recTextView.text = buildSpotRecSpannable(reply)

                    findViewById<TextView>(R.id.btnShowRecMap).setOnClickListener {
                        onShowRecommendationMapClick?.invoke(reply.recSpotLat, reply.recSpotLon, reply.senderName)
                    }

                    val btnReply = findViewById<TextView>(R.id.btnReply)
                    if (reply.parentReplyId.isEmpty()) {
                        btnReply.visibility = View.VISIBLE
                        btnReply.setOnClickListener {
                            onReplyToReplyClick?.invoke(reply.anchorId, reply.anchorOwnerId, reply.id, reply.senderName)
                        }
                    } else {
                        btnReply.visibility = View.GONE
                        btnReply.setOnClickListener(null)
                    }

                    val currentUserId = UserSessionManager.getCurrentUserId(parent.context).orEmpty()
                    val unreadDot = findViewById<View>(R.id.viewReplyUnreadIndicator)
                    unreadDot?.visibility = if (reply.isRead || reply.senderId == currentUserId) View.GONE else View.VISIBLE
                }
        } else {
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_reply_signal, parent, false).apply {
                    applyReplyIndent(reply.parentReplyId, parent)

                    val tvText = findViewById<TextView>(R.id.tvReplyText)
                    val tvTime = findViewById<TextView>(R.id.tvReplyTime)
                    val avatar = findViewById<ImageView>(R.id.ivReplyAvatar)
                    avatar.loadUserAvatar(reply.senderAvatarUrl, reply.senderId)
                    avatar.setOnClickListener {
                        if (reply.senderId.isNotBlank()) {
                            onReplyAuthorClick?.invoke(reply.senderId)
                        }
                    }

                    tvText.text = buildReplySpannable(reply)
                    tvTime.text = getTimeAgo(reply.createdAt)

                    val btnReply = findViewById<TextView>(R.id.btnReply)
                    if (reply.parentReplyId.isEmpty()) {
                        btnReply.visibility = View.VISIBLE
                        btnReply.setOnClickListener {
                            onReplyToReplyClick?.invoke(reply.anchorId, reply.anchorOwnerId, reply.id, reply.senderName)
                        }
                    } else {
                        btnReply.visibility = View.GONE
                        btnReply.setOnClickListener(null)
                    }

                    val currentUserId = UserSessionManager.getCurrentUserId(parent.context).orEmpty()
                    val unreadDot = findViewById<View>(R.id.viewReplyUnreadIndicator)
                    unreadDot?.visibility = if (reply.isRead || reply.senderId == currentUserId) View.GONE else View.VISIBLE
                }
        }
    }

    /** ✅ Имя — bold синий, текст — обычный тёмный */
    private fun buildReplySpannable(reply: AnchorReply): Spanned {
        val name = reply.senderName
        val rest = when (reply.type) {
            ReplyType.JOIN -> if (reply.contact.isNotBlank())
                " с тобой 💪 (контакт: ${reply.contact})"
            else " с тобой 💪"
            ReplyType.TAKE -> if (reply.contact.isNotBlank())
                " готов взять 🚗 (контакт: ${reply.contact})"
            else " готов взять 🚗"
            ReplyType.WISH -> " не сможет приехать 😔"
            ReplyType.ADVICE -> ": \"${reply.replyText}\""
            ReplyType.QUESTION -> ": \"${reply.replyText}\""
            else -> ": ${reply.replyText}"
        }
        val prefix = if (reply.type == ReplyType.QUESTION) "❓ " else ""
        val full = prefix + name + rest
        val spannable = SpannableString(full)
        val nameStart = prefix.length
        val nameEnd = nameStart + name.length
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor(COLOR_ACCENT)),
            nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        spannable.setSpan(
            StyleSpan(Typeface.BOLD),
            nameStart, nameEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return spannable
    }

    /** ✅ SPOT_REC: имя — bold синий, текст рекомендации — обычный тёмный */
    private fun buildSpotRecSpannable(reply: AnchorReply): Spanned {
        val name = reply.senderName
        val full = "$name: ${reply.replyText}"
        val spannable = SpannableString(full)
        spannable.setSpan(
            ForegroundColorSpan(Color.parseColor(COLOR_ACCENT)),
            0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        spannable.setSpan(
            StyleSpan(Typeface.BOLD),
            0, name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return spannable
    }

    private fun View.applyReplyIndent(parentReplyId: String, parent: ViewGroup) {
        val density = parent.resources.displayMetrics.density
        val indentDp = if (parentReplyId.isEmpty()) 32 else 56
        val params = layoutParams as? ViewGroup.MarginLayoutParams
        if (params != null) {
            params.marginStart = (indentDp * density).toInt()
            layoutParams = params
        }
    }

    class FeedItemDiffCallback : DiffUtil.ItemCallback<FeedItem>() {
        override fun areItemsTheSame(oldItem: FeedItem, newItem: FeedItem): Boolean = getItemId(oldItem) == getItemId(newItem)
        override fun areContentsTheSame(oldItem: FeedItem, newItem: FeedItem): Boolean = oldItem == newItem
        private fun getItemId(item: FeedItem): String? = when (item) {
            is SimpleMessageItem -> item.message.id
            is AnchorGroupItem -> item.anchor.id
            is GoingFishingAnchorItem -> item.anchor.id
            is JointTripAnchorItem -> item.anchor.id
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