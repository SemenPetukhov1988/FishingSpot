package ru.semen.fishingspot.messages.friends

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.semen.fishingspot.databinding.BottomSheetRecipientSelectionBinding
import ru.semen.fishingspot.messages.MessagesViewModel
import ru.semen.fishingspot.messages.data.enums.AnchorType
import ru.semen.fishingspot.messages.notifikation.AnchorCommentBottomSheet
import ru.semen.fishingspot.messages.notifikation.DateSelectionBottomSheet
import ru.semen.fishingspot.messages.notifikation.JointTripDateBottomSheet
import ru.semen.fishingspot.messages.notifikation.RecommendSpotDateBottomSheet
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.NetworkMonitor
import ru.semen.fishingspot.utils.UserSessionManager

class RecipientSelectionBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRecipientSelectionBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: FriendRecipientAdapter
    private lateinit var messagesViewModel: MessagesViewModel
    private lateinit var networkMonitor: NetworkMonitor

    private var isHandlingSelection = false

    companion object {
        fun newInstance(anchorType: AnchorType): RecipientSelectionBottomSheet {
            return RecipientSelectionBottomSheet().apply {
                arguments = Bundle().apply {
                    putString("anchor_type", anchorType.value)
                }
            }
        }
    }

    private val USERS_COL_ID = "6ad5022b003770d2864c"
    private val DB_ID = "6ad5021a0029a2c88786"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetRecipientSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        messagesViewModel = ViewModelProvider(requireActivity())[MessagesViewModel::class.java]
        networkMonitor = NetworkMonitor.getInstance(requireContext())

        val anchorTypeValue = arguments?.getString("anchor_type") ?: AnchorType.ON_FISHING.value
        val anchorType = AnchorType.fromString(anchorTypeValue)

        adapter = FriendRecipientAdapter { friendId ->
            checkNetworkAndProceed {
                handleFriendSelected(friendId, anchorType)
            }
        }

        binding.rvFriends.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFriends.adapter = adapter

        binding.btnAllFriends.setOnClickListener {
            checkNetworkAndProceed {
                handleFriendSelected("all", anchorType)
            }
        }

        // ✅ Кнопка "Всему сообществу" — для GOING_FISHING, REQUEST_SPOT, JOINT_TRIP
        if (anchorType == AnchorType.GOING_FISHING || anchorType == AnchorType.REQUEST_SPOT || anchorType == AnchorType.JOINT_TRIP) {
            binding.btnCommunity.visibility = View.VISIBLE
            binding.btnCommunity.setOnClickListener {
                if (!messagesViewModel.canSendCommunity(anchorType)) {
                    Toast.makeText(
                        requireContext(),
                        "Лимит запросов на сегодня исчерпан (2 в день)",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                checkNetworkAndProceed {
                    handleFriendSelected("community", anchorType)
                }
            }
        } else {
            binding.btnCommunity.visibility = View.GONE
        }

        loadFriends()
    }

    private fun checkNetworkAndProceed(onSuccess: () -> Unit) {
        if (networkMonitor.value != true) {
            Toast.makeText(requireContext(), "Нет соединения, попробуйте позже", Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val userId = UserSessionManager.getCurrentUserId(requireContext()) ?: return@withContext false
                    AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, userId)
                    true
                } catch (e: Exception) {
                    Log.w("RECIPIENT_SHEET", "Пинг сервера не удался: ${e.message}")
                    false
                }
            }
            if (ok) {
                onSuccess()
            } else {
                Toast.makeText(requireContext(), "Нет соединения, попробуйте позже", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleFriendSelected(receiverId: String, anchorType: AnchorType) {
        if (isHandlingSelection) return
        isHandlingSelection = true

        dismiss()

        when (anchorType) {
            AnchorType.GOING_FISHING -> {
                DateSelectionBottomSheet.newInstance().apply {
                    arguments = Bundle().apply {
                        putString("anchor_type", AnchorType.GOING_FISHING.value)
                        putString("receiver_id", receiverId)
                    }
                }.show(parentFragmentManager, "date_selection")
            }

            AnchorType.REQUEST_SPOT -> {
                RecommendSpotDateBottomSheet.newInstance(
                    anchorType = AnchorType.REQUEST_SPOT,
                    receiverId = receiverId
                ).show(parentFragmentManager, "recommend_spot_date")
            }

            AnchorType.JOINT_TRIP -> {
                JointTripDateBottomSheet.newInstance(
                    anchorType = AnchorType.JOINT_TRIP,
                    receiverId = receiverId
                ).show(parentFragmentManager, "joint_trip_date")
            }

            else -> {
                AnchorCommentBottomSheet.newInstance(
                    anchorType = anchorType,
                    receiverId = receiverId
                ).show(parentFragmentManager, "anchor_comment")
            }
        }
    }

    private fun loadFriends() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val currentUserId = UserSessionManager.getCurrentUserId(requireContext()) ?: return@launch
                val userDoc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, currentUserId)
                val friendIds = (userDoc.data["friends"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()

                if (friendIds.isEmpty()) {
                    adapter.submitList(emptyList())
                    return@launch
                }

                val friendsWithNames = friendIds.mapNotNull { id ->
                    try {
                        val doc = AppwriteManager.databases.getDocument(DB_ID, USERS_COL_ID, id)
                        val nickname = doc.data["nickname"] as? String ?: "Рыбак"
                        FriendItem(id = id, name = nickname)
                    } catch (e: Exception) { null }
                }
                adapter.submitList(friendsWithNames)
            } catch (e: Exception) {
                Log.e("RECIPIENT_SHEET", "Ошибка загрузки друзей: ${e.message}")
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}