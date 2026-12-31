package ru.semen.fishingspot.messages

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.FragmentSendFishingSignalBinding
import ru.semen.fishingspot.messages.data.enums.AnchorType

class SendFishingSignalFragment : Fragment() {

    private var _binding: FragmentSendFishingSignalBinding? = null
    private val binding get() = _binding!!

    private val TAG = "ANCHOR_MAP"
    private val DEFAULT_POINT = GeoPoint(64.5401, 40.5433)
    private val CITY_ZOOM = 11.0
    private val TARGET_ZOOM = 17.0

    private val messagesViewModel: MessagesViewModel by activityViewModels()

    private var isZoomAdjusted = false
    private var isAnchorCreating = false
    private var locationOverlay: MyLocationNewOverlay? = null

    private lateinit var anchorType: AnchorType
    private lateinit var receiverId: String
    private var plannedDate: Long = 0L
    private var customComment: String? = null

    // ✅ Для JOINT_TRIP
    private var jointRole: String = ""
    private var contact: String = ""

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private val createTimeoutRunnable = Runnable {
        if (isAnchorCreating) {
            Log.w(TAG, "⏱️ Таймаут создания якоря — разблокируем кнопку")
            isAnchorCreating = false
            binding.btnConfirm.isEnabled = true
            Toast.makeText(requireContext(), "Нет соединения, попробуйте позже", Toast.LENGTH_LONG).show()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) startLocationTracking()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSendFishingSignalBinding.inflate(inflater, container, false)
        Configuration.getInstance().load(
            requireContext(),
            requireContext().getSharedPreferences("osmdroid_prefs", 0)
        )
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ✅ NEW: одинаковая работа на устройствах с прозрачной и непрозрачной
        //    системной панелью. Корень получает отступ снизу = высоте панели,
        //    кнопка всегда остаётся над ней, карта заканчивается выше кнопки.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(0, 0, 0, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        arguments?.let { args ->
            Log.d(TAG, "📦 Arguments:")
            args.keySet().forEach { key ->
                Log.d(TAG, "   $key = ${args.get(key)}")
            }
        }

        val anchorTypeValue = arguments?.getString("anchor_type") ?: run {
            Log.e(TAG, "❌ Нет 'anchor_type' в аргументах!")
            findNavController().popBackStack()
            return
        }
        anchorType = AnchorType.fromString(anchorTypeValue)

        receiverId = arguments?.getString("receiver_id") ?: run {
            Log.e(TAG, "❌ Нет 'receiver_id' в аргументах!")
            findNavController().popBackStack()
            return
        }

        plannedDate = arguments?.getLong("planned_date_millis") ?: 0L
        customComment = arguments?.getString("comment_text")?.takeIf { it.isNotBlank() }

        // ✅ Для JOINT_TRIP
        jointRole = arguments?.getString("joint_role") ?: ""
        contact = arguments?.getString("contact") ?: ""

        Log.d(TAG, "🚀 Якорь. Тип: $anchorType, Получатель: $receiverId, Дата: $plannedDate, Коммент: ${customComment ?: "нет"}, Роль: $jointRole, Контакт: $contact")

        setupMap()
        observeSendResult()

