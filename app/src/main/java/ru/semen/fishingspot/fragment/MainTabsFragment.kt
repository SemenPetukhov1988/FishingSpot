package ru.semen.fishingspot.fragment

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Observer
import androidx.lifecycle.lifecycleScope
import io.appwrite.Query
import io.appwrite.models.RealtimeSubscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.FragmentMainTabsBinding
import ru.semen.fishingspot.feed.FeedFragment
import ru.semen.fishingspot.friends.FishermenFragment
import ru.semen.fishingspot.map.MyMapFragment
import ru.semen.fishingspot.messages.MessagesFragment
import ru.semen.fishingspot.messages.NoInternetDialogFragment
import ru.semen.fishingspot.map.point.SpotViewModel
import ru.semen.fishingspot.offline.util.DraftSpotStorage
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.NetworkMonitor
import ru.semen.fishingspot.utils.UserSessionManager

class MainTabsFragment : Fragment() {

    private var _binding: FragmentMainTabsBinding? = null
    private val binding get() = _binding!!
    private val spotViewModel: SpotViewModel by activityViewModels()

    private var currentFragment: Fragment? = null
    private var currentSelectedItemId = R.id.nav_my_places

    private var realtimeSubscription: RealtimeSubscription? = null
    private val TAG = "REALTIME_BADGE"

    private val MESSAGES_COL_ID = "6b0c502f0032b82ce158"
    private val REPLIES_COL_ID = "6b0c4f08003411920d3b"
    private val DB_ID = "6ad5021a0029a2c88786"

    private lateinit var networkMonitor: NetworkMonitor
    private var noInternetDialog: NoInternetDialogFragment? = null
    private var noInternetObserver: Observer<Boolean>? = null

    private var draftNotificationShown = false

    private val badgeCheckHandler = Handler(Looper.getMainLooper())
    private val badgeCheckRunnable = Runnable {
        if (_binding == null) return@Runnable
        val ctx = context ?: return@Runnable
        val userId = UserSessionManager.getCurrentUserId(ctx)
        if (!userId.isNullOrEmpty() && currentSelectedItemId != R.id.nav_stats) {
            checkUnreadMessagesAndReplies(userId)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMainTabsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        networkMonitor = NetworkMonitor.getInstance(requireContext())

        binding.bottomNavigation.itemIconTintList = null
        binding.bottomNavigation.itemActiveIndicatorColor = ColorStateList.valueOf(Color.TRANSPARENT)

        val requestedTab = arguments?.getInt("active_tab")
        val targetTab = requestedTab
            ?: savedInstanceState?.getInt("SELECTED_ITEM", R.id.nav_my_places)
            ?: spotViewModel.selectedTabId

        applyTab(targetTab)
        arguments?.clear()

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (item.itemId == currentSelectedItemId) return@setOnItemSelectedListener true

            val previousTab = currentSelectedItemId
            currentSelectedItemId = item.itemId
            spotViewModel.selectedTabId = item.itemId

            applyTab(item.itemId)

            if (item.itemId == R.id.nav_stats) {
                hideMessagesBadge()
            } else if (previousTab == R.id.nav_stats) {
                val userId = UserSessionManager.getCurrentUserId(requireContext())
                if (!userId.isNullOrEmpty()) {
                    checkUnreadMessagesAndReplies(userId)
                }
            }

            val iconView = binding.bottomNavigation.findViewById<View>(item.itemId)
                ?.findViewById<ImageView>(com.google.android.material.R.id.navigation_bar_item_icon_view)
            iconView?.animate()?.scaleX(1.25f)?.scaleY(1.25f)?.setDuration(150)
                ?.withEndAction { iconView.animate().scaleX(1f)?.scaleY(1f)?.setDuration(200)?.start() }?.start()

            true
        }

        startRealtimeBadge()

        setupNetworkObserver()
    }

    private fun setupNetworkObserver() {
        noInternetObserver = Observer { isOnline ->
            if (_binding == null) return@Observer
            if (isOnline == true) {
                if (noInternetDialog?.isAdded == true) {
                    noInternetDialog?.dismissAllowingStateLoss()
                    noInternetDialog = null
                }
                showDraftNotificationIfNeeded()
            } else {
                showNoInternetDialogIfNeeded()
            }
        }
        networkMonitor.observe(viewLifecycleOwner, noInternetObserver!!)
    }

