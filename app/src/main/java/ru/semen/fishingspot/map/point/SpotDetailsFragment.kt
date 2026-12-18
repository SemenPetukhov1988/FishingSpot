package ru.semen.fishingspot.map.point

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.FragmentSpotDetailsBinding
import ru.semen.fishingspot.map.point.comment.CommentViewModel
import ru.semen.fishingspot.map.point.comment.CommentsBottomSheetDialogFragment
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.profile_avatar.EditProfileDialog
import ru.semen.fishingspot.profile_avatar.repository.ProfileRepository
import ru.semen.fishingspot.utils.NetworkMonitor
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager
import ru.semen.fishingspot.utils.loadUserAvatar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SpotDetailsFragment : Fragment() {

    private var _binding: FragmentSpotDetailsBinding? = null
    private val binding get() = _binding!!

    private val spotViewModel: SpotViewModel by activityViewModels()
    private val commentViewModel: CommentViewModel by activityViewModels()

    private lateinit var networkMonitor: NetworkMonitor

    private var documentId: String = ""
    private var highlightCommentId: String? = null
    private var currentSpot: FishingSpot? = null
    private var sourceTab: Int = R.id.nav_my_places

    companion object {
        private const val TAG = "SPOT_DETAILS"
        const val ARG_DOCUMENT_ID = "document_id"
        const val ARG_SOURCE_TAB = "source_tab"
        const val ARG_HIGHLIGHT_COMMENT_ID = "highlight_comment_id"

        fun newInstance(
            documentId: String,
            sourceTab: Int = R.id.nav_my_places,
            highlightCommentId: String? = null
        ): SpotDetailsFragment {
            return SpotDetailsFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_DOCUMENT_ID, documentId)
                    putInt(ARG_SOURCE_TAB, sourceTab)
                    highlightCommentId?.let {
                        putString(ARG_HIGHLIGHT_COMMENT_ID, it)
                    }
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSpotDetailsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        networkMonitor = NetworkMonitor.getInstance(requireContext())

        documentId = arguments?.getString(ARG_DOCUMENT_ID) ?: ""
        sourceTab = arguments?.getInt(ARG_SOURCE_TAB, R.id.nav_my_places) ?: R.id.nav_my_places
        highlightCommentId = arguments?.getString(ARG_HIGHLIGHT_COMMENT_ID)

        if (documentId.isBlank()) {
            Toast.makeText(requireContext(), "Не передан ID точки", Toast.LENGTH_SHORT).show()
            findNavController().navigateUp()
            return
        }

        Log.d(TAG, "👁️ Открываем точку: $documentId (из таба: $sourceTab, подсветка: $highlightCommentId)")
        setupClickListeners()

        commentViewModel.comments.observe(viewLifecycleOwner) { list ->
            Log.d("COMMENT_TEST", "✅ Загружено ${list.size} комментариев")
        }

        commentViewModel.error.observe(viewLifecycleOwner) { err ->
            if (!err.isNullOrEmpty()) {
                Log.e("COMMENT_TEST", "❌ ОШИБКА КОММЕНТАРИЯ: $err")
                Toast.makeText(requireContext(), "Ошибка: $err", Toast.LENGTH_LONG).show()
            }
        }

        spotViewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            if (_binding == null) return@observe
            binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        }

        spotViewModel.errorMessage.observe(viewLifecycleOwner) { message ->
            if (_binding == null || message.isNullOrBlank()) return@observe
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }

        spotViewModel.detailsState.observe(viewLifecycleOwner) { state ->
            if (_binding == null) return@observe
            when (state) {
                is SpotViewModel.DetailsState.Loading -> showLoadingState()
                is SpotViewModel.DetailsState.Content -> {
                    currentSpot = state.spot
                    binding.progressBar.visibility = View.GONE
                    render(state.spot)

                    if (!highlightCommentId.isNullOrEmpty()) {
                        CommentsBottomSheetDialogFragment.newInstance(
                            spotId = state.spot.documentId,
                            highlightCommentId = highlightCommentId
                        ).show(childFragmentManager, "comments_auto_open")

                        highlightCommentId = null
                    }
                }
            }
        }

        spotViewModel.isSpotSaved.observe(viewLifecycleOwner) {
            if (_binding != null) updateFavoriteButton()
        }

        networkMonitor.observe(viewLifecycleOwner) { online ->
            if (_binding == null) return@observe
            binding.tvOfflineBanner.visibility = if (online) View.GONE else View.VISIBLE
            currentSpot?.let { render(it) }
        }

        ProfileCache.avatarUpdated.observe(viewLifecycleOwner) { updatedUserId ->
            val spot = currentSpot ?: return@observe
            Log.d(TAG, "🔄 avatarUpdated: updatedUserId=$updatedUserId, authorId=${spot.authorId}")
            if (!updatedUserId.isNullOrEmpty() && updatedUserId == spot.authorId) {
                binding.ivAuthorAvatar.loadUserAvatar(spot.authorAvatarUrl, spot.authorId)
            }
        }

        spotViewModel.loadSpotDetails(documentId)
    }

    private fun showLoadingState() {
        currentSpot = null
        binding.ivSpotPhoto.visibility = View.GONE
        binding.ivPhotoPlaceholder.visibility = View.GONE
        binding.tvSpotName.text = ""
        binding.tvPostText.visibility = View.GONE
        binding.tvDescription.text = ""
        binding.tvAuthorName.text = ""
    }

    private fun render(spot: FishingSpot) {
        val online = networkMonitor.value == true
        val me = UserSessionManager.getCurrentUserId(requireContext()) ?: ""
        val isAuthor = me.isNotEmpty() && me == spot.authorId

        binding.tvSpotName.text = spot.name

        if (!spot.postText.isNullOrEmpty()) {
            binding.tvPostText.visibility = View.VISIBLE
            binding.tvPostText.text = spot.postText
        } else {
            binding.tvPostText.visibility = View.GONE
        }

        binding.tvDescription.text = spot.description.ifEmpty { "Нет описания" }
        binding.tvCatchWeight.text = weightText(spot.catchWeight)

        binding.tvAuthorName.text = if (isAuthor) "Вы (Автор)" else spot.authorName

        // ✅ ЛОГИ: что пришло в модель и что в кэше
        Log.d(TAG, "🖼️ render: authorAvatarUrl='${spot.authorAvatarUrl}', cache='${ProfileCache.getAvatar(spot.authorId)}'")
        binding.ivAuthorAvatar.loadUserAvatar(spot.authorAvatarUrl, spot.authorId)

        if (spot.authorAvatarUrl.isNullOrEmpty() && ProfileCache.getAvatar(spot.authorId).isNullOrEmpty()) {
            fetchAuthorAvatar(spot.authorId)
        }

        binding.ivAuthorAvatar.setOnClickListener {
            if (spot.authorId.isNotBlank()) {
                EditProfileDialog.newInstance(spot.authorId)
                    .show(childFragmentManager, "profile")
            }
        }

        binding.tvFishingDate.text = "📅 Рыбалка: " +
                SimpleDateFormat("dd MMMM yyyy", Locale("ru")).format(Date(spot.createdAt))

        if (!spot.photoUrl.isNullOrEmpty()) {
            binding.ivSpotPhoto.visibility = View.VISIBLE
            binding.ivPhotoPlaceholder.visibility = View.GONE
            Glide.with(this)
                .load(spot.photoUrl)
                .fitCenter()
                .error(R.drawable.add_a_photo_24dp_000000_fill0_wght400_grad0_opsz24__1_)
                .into(binding.ivSpotPhoto)
        } else {
            binding.ivSpotPhoto.visibility = View.GONE
            binding.ivPhotoPlaceholder.visibility = View.VISIBLE
        }

        binding.tvOfflineBanner.visibility = if (online) View.GONE else View.VISIBLE
        binding.btnNavigate.visibility = View.VISIBLE

        val canManage = online && isAuthor
        binding.btnDeleteSpot.visibility = if (canManage) View.VISIBLE else View.GONE

        binding.btnToggleFriendsVisibility.visibility = if (canManage && spot.visibility != "public") View.VISIBLE else View.GONE
        binding.btnToggleFriendsVisibility.text = if (spot.visibility == "friends") " Скрыть от друзей" else "👥 Показать точку друзьям"

        binding.btnTogglePublicMap.visibility = View.GONE

        updateFavoriteButton()
    }

    private fun fetchAuthorAvatar(authorId: String) {
        if (authorId.isBlank()) return
        if (ProfileCache.isBeingFetched(authorId)) {
            Log.d(TAG, "⏭️ fetchAuthorAvatar: уже запрашивается $authorId")
            return
        }

        Log.d(TAG, "📡 fetchAuthorAvatar: запрашиваем $authorId")
        ProfileCache.markFetching(authorId)
        viewLifecycleOwner.lifecycleScope.launch {
            ProfileRepository.getUsersByIds(listOf(authorId))
                .onSuccess { users ->
                    val user = users.firstOrNull()
                    val url = user?.avatarUrl
                    Log.d(TAG, "📥 fetchAuthorAvatar ответ: user=${user?.name}, url='$url'")
                    if (!url.isNullOrEmpty()) {
                        ProfileCache.putAvatar(authorId, url)
                    }
                }
                .onFailure { e ->
                    Log.w(TAG, "⚠️ Не удалось загрузить аватарку автора: ${e.message}")
                }
            ProfileCache.unmarkFetching(authorId)
        }
    }

    private fun updateFavoriteButton() {
        val spot = currentSpot
        val me = UserSessionManager.getCurrentUserId(requireContext()) ?: ""
        val isAuthor = spot != null && me.isNotEmpty() && me == spot.authorId
        val isSaved = spotViewModel.isSpotSaved.value == true

        if (spot == null || isAuthor || networkMonitor.value != true) {
            binding.btnSaveToLocal.visibility = View.GONE
            return
        }

        if (isSaved) {
            binding.btnSaveToLocal.text = "⭐ Убрать со своей карты"
            binding.btnSaveToLocal.visibility = View.VISIBLE
            binding.btnSaveToLocal.setOnClickListener { spotViewModel.unsaveFromFavorites(spot) }
        } else {
            binding.btnSaveToLocal.text = "💾 Добавить к себе на карту"
            binding.btnSaveToLocal.visibility = View.VISIBLE
            binding.btnSaveToLocal.setOnClickListener { spotViewModel.saveToFavorites(spot) }
        }
    }

    private fun setupClickListeners() {
        binding.btnBack.setOnClickListener {
            val navController = findNavController()

            val previousEntry = navController.previousBackStackEntry
            val previousDestinationId = previousEntry?.destination?.id

            val isFromNotification = previousDestinationId == null ||
                    previousDestinationId != R.id.mainTabsFragment

            if (isFromNotification) {
                val bundle = Bundle().apply {
                    putInt("active_tab", R.id.nav_stats)
                }
                val navOptions = NavOptions.Builder()
                    .setPopUpTo(R.id.mainTabsFragment, inclusive = false)
                    .setEnterAnim(R.anim.slide_in_left)
                    .setExitAnim(R.anim.slide_out_right)
                    .build()
                navController.navigate(R.id.mainTabsFragment, bundle, navOptions)
            } else {
                navController.popBackStack()
            }
        }

        binding.btnNavigate.setOnClickListener {
            val spot = currentSpot ?: return@setOnClickListener
            val uri = Uri.parse("geo:${spot.latitude},${spot.longitude}?q=${spot.latitude},${spot.longitude}")
            try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            catch (e: Exception) { Toast.makeText(requireContext(), "Не удалось открыть карты", Toast.LENGTH_SHORT).show() }
        }

        binding.tvCommentsCount.setOnClickListener {
            CommentsBottomSheetDialogFragment.newInstance(
                spotId = currentSpot?.documentId ?: "",
                highlightCommentId = highlightCommentId
            ).show(childFragmentManager, "comments")

            highlightCommentId = null
        }

        binding.btnDeleteSpot.setOnClickListener {
            val id = currentSpot?.documentId ?: return@setOnClickListener
            confirm("Удалить точку?", "Точка будет удалена с сервера навсегда.", "Удалить") {
                spotViewModel.deleteSpot(id)
                findNavController().popBackStack()
            }
        }

        binding.btnToggleFriendsVisibility.setOnClickListener {
            val spot = currentSpot ?: return@setOnClickListener
            val target = if (spot.visibility == "friends") "private" else "friends"
            confirm("Изменить доступ для друзей?", "Новый статус: $target", "Применить") {
                spotViewModel.updateSpotVisibility(spot.documentId, target)
            }
        }

        binding.btnSaveToLocal.setOnClickListener {
            val spot = currentSpot ?: return@setOnClickListener
            spotViewModel.saveToFavorites(spot)
        }
    }

    private fun confirm(title: String, message: String, positive: String, onConfirm: () -> Unit) {
        if (!isAdded || _binding == null) return
        AlertDialog.Builder(requireContext())
            .setTitle(title).setMessage(message)
            .setPositiveButton(positive) { dialog, _ -> dialog.dismiss(); onConfirm() }
            .setNegativeButton("Отмена") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    private fun weightText(weight: Double): String = when {
        weight <= 0.0 -> "🐟 Улов не указан"
        weight <= 1.0 -> "⚖️ Вес улова: До 1 кг"
        weight <= 5.0 -> "⚖️ Вес улова: 1–5 кг"
        else -> "⚖️ Вес улова: Больше 5 кг"
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}