        binding.btnConfirm.setOnClickListener {
            if (isAnchorCreating) {
                Log.d(TAG, "⚠️ Якорь уже создаётся, игнорируем клик")
                return@setOnClickListener
            }

            val currentZoom = binding.mapView.zoomLevelDouble

            if (!isZoomAdjusted && currentZoom < TARGET_ZOOM - 1.0) {
                binding.mapView.controller.setZoom(TARGET_ZOOM)
                isZoomAdjusted = true
                Toast.makeText(requireContext(), "📍 Уточните место на карте", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            val lat = binding.mapView.mapCenter.latitude
            val lon = binding.mapView.mapCenter.longitude
            val contentText = customComment ?: getDefaultContentText(anchorType)

            Log.d(TAG, "📍 Создаём якорь. isAnchorCreating = true")
            isAnchorCreating = true
            binding.btnConfirm.isEnabled = false

            timeoutHandler.removeCallbacks(createTimeoutRunnable)
            timeoutHandler.postDelayed(createTimeoutRunnable, 15_000L)

            messagesViewModel.createAnchor(
                type = anchorType,
                contentText = contentText,
                lat = lat,
                lon = lon,
                plannedDate = plannedDate,
                receiverId = receiverId,
                jointRole = jointRole,
                contact = contact
            )
        }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBackToMessages()
                }
            }
        )
    }

    private fun setupMap() {
        val mapView = binding.mapView
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.setBackgroundColor(Color.parseColor("#E8E8E8"))

        locationOverlay = MyLocationNewOverlay(mapView)
        locationOverlay?.setDrawAccuracyEnabled(true)
        mapView.overlays.add(locationOverlay)

        checkLocationPermission()
    }

    private var isFirstLoad = true

    private fun observeSendResult() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                messagesViewModel.uiState.collect { state ->
                    if (isFirstLoad && state is MessagesUiState.Loading) {
                        isFirstLoad = false
                        return@collect
                    }

                    when (state) {
                        is MessagesUiState.Success -> {
                            if (!isFirstLoad) {
                                Log.d(TAG, "✅ Якорь создан, возвращаемся")
                                timeoutHandler.removeCallbacks(createTimeoutRunnable)
                                isAnchorCreating = false
                                binding.btnConfirm.isEnabled = true
                                Toast.makeText(requireContext(), "Якорь создан! 🎣", Toast.LENGTH_SHORT).show()
                                navigateBackToMessages()
                            }
                            isFirstLoad = false
                        }
                        is MessagesUiState.Error -> {
                            Log.e(TAG, "❌ Ошибка: ${state.message}")
                            timeoutHandler.removeCallbacks(createTimeoutRunnable)
                            isAnchorCreating = false
                            binding.btnConfirm.isEnabled = true
                            Toast.makeText(requireContext(), "Ошибка: ${state.message}", Toast.LENGTH_LONG).show()
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    private fun navigateBackToMessages() {
        val navOptions = NavOptions.Builder()
            .setPopUpTo(R.id.mainTabsFragment, inclusive = false)
            .setEnterAnim(R.anim.slide_in_left)
            .setExitAnim(R.anim.slide_out_right)
            .build()
        findNavController().navigate(R.id.mainTabsFragment, null, navOptions)
    }

    private fun checkLocationPermission() {
        val permission = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
            startLocationTracking()
        } else {
            requestPermissionLauncher.launch(permission)
        }
    }

    private fun startLocationTracking() {
        if (_binding == null) return
        locationOverlay?.enableMyLocation()
        binding.mapView.controller.setCenter(DEFAULT_POINT)
        binding.mapView.controller.setZoom(CITY_ZOOM)

        locationOverlay?.runOnFirstFix {
            val location = locationOverlay?.myLocation
            if (location != null && _binding != null) {
                val newLocation = GeoPoint(location.latitude, location.longitude)
                requireActivity().runOnUiThread {
                    binding.mapView.controller.animateTo(newLocation)
                    binding.mapView.controller.setZoom(CITY_ZOOM)
                    Log.d(TAG, "✅ GPS получен: $newLocation")
                }
            }
        }
    }

    private fun getDefaultContentText(type: AnchorType): String = when (type) {
        AnchorType.ON_FISHING -> "Я сейчас на рыбалке, приезжай!"
        AnchorType.GOING_FISHING -> ""
        AnchorType.REQUEST_SPOT -> "Посоветуйте хорошее место для рыбалки!"
        AnchorType.JOINT_TRIP -> ""   // ✅ текст не обязателен
    }

    override fun onResume() {
        super.onResume()
        _binding?.mapView?.onResume()
        locationOverlay?.enableMyLocation()
    }

    override fun onPause() {
        super.onPause()
        _binding?.mapView?.onPause()
        locationOverlay?.disableMyLocation()
    }

    override fun onDestroyView() {
        timeoutHandler.removeCallbacks(createTimeoutRunnable)
        _binding?.mapView?.onDetach()
        locationOverlay?.disableMyLocation()
        locationOverlay = null
        _binding = null
        super.onDestroyView()
    }
}