    private fun showDraftNotificationIfNeeded() {
        if (_binding == null) return
        if (draftNotificationShown) return
        if (currentSelectedItemId == R.id.nav_stats) return

        val hasDrafts = try {
            DraftSpotStorage.hasDrafts(requireContext())
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Ошибка проверки черновиков: ${e.message}")
            false
        }

        if (hasDrafts) {
            Toast.makeText(
                requireContext(),
                "У вас есть черновик точки. Посмотреть можно в сообщениях.",
                Toast.LENGTH_LONG
            ).show()
            draftNotificationShown = true
        }
    }

    private fun showNoInternetDialogIfNeeded() {
        if (_binding == null) return
        if (noInternetDialog?.isAdded == true) return
        if (parentFragmentManager.isStateSaved) return

        noInternetDialog = NoInternetDialogFragment().also { dialog ->
            dialog.show(parentFragmentManager, "NoInternetDialog")
        }
    }

    private fun applyTab(tabId: Int) {
        if (currentSelectedItemId == tabId && binding.bottomNavigation.selectedItemId == tabId) {
            if (currentFragment == null) {
                loadFragmentForTab(tabId)
            }
            return
        }

        currentSelectedItemId = tabId
        binding.bottomNavigation.selectedItemId = tabId

        loadFragmentForTab(tabId)
    }

    private fun loadFragmentForTab(tabId: Int) {
        when (tabId) {
            R.id.nav_my_places -> { ensureMapFragmentIsVisible(); spotViewModel.switchToMySpots() }
            R.id.nav_global_map -> { ensureMapFragmentIsVisible(); spotViewModel.switchToPublicSpots() }
            R.id.nav_feed -> switchFragment(FeedFragment(), tabId)
            R.id.nav_stats -> switchFragment(MessagesFragment(), tabId)
            R.id.nav_fishermen -> switchFragment(FishermenFragment(), tabId)
        }
    }

    private fun ensureMapFragmentIsVisible() {
        if (currentFragment !is MyMapFragment) {
            switchFragment(MyMapFragment(), currentSelectedItemId)
        }
    }

    private fun switchFragment(fragment: Fragment, itemId: Int): Boolean {
        if (fragment::class.java == currentFragment?.javaClass) return true
        childFragmentManager.beginTransaction().replace(R.id.fragmentContainer, fragment).commit()
        currentFragment = fragment
        return true
    }

    // ============================================================================================
    // ✅ REALTIME-БЕЙДЖ
    // ============================================================================================

    private fun startRealtimeBadge() {
        val userId = UserSessionManager.getCurrentUserId(requireContext())
        if (userId.isNullOrEmpty()) {
            Log.e(TAG, "❌ userId пустой, Realtime не запускаем")
            return
        }

        Log.d(TAG, "▶️ Запуск Realtime для userId: $userId")

        realtimeSubscription = AppwriteManager.realtime.subscribe(
            channels = arrayOf(
                "databases.$DB_ID.collections.$MESSAGES_COL_ID.documents",
                "databases.$DB_ID.collections.$REPLIES_COL_ID.documents"
            )
        ) { message ->
            Log.d(TAG, "📥 Realtime событие: ${message.events}")
            val events = message.events
            val data = message.payload as? Map<*, *>

            if (data == null) {
                Log.w(TAG, "⚠️ Payload пустой")
                return@subscribe
            }

            val isRelevant = events.any {
                it.endsWith(".create") || it.endsWith(".update") || it.endsWith(".delete")
            }
            if (!isRelevant) {
                Log.d(TAG, "⏭️ Пропускаем (не create/update/delete)")
                return@subscribe
            }

            if (currentSelectedItemId == R.id.nav_stats) {
                Log.d(TAG, "👀 Мы на вкладке Сообщения, бейдж не показываем")
                return@subscribe
            }

            badgeCheckHandler.removeCallbacks(badgeCheckRunnable)
            badgeCheckHandler.postDelayed(badgeCheckRunnable, 300)
        }

        checkUnreadMessagesAndReplies(userId)
    }

