package ru.semen.fishingspot.profile_avatar

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch
import ru.semen.fishingspot.databinding.FragmentFriendsSheetBinding
import ru.semen.fishingspot.friends.FriendsRepository
import ru.semen.fishingspot.friends.FriendsViewModel
import ru.semen.fishingspot.utils.UserSessionManager

class FriendsSheetDialog : BottomSheetDialogFragment() {

    private var _binding: FragmentFriendsSheetBinding? = null
    private val binding get() = _binding!!

    private var targetUserId: String? = null
    private var targetUserName: String = "Рыбак"
    private var isOwnProfile: Boolean = true

    private lateinit var adapter: FriendSheetAdapter
    private val friendsViewModel: FriendsViewModel by activityViewModels()

    companion object {
        private const val ARG_USER_ID = "userId"
        private const val ARG_USER_NAME = "userName"

        fun newInstance(userId: String?, userName: String? = null): FriendsSheetDialog {
            return FriendsSheetDialog().apply {
                arguments = Bundle().apply {
                    if (userId != null) putString(ARG_USER_ID, userId)
                    if (userName != null) putString(ARG_USER_NAME, userName)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetUserId = arguments?.getString(ARG_USER_ID)
        targetUserName = arguments?.getString(ARG_USER_NAME) ?: "Рыбак"
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFriendsSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { d ->
            val sheet = (d as? BottomSheetDialog)
                ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isFitToContents = true
                it.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val currentUserId = UserSessionManager.getCurrentUserId(requireContext())
        isOwnProfile = targetUserId == null || targetUserId == currentUserId

        binding.tvTitle.text = if (isOwnProfile) "Мои друзья" else "Друзья $targetUserName"

        adapter = FriendSheetAdapter(
            onAddFriendClick = { userId, userName ->
                viewLifecycleOwner.lifecycleScope.launch {
                    friendsViewModel.sendFriendRequestAndWait(userId, userName)
                    reload()
                }
            },
            onAcceptClick = { userId, messageId ->
                viewLifecycleOwner.lifecycleScope.launch {
                    friendsViewModel.acceptFriendRequestAndWait(userId, messageId)
                    reload()
                }
            },
            onRemoveClick = { userId, userName ->
                viewLifecycleOwner.lifecycleScope.launch {
                    friendsViewModel.removeFriendAndWait(userId)
                    reload()
                }
            }
        )

        binding.rvFriends.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFriends.adapter = adapter

        loadFriendsAndStatuses()
    }

    private fun loadFriendsAndStatuses() {
        viewLifecycleOwner.lifecycleScope.launch {
            val userId = targetUserId
                ?: UserSessionManager.getCurrentUserId(requireContext())
                ?: return@launch
            val friends = friendsViewModel.getFriendsOfUser(userId)
            val currentUserId = UserSessionManager.getCurrentUserId(requireContext())

            if (_binding == null) return@launch

            val visibleFriends = if (isOwnProfile) friends else friends.filter { it.id != currentUserId }

            if (visibleFriends.isEmpty()) {
                binding.tvEmpty.visibility = View.VISIBLE
                binding.rvFriends.visibility = View.GONE
                binding.tvEmpty.text = if (isOwnProfile) "У вас пока нет друзей" else "У пользователя пока нет друзей"
                adapter.submitList(emptyList())
                return@launch
            }

            binding.tvEmpty.visibility = View.GONE
            binding.rvFriends.visibility = View.VISIBLE

            val items = visibleFriends.map { friend ->
                val status = if (isOwnProfile) {
                    FriendsRepository.FriendRequestStatus.Friend
                } else {
                    friendsViewModel.getFriendRequestStatus(friend.id)
                }
                FriendSheetItem(
                    id = friend.id,
                    name = friend.name,
                    avatarUrl = friend.avatarUrl,
                    status = status,
                    isOwnProfile = isOwnProfile
                )
            }
            adapter.submitList(items)
        }
    }

    private fun reload() {
        loadFriendsAndStatuses()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}