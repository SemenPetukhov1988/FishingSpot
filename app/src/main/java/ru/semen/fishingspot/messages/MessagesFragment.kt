package ru.semen.fishingspot.messages

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import io.appwrite.ID
import io.appwrite.models.InputFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.FragmentMessagesBinding
import ru.semen.fishingspot.map.point.SpotViewModel
import ru.semen.fishingspot.messages.adapter.MessagesAdapter
import ru.semen.fishingspot.messages.data.AnchorGroupItem
import ru.semen.fishingspot.messages.data.AnchorNotificationItem
import ru.semen.fishingspot.messages.data.AnchorReplyNotificationItem
import ru.semen.fishingspot.messages.data.GoingFishingAnchorItem
import ru.semen.fishingspot.messages.data.JointTripAnchorItem
import ru.semen.fishingspot.messages.data.SimpleMessageItem
import ru.semen.fishingspot.messages.data.enums.MessageTypeV2
import ru.semen.fishingspot.messages.data.enums.ReplyType
import ru.semen.fishingspot.messages.notifikation.AnchorReplyDialog
import ru.semen.fishingspot.messages.notifikation.JointTripReplyDialog
import ru.semen.fishingspot.messages.notifikation.RecommendSpotMapDialog
import ru.semen.fishingspot.messages.notifikation.ReplyToPlanDialog
import ru.semen.fishingspot.messages.notifikation.SpotRecommendationMapDialog
import ru.semen.fishingspot.messages.notifikation.gofishing.ViewSpotMapDialog
import ru.semen.fishingspot.offline.util.DraftSpotStorage
import ru.semen.fishingspot.profile_avatar.EditProfileDialog
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.ImageUtils
import ru.semen.fishingspot.utils.NetworkMonitor
import ru.semen.fishingspot.utils.UserSessionManager
import java.io.File

class MessagesFragment : Fragment() {

    private var _binding: FragmentMessagesBinding? = null
    private val binding get() = _binding!!
    private val messagesViewModel: MessagesViewModel by activityViewModels()
    private val spotViewModel: SpotViewModel by activityViewModels()
    private lateinit var adapter: MessagesAdapter
    private lateinit var networkMonitor: NetworkMonitor

    private val handler = Handler(Looper.getMainLooper())
    private var pendingAnchorId: String? = null
    private val markReadRunnable = Runnable {
        pendingAnchorId?.let { anchorId ->
            messagesViewModel.markAnchorRepliesAsRead(anchorId)
            pendingAnchorId = null
        }
    }

    private var tabIncomingBadge: TextView? = null
    private var tabOutgoingBadge: TextView? = null

    // ✅ Флаг «надо скроллить наверх при следующем обновлении списка».
    //    Сбрасывается только последней попыткой из scheduleScrollToTop —
    //    поэтому обе эмиссии (кеш + свежие данные) приходят без анимаций.
    private var scrollToTopOnNextUpdate = true