    private fun checkUnreadMessagesAndReplies(userId: String) {
        if (_binding == null) return
        Log.d(TAG, "🔍 Проверка непрочитанных...")
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Непрочитанные входящие сообщения
                val messagesResult = withContext(Dispatchers.IO) {
                    AppwriteManager.databases.listDocuments(
                        databaseId = DB_ID,
                        collectionId = MESSAGES_COL_ID,
                        queries = listOf(
                            Query.equal("recipientId", userId),
                            Query.equal("isRead", false),
                            Query.limit(1)
                        )
                    )
                }

                // 2. Непрочитанные чужие ответы под моими якорями
                val repliesMyAnchorsResult = withContext(Dispatchers.IO) {
                    AppwriteManager.databases.listDocuments(
                        databaseId = DB_ID,
                        collectionId = REPLIES_COL_ID,
                        queries = listOf(
                            Query.equal("anchorOwnerId", userId),
                            Query.equal("isRead", false),
                            Query.notEqual("senderId", userId),
                            Query.limit(1)
                        )
                    )
                }

                // 3. Непрочитанные чужие ответы под входящими якорями
                val incomingAnchorIds = withContext(Dispatchers.IO) {
                    val myMessages = AppwriteManager.databases.listDocuments(
                        databaseId = DB_ID,
                        collectionId = MESSAGES_COL_ID,
                        queries = listOf(
                            Query.equal("recipientId", userId),
                            Query.limit(200)
                        )
                    )
                    myMessages.documents.mapNotNull { it.data["anchorId"] as? String }
                        .filter { it.isNotEmpty() }
                        .distinct()
                }

                var incomingRepliesExist = false
                if (incomingAnchorIds.isNotEmpty()) {
                    val incomingRepliesResult = withContext(Dispatchers.IO) {
                        AppwriteManager.databases.listDocuments(
                            databaseId = DB_ID,
                            collectionId = REPLIES_COL_ID,
                            queries = listOf(
                                Query.equal("anchorId", incomingAnchorIds),
                                Query.equal("isRead", false),
                                Query.notEqual("senderId", userId),
                                Query.limit(1)
                            )
                        )
                    }
                    incomingRepliesExist = incomingRepliesResult.documents.isNotEmpty()
                }

                val hasUnread = messagesResult.documents.isNotEmpty() ||
                        repliesMyAnchorsResult.documents.isNotEmpty() ||
                        incomingRepliesExist

                if (hasUnread) {
                    if (currentSelectedItemId != R.id.nav_stats) {
                        Log.d(TAG, "✅ Есть непрочитанные, показываем бейдж")
                        showMessagesBadge()
                    } else {
                        Log.d(TAG, "👀 Мы на вкладке Сообщения, бейдж не показываем")
                    }
                } else {
                    Log.d(TAG, "✅ Нет непрочитанных, скрываем бейдж")
                    hideMessagesBadge()
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Ошибка проверки непрочитанных: ${e.message}", e)
            }
        }
    }

    private fun showMessagesBadge() {
        if (_binding == null) return
        Log.d(TAG, "🎨 showMessagesBadge() вызван")
        val badge = binding.bottomNavigation.getOrCreateBadge(R.id.nav_stats)
        badge.isVisible = true
        badge.clearNumber()
        badge.backgroundColor = Color.parseColor("#FF3B30")
        badge.horizontalOffset = 12
        badge.verticalOffset = -4
        Log.d(TAG, "🎨 Бейдж установлен. isVisible=${badge.isVisible}")
    }

    private fun hideMessagesBadge() {
        if (_binding == null) return
        Log.d(TAG, "🎨 hideMessagesBadge() вызван")
        binding.bottomNavigation.removeBadge(R.id.nav_stats)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("SELECTED_ITEM", currentSelectedItemId)
    }

    override fun onDestroyView() {
        Log.d(TAG, "🔴 onDestroyView, отписываемся от Realtime")
        realtimeSubscription?.close()
        realtimeSubscription = null

        badgeCheckHandler.removeCallbacks(badgeCheckRunnable)

        noInternetObserver?.let { networkMonitor.removeObserver(it) }
        noInternetObserver = null
        noInternetDialog?.dismissAllowingStateLoss()
        noInternetDialog = null

        super.onDestroyView()
        _binding = null
    }
}