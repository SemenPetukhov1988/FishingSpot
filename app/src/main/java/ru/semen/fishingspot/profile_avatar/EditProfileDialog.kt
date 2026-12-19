package ru.semen.fishingspot.profile_avatar

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CircleCrop
import kotlinx.coroutines.launch
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.DialogEditProfileBinding
import ru.semen.fishingspot.friends.FriendsRepository
import ru.semen.fishingspot.friends.FriendsViewModel
import ru.semen.fishingspot.profile_avatar.repository.ProfileRepository
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager

class EditProfileDialog : DialogFragment() {

    private var _binding: DialogEditProfileBinding? = null
    private val binding get() = _binding!!

    private val viewModel: EditProfileViewModel by viewModels()
    private val friendsViewModel: FriendsViewModel by activityViewModels()

    private var targetUserId: String? = null
    private var isOwnProfile: Boolean = true
    private var targetUserName: String = "Рыбак"
    private var resolvedUserId: String? = null // для загрузки друзей (свой или чужой)

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.uploadAvatar(requireContext(), uri)
        }
    }

    companion object {
        private const val ARG_USER_ID = "userId"

        fun newInstance(userId: String? = null): EditProfileDialog {
            return EditProfileDialog().apply {
                arguments = Bundle().apply {
                    if (userId != null) putString(ARG_USER_ID, userId)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetUserId = arguments?.getString(ARG_USER_ID)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.requestFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogEditProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            val width = (requireContext().resources.displayMetrics.widthPixels * 0.85).toInt()
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val currentUserId = UserSessionManager.getCurrentUserId(requireContext())
        isOwnProfile = targetUserId == null || targetUserId == currentUserId
        resolvedUserId = if (isOwnProfile) currentUserId else targetUserId

        binding.btnCloseDialog.setOnClickListener { dismiss() }

        if (isOwnProfile) {
            setupOwnProfile(currentUserId)
        } else {
            setupOtherProfile()
        }

        setupFriendsCard()
        loadFriendsCount()
    }

    override fun onResume() {
        super.onResume()
        // ✅ При возврате из шторки друзей — обновляем счётчик
        loadFriendsCount()
    }

    // ============================================================================================
    // ✅ КАРТОЧКА "ДРУЗЬЯ": счётчик + клик → шторка
    // ============================================================================================

    private var friendsCount: Int = 0

    private fun setupFriendsCard() {
        binding.cardFriends.setOnClickListener {
            if (friendsCount <= 0) return@setOnClickListener
            val uid = resolvedUserId
            if (uid.isNullOrBlank()) return@setOnClickListener

            FriendsSheetDialog.newInstance(
                userId = if (isOwnProfile) null else uid,
                userName = if (isOwnProfile) null else targetUserName
            ).show(childFragmentManager, "friends_sheet")
        }
    }

    private fun loadFriendsCount() {
        val uid = resolvedUserId ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val friends = friendsViewModel.getFriendsOfUser(uid)
            val currentUserId = UserSessionManager.getCurrentUserId(requireContext())
            val visibleFriends = if (isOwnProfile) friends else friends.filter { it.id != currentUserId }

            if (_binding == null) return@launch

            friendsCount = visibleFriends.size
            binding.tvFriendsCount.text = friendsCount.toString()

            val enabled = friendsCount > 0
            binding.cardFriends.isClickable = enabled
            binding.cardFriends.isEnabled = enabled
            binding.cardFriends.alpha = if (enabled) 1f else 0.5f
        }
    }

    // ============================================================================================
    // ✅ СВОЙ ПРОФИЛЬ (редактирование)
    // ============================================================================================

    private fun setupOwnProfile(currentUserId: String?) {
        currentUserId?.let { userId ->
            loadAvatarAndNickname(userId, isOwn = true)
        }

        binding.ivProfileAvatarLarge.apply {
            isClickable = true
            setOnClickListener {
                pickImageLauncher.launch("image/*")
            }
        }

        binding.tvPhotoHint.visibility = View.VISIBLE

        binding.btnSaveProfile.text = "Сохранить изменения"
        binding.btnSaveProfile.setOnClickListener { dismiss() }

        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.btnSaveProfile.isEnabled = !loading
            binding.btnSaveProfile.text = if (loading) "Загрузка..." else "Сохранить изменения"
            binding.ivProfileAvatarLarge.isClickable = !loading
        }

        viewModel.uploadResult.observe(viewLifecycleOwner) { result ->
            result.onSuccess { url ->
                Log.d("AVATAR_DIALOG", "🖼️ Загрузка в ImageView: $url")
                Glide.with(requireContext().applicationContext)
                    .load(url)
                    .transform(CircleCrop())
                    .placeholder(R.drawable.bg_avatar_shape)
                    .error(R.drawable.bg_avatar_shape)
                    .into(binding.ivProfileAvatarLarge)
                Toast.makeText(requireContext(), "Аватарка обновлена!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ============================================================================================
    // ✅ ЧУЖОЙ ПРОФИЛЬ (просмотр + друг)
    // ============================================================================================

    private fun setupOtherProfile() {
        binding.ivProfileAvatarLarge.isClickable = false
        binding.ivProfileAvatarLarge.setOnClickListener(null)

        binding.tvPhotoHint.visibility = View.GONE

        binding.etNickname.isEnabled = false
        binding.etNickname.isFocusable = false
        binding.etNickname.isClickable = false

        val userId = targetUserId
        if (userId.isNullOrEmpty()) {
            binding.etNickname.setText("Рыбак")
            binding.btnSaveProfile.text = "Добавить в друзья"
            binding.btnSaveProfile.isEnabled = false
            return
        }

        loadAvatarAndNickname(userId, isOwn = false)
        refreshFriendButton(userId)
    }

    private fun refreshFriendButton(userId: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val status = friendsViewModel.getFriendRequestStatus(userId)
            if (_binding == null) return@launch

            when (status) {
                is FriendsRepository.FriendRequestStatus.Friend -> {
                    binding.btnSaveProfile.isEnabled = true
                    binding.btnSaveProfile.text = "Убрать из друзей"
                    binding.btnSaveProfile.setOnClickListener {
                        confirmRemoveFriend(userId)
                    }
                }
                is FriendsRepository.FriendRequestStatus.Incoming -> {
                    binding.btnSaveProfile.isEnabled = true
                    binding.btnSaveProfile.text = "Принять заявку"
                    binding.btnSaveProfile.setOnClickListener {
                        friendsViewModel.acceptFriendRequest(userId, status.messageId)
                        dismiss()
                    }
                }
                is FriendsRepository.FriendRequestStatus.Outgoing -> {
                    binding.btnSaveProfile.isEnabled = false
                    binding.btnSaveProfile.text = "Заявка отправлена"
                }
                is FriendsRepository.FriendRequestStatus.None -> {
                    binding.btnSaveProfile.isEnabled = true
                    binding.btnSaveProfile.text = "Добавить в друзья"
                    binding.btnSaveProfile.setOnClickListener {
                        friendsViewModel.sendFriendRequest(userId, targetUserName)
                        Toast.makeText(requireContext(), "Заявка отправлена", Toast.LENGTH_SHORT).show()
                        dismiss()
                    }
                }
            }
        }
    }

    private fun confirmRemoveFriend(userId: String) {
        AlertDialog.Builder(requireContext())
            .setTitle("Убрать из друзей?")
            .setMessage("Вы уверены, что хотите убрать $targetUserName из друзей?")
            .setPositiveButton("Убрать") { _, _ ->
                friendsViewModel.removeFriend(userId, targetUserName)
                dismiss()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ============================================================================================
    // ✅ ОБЩИЙ МЕТОД: загрузка аватарки и никнейма (кэш → репозиторий)
    // ============================================================================================

    private fun loadAvatarAndNickname(userId: String, isOwn: Boolean) {
        val cachedAvatar = ProfileCache.getAvatar(userId)
        if (!cachedAvatar.isNullOrEmpty()) {
            Glide.with(requireContext().applicationContext)
                .load(cachedAvatar)
                .transform(CircleCrop())
                .placeholder(R.drawable.bg_avatar_shape)
                .error(R.drawable.bg_avatar_shape)
                .into(binding.ivProfileAvatarLarge)
        } else {
            binding.ivProfileAvatarLarge.setImageResource(R.drawable.bg_avatar_shape)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            ProfileRepository.getUsersByIds(listOf(userId))
                .onSuccess { users ->
                    val user = users.firstOrNull()
                    if (user == null) {
                        if (!isOwn) binding.etNickname.setText("Рыбак")
                        return@onSuccess
                    }

                    if (!isOwn) {
                        targetUserName = user.name
                    }

                    binding.etNickname.setText(user.name)

                    val avatarUrl = user.avatarUrl ?: ProfileCache.getAvatar(userId)
                    if (!avatarUrl.isNullOrEmpty()) {
                        ProfileCache.putAll(mapOf(userId to avatarUrl))
                        Glide.with(requireContext().applicationContext)
                            .load(avatarUrl)
                            .transform(CircleCrop())
                            .placeholder(R.drawable.bg_avatar_shape)
                            .error(R.drawable.bg_avatar_shape)
                            .into(binding.ivProfileAvatarLarge)
                    }
                }
                .onFailure { e ->
                    Log.e("PROFILE_DIALOG", "❌ Ошибка загрузки пользователя: ${e.message}")
                    if (!isOwn) binding.etNickname.setText("Рыбак")
                }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}