    // ✅ Очередь отложенных скроллов (страховка)
    private val scrollToTopRunnables = mutableListOf<Runnable>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMessagesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ✅ NEW: одинаковая работа на устройствах с прозрачной и непрозрачной
        //    статус-панелью. Корень получает отступ сверху = высоте статус-бара
        //    (и выреза, если есть), чтобы табы «Входящие / Ответы» не уезжали под него.
        WindowCompat.getInsetsController(
            requireActivity().window,
            requireActivity().window.decorView
        ).isAppearanceLightStatusBars = true

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(0, bars.top, 0, 0)
            WindowInsetsCompat.CONSUMED
        }

        networkMonitor = NetworkMonitor.getInstance(requireContext())
        scrollToTopOnNextUpdate = true

        setupTabs()
        setupAdapter()
        setupSwipeToDelete()
        setupScrollListener()
        observeUiState()
        observeFeed()
        observeMessages()
        observeUnreadCounts()

        // ✅ RecyclerView не сохраняет/не восстанавливает позицию скролла
        binding.rvMessages.isSaveEnabled = false

        binding.fabAddMessage.setOnClickListener {
            SignalTypeBottomSheet().show(childFragmentManager, "signal_type_sheet")
        }

        binding.swipeRefresh.setOnRefreshListener {
            scrollToTopOnNextUpdate = true
            binding.btnNewMessages.isVisible = false
            messagesViewModel.refresh()
            scheduleScrollToTop()
        }

        binding.btnNewMessages.setOnClickListener {
            binding.btnNewMessages.isVisible = false
            scrollToTopOnNextUpdate = true
            binding.rvMessages.scrollToPosition(0)
            messagesViewModel.refresh()
            scheduleScrollToTop()
        }
    }

    override fun onResume() {
        super.onResume()
        // ✅ При заходе во фрагмент — всегда наверх (к новым сообщениям).
        scrollToTopOnNextUpdate = true
        messagesViewModel.loadFeed(silent = true)

        // ✅ Сброс сохранённого состояния RecyclerView (страховка от восстановления позиции)
        (binding.rvMessages.layoutManager as? LinearLayoutManager)?.onRestoreInstanceState(null)

        // ✅ Прямой скролл + несколько попыток с задержками
        scheduleScrollToTop()
    }

    override fun onPause() {
        super.onPause()
        cancelScrollToTop()
    }

    /**
     * ✅ Планирует несколько попыток скролла наверх с задержками.
     *   Последняя попытка сбрасывает флаг — до этого флаг держит
     *   отключённым аниматор и скрывает плашку.
     */
    private fun scheduleScrollToTop() {
        cancelScrollToTop()
        val delays = longArrayOf(0, 50, 200, 500, 1000)
        for ((index, delay) in delays.withIndex()) {
            val isLast = index == delays.lastIndex
            val r = Runnable {
                if (_binding != null && scrollToTopOnNextUpdate) {
                    binding.rvMessages.scrollToPosition(0)
                    if (isLast) {
                        scrollToTopOnNextUpdate = false
                    }
                }
            }
            scrollToTopRunnables.add(r)
            handler.postDelayed(r, delay)
        }
    }

    private fun cancelScrollToTop() {
        scrollToTopRunnables.forEach { handler.removeCallbacks(it) }
        scrollToTopRunnables.clear()
    }

    private fun setupTabs() {
        val tabIncoming = binding.tabLayout.newTab().setCustomView(R.layout.custom_tab_with_badge)
        val tabOutgoing = binding.tabLayout.newTab().setCustomView(R.layout.custom_tab_with_badge)

        binding.tabLayout.addTab(tabIncoming)
        binding.tabLayout.addTab(tabOutgoing)

        tabIncoming.customView?.let { view ->
            view.findViewById<TextView>(R.id.tvTabTitle).text = "Входящие"
            tabIncomingBadge = view.findViewById(R.id.tvTabBadge)
        }
        tabOutgoing.customView?.let { view ->
            view.findViewById<TextView>(R.id.tvTabTitle).text = "Ответы"
            tabOutgoingBadge = view.findViewById(R.id.tvTabBadge)
        }

        val currentTab = messagesViewModel.currentTab.value
        val tabIndex = if (currentTab == TabType.INCOMING) 0 else 1
        binding.tabLayout.getTabAt(tabIndex)?.select()

        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                when (tab?.position) {
                    0 -> messagesViewModel.switchTab(TabType.INCOMING)
                    1 -> messagesViewModel.switchTab(TabType.OUTGOING)
                }
                scrollToTopOnNextUpdate = true
                binding.btnNewMessages.isVisible = false
                binding.rvMessages.scrollToPosition(0)
                scheduleScrollToTop()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupAdapter() {
        adapter = MessagesAdapter(
            onSenderClick = { item ->
                val senderId = when (item) {
                    is SimpleMessageItem -> item.message.senderId
                    is AnchorGroupItem -> item.anchor.userId
                    is GoingFishingAnchorItem -> item.anchor.userId
                    is JointTripAnchorItem -> item.anchor.userId
                    is AnchorNotificationItem -> item.message.senderId
                    is AnchorReplyNotificationItem -> item.reply?.senderId ?: item.notification.senderId
                }
                if (senderId.isNullOrBlank()) {
                    Toast.makeText(requireContext(), "Не удалось открыть профиль", Toast.LENGTH_SHORT).show()
                } else {
                    EditProfileDialog.newInstance(senderId)
                        .show(childFragmentManager, "profile")
                }
            },
            onShowMapClick = { item ->
                when (item) {
                    is AnchorGroupItem -> {
                        val lat = item.anchor.lat
                        val lon = item.anchor.lon
                        if (lat != 0.0 && lon != 0.0) {
                            SpotRecommendationMapDialog.newInstance(lat, lon, item.anchor.userName)
                                .show(childFragmentManager, "anchor_map")
                        }
                    }
                    is AnchorNotificationItem -> {
                        val lat = item.anchor.lat
                        val lon = item.anchor.lon
                        if (lat != 0.0 && lon != 0.0) {
                            SpotRecommendationMapDialog.newInstance(lat, lon, item.message.senderName)
                                .show(childFragmentManager, "notification_map")
                        }
                    }
                    else -> {}
                }
            },
            onWishGoodFishingClick = { anchorId, anchorOwnerId ->
                messagesViewModel.sendWish(anchorId, anchorOwnerId)
            },
            onAcceptFriendClick = { senderId, messageId ->
                messagesViewModel.acceptFriendRequest(senderId, messageId)
            },
            onDeleteMessageClick = { messageId ->
                messagesViewModel.declineFriendRequest(messageId)
            },
            onShowDetailsClick = { lat, lon, dateMillis ->
                ViewSpotMapDialog.newInstance(lat, lon, dateMillis)
                    .show(childFragmentManager, "view_spot_map")
            },
            onReplyToGoingFishingClick = { lat, lon, anchorId, senderId ->
                ReplyToPlanDialog.newInstance(anchorId, senderId, lat, lon)
                    .show(childFragmentManager, "reply_to_plan")
            },
            onRecommendSpotClick = { anchorId, anchorOwnerId ->
                RecommendSpotMapDialog.newInstance(anchorId, anchorOwnerId)
                    .show(childFragmentManager, "recommend_spot_map")
            },
            onShowRecommendationMapClick = { lat, lon, senderName ->
                SpotRecommendationMapDialog.newInstance(lat, lon, senderName)
                    .show(childFragmentManager, "spot_recommendation_map")
            },
            onMarkAsRead = { item ->
                when (item) {
                    is SimpleMessageItem -> {
                        if (item.message.type == MessageTypeV2.DRAFT_SPOT) {
                            messagesViewModel.markDraftAsRead(item.message.id)
                        } else {
                            messagesViewModel.markMessageAsRead(item.message.id)
                        }
                    }
                    is AnchorNotificationItem -> messagesViewModel.markMessageAsRead(item.message.id)
                    is AnchorReplyNotificationItem -> messagesViewModel.markMessageAsRead(item.notification.id)
                    else -> {}
                }
            },
            onOpenSpotDetails = { spotId, highlightCommentId ->
                try {
                    val bundle = Bundle().apply {
                        putString("document_id", spotId)
                        putInt("source_tab", R.id.mainTabsFragment)
                        highlightCommentId?.let { putString("highlight_comment_id", it) }
                    }
                    findNavController().navigate(
                        R.id.spotDetailsFragment,
                        bundle,
                        NavOptions.Builder().setPopUpTo(R.id.mainTabsFragment, inclusive = false).build()
                    )
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Не удалось открыть детали точки", Toast.LENGTH_SHORT).show()
                }
            },
            onPublishDraft = { draftId ->
                publishDraft(draftId)
            },
            onShowDraftOnMap = { draftId ->
                showDraftOnMap(draftId)
            },
            onReplyAuthorClick = { senderId ->
                EditProfileDialog.newInstance(senderId)
                    .show(childFragmentManager, "profile")
            },
            onJoinFishingClick = { anchorId, anchorOwnerId ->
                messagesViewModel.sendReply(anchorId, anchorOwnerId, ReplyType.JOIN, "Я приеду!")
            },
            onJointTripReplyClick = { anchorId, anchorOwnerId, replyType ->
                JointTripReplyDialog.newInstance(anchorId, anchorOwnerId, replyType)
                    .show(childFragmentManager, "joint_trip_reply")
            },
            onReplyToReplyClick = { anchorId, anchorOwnerId, parentReplyId, parentSenderName ->
                AnchorReplyDialog.newInstance(anchorId, anchorOwnerId, parentReplyId, parentSenderName)
                    .show(childFragmentManager, "anchor_reply")
            }
        )

        val lm = LinearLayoutManager(requireContext())
        // ✅ Сброс pending saved state — иначе RecyclerView восстановит старую позицию при первом layout
        lm.onRestoreInstanceState(null)
        binding.rvMessages.layoutManager = lm
        binding.rvMessages.adapter = adapter
    }

    private fun publishDraft(draftId: String) {
        if (networkMonitor.value != true) {
            Toast.makeText(requireContext(), "Нет интернета. Попробуйте позже.", Toast.LENGTH_LONG).show()
            return
        }

        val draft = DraftSpotStorage.getById(requireContext(), draftId)
        if (draft == null) {
            Toast.makeText(requireContext(), "Черновик не найден", Toast.LENGTH_SHORT).show()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            var photoUrl: String? = null
            val localPath = draft.photoLocalPath
            if (!localPath.isNullOrEmpty()) {
                try {
                    val file = File(localPath)
                    if (file.exists()) {
                        photoUrl = withContext(Dispatchers.IO) {
                            val photoUri = Uri.fromFile(file)
                            val imageBytes = ImageUtils.compressImage(requireContext(), photoUri)
                            if (imageBytes != null) {
                                val fileName = "spot_${System.currentTimeMillis()}.jpg"
                                val fileId = ID.unique()
                                val inputFile = InputFile.fromBytes(imageBytes, fileName, "image/jpeg")
                                val uploaded = AppwriteManager.storage.createFile(
                                    bucketId = "6ada43f9003aa9f4d6a2",
                                    fileId = fileId,
                                    file = inputFile
                                )
                                val serverIp = "153.76.168.237"
                                val bucketId = "6ada43f9003aa9f4d6a2"
                                val projectId = "6acfd94b00107a8657d8"
                                "http://$serverIp:8080/v1/storage/buckets/$bucketId/files/${uploaded.id}/view?project=$projectId"
                            } else {
                                null
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("PUBLISH_DRAFT", "❌ Ошибка загрузки фото: ${e.message}", e)
                }
            }

            val isApproved = draft.visibility != "public"

            spotViewModel.addFullSpot(
                lat = draft.latitude,
                lon = draft.longitude,
                name = draft.name,
                description = draft.description,
                postText = draft.postText,
                weight = draft.catchWeight,
                visibility = draft.visibility,
                photoPath = null,
                photoUrl = photoUrl,
                fishType = draft.fishType,
                isVerified = false,
                createdAt = draft.createdAt,
                authorId = draft.authorId,
                authorName = draft.authorName,
                isApproved = isApproved,
                authorLat = draft.authorLat,
                authorLon = draft.authorLon
            )

            DraftSpotStorage.delete(requireContext(), draftId)
            Toast.makeText(requireContext(), "Точка опубликована! 🎣", Toast.LENGTH_LONG).show()
            messagesViewModel.loadFeed()
        }
    }

    private fun showDraftOnMap(draftId: String) {
        val draft = DraftSpotStorage.getById(requireContext(), draftId)
        if (draft == null) {
            Toast.makeText(requireContext(), "Черновик не найден", Toast.LENGTH_SHORT).show()
            return
        }
        SpotRecommendationMapDialog.newInstance(
            draft.latitude,
            draft.longitude,
            draft.name
        ).show(childFragmentManager, "draft_map")
    }

    private fun setupScrollListener() {
        binding.rvMessages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                checkVisibleAnchorsForRead()

                val lm = recyclerView.layoutManager as? LinearLayoutManager
                val firstVisible = lm?.findFirstVisibleItemPosition() ?: 0
                // ✅ Пока мы в режиме «сброса наверх» — плашку не показываем,
                //    даже если onScrolled сработал на промежуточном лейауте
                binding.btnNewMessages.isVisible = firstVisible > 0 && !scrollToTopOnNextUpdate
            }
        })
    }

    private fun checkVisibleAnchorsForRead() {
        if (_binding == null) return

        val layoutManager = binding.rvMessages.layoutManager as? LinearLayoutManager ?: return
        val firstVisible = layoutManager.findFirstVisibleItemPosition()
        val lastVisible = layoutManager.findLastVisibleItemPosition()

        val currentUserId = UserSessionManager.getCurrentUserId(requireContext()).orEmpty()

        var visibleUnreadAnchorId: String? = null
        for (i in firstVisible..lastVisible) {
            val item = adapter.getItemAt(i) ?: continue
            if (item is AnchorGroupItem && item.replies.any { !it.isRead && it.senderId != currentUserId }) {
                visibleUnreadAnchorId = item.anchor.id
                break
            } else if (item is GoingFishingAnchorItem && item.replies.any { !it.isRead && it.senderId != currentUserId }) {
                visibleUnreadAnchorId = item.anchor.id
                break
            } else if (item is JointTripAnchorItem && item.replies.any { !it.isRead && it.senderId != currentUserId }) {
                visibleUnreadAnchorId = item.anchor.id
                break
            } else if (item is AnchorNotificationItem && item.replies.any { !it.isRead && it.senderId != currentUserId }) {
                visibleUnreadAnchorId = item.anchor.id
                break
            }
        }

        if (visibleUnreadAnchorId != null) {
            if (pendingAnchorId != visibleUnreadAnchorId) {
                pendingAnchorId = visibleUnreadAnchorId
                handler.removeCallbacks(markReadRunnable)
                handler.postDelayed(markReadRunnable, 1500)
            }
        } else {
            pendingAnchorId = null
            handler.removeCallbacks(markReadRunnable)
        }
    }

    private fun setupSwipeToDelete() {
        val swipeHandler = object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    val item = adapter.getItemAt(position) ?: return
                    messagesViewModel.hideItem(item)
                }
            }
        }
        ItemTouchHelper(swipeHandler).attachToRecyclerView(binding.rvMessages)
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.uiState.collectLatest { state ->
                    when (state) {
                        is MessagesUiState.Loading -> {
                            binding.progressBar.visibility = View.VISIBLE
                            binding.rvMessages.visibility = View.GONE
                            binding.layoutEmptyState.visibility = View.GONE
                        }
                        is MessagesUiState.Success -> {
                            binding.progressBar.visibility = View.GONE
                            binding.rvMessages.visibility = View.VISIBLE
                            binding.swipeRefresh.isRefreshing = state.isRefreshing
                        }
                        is MessagesUiState.Error -> {
                            binding.progressBar.visibility = View.GONE
                            binding.swipeRefresh.isRefreshing = false
                            Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun observeFeed() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.getFilteredFeed().collectLatest { feedItems ->
                    if (_binding == null) return@collectLatest

                    // ✅ Аниматор держим выключенным, пока флаг активен —
                    //    обе эмиссии (кеш + свежие данные) проходят без перестановок
                    val disableAnimator = scrollToTopOnNextUpdate && feedItems.isNotEmpty()
                    if (disableAnimator) {
                        binding.rvMessages.itemAnimator = null
                    }

                    // ✅ Pending-скролл ставим ДО submitList: LinearLayoutManager применит
                    //    его при следующем лейауте, то есть сразу с новыми данными —
                    //    без прыжка «вдогонку»
                    if (scrollToTopOnNextUpdate) {
                        (binding.rvMessages.layoutManager as? LinearLayoutManager)
                            ?.scrollToPosition(0)
                    }

                    adapter.submitList(feedItems) {
                        if (_binding == null) return@submitList

                        // ✅ Флаг здесь НЕ сбрасываем — его сбросит последняя
                        //    попытка из scheduleScrollToTop (через 1000 мс),
                        //    чтобы вторая эмиссия тоже прошла без анимаций
                        if (disableAnimator && binding.rvMessages.itemAnimator == null) {
                            binding.rvMessages.itemAnimator = DefaultItemAnimator()
                        }
                    }

                    binding.layoutEmptyState.visibility = if (feedItems.isEmpty()) View.VISIBLE else View.GONE
                    binding.rvMessages.visibility = if (feedItems.isEmpty()) View.GONE else View.VISIBLE
                    binding.rvMessages.post { checkVisibleAnchorsForRead() }
                }
            }
        }
    }

    private fun observeUnreadCounts() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.unreadIncomingCount.collectLatest { count ->
                    tabIncomingBadge?.isVisible = count > 0
                    tabIncomingBadge?.text = if (count > 99) "99+" else count.toString()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.unreadOutgoingCount.collectLatest { count ->
                    tabOutgoingBadge?.isVisible = count > 0
                    tabOutgoingBadge?.text = if (count > 99) "99+" else count.toString()
                }
            }
        }
    }

    private fun observeMessages() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.messages.collectLatest { msg ->
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacks(markReadRunnable)
        cancelScrollToTop()
        _binding = null
    }
}
