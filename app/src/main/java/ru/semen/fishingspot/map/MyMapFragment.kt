package ru.semen.fishingspot.map

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.findNavController
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CircleCrop
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.FragmentMapBinding
import ru.semen.fishingspot.map.point.SpotViewModel
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.profile_avatar.EditProfileDialog
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager

class MyMapFragment : Fragment() {

    companion object {
        var returnLat: Double? = null
        var returnLon: Double? = null
        var returnZoom: Double? = null
        var pendingReturnMode: SpotViewModel.MapMode? = null
    }

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!
    private val spotViewModel: SpotViewModel by activityViewModels()
    private val TAG = "MAP_LIFECYCLE"

    private var lastUserLocation: GeoPoint? = null
    private var isLocationAlreadyShown = false
    private var locationOverlay: MyLocationNewOverlay? = null
    private var lastShownMode: SpotViewModel.MapMode? = null

    private val DEFAULT_POINT = GeoPoint(64.5401, 40.5433)
    private val CITY_ZOOM = 11.0
    private val MAX_ZOOM_LIMIT = 18.5

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) startLocationTracking() else {
            Log.w(TAG, "🚫 Разрешение отклонено")
            hideLoading()
            binding.mapView.controller.setCenter(DEFAULT_POINT)
            binding.mapView.controller.setZoom(CITY_ZOOM)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isLocationAlreadyShown = false

        val mapView = binding.mapView
        mapView.setTileSource(TileSourceFactory.MAPNIK)
        mapView.setMultiTouchControls(true)
        mapView.setMaxZoomLevel(MAX_ZOOM_LIMIT)
        mapView.setBackgroundColor(Color.parseColor("#E8E8E8"))

        locationOverlay = MyLocationNewOverlay(mapView)
        locationOverlay?.setDrawAccuracyEnabled(true)
        mapView.overlays.add(locationOverlay)

        val currentMode = spotViewModel.mapMode.value

        if (returnLat != null && returnLon != null && pendingReturnMode == currentMode) {
            Log.d(TAG, "📍 Возврат из деталей: восстанавливаем камеру, zoom=${returnZoom}")
            mapView.controller.setZoom(returnZoom ?: CITY_ZOOM)
            mapView.controller.setCenter(GeoPoint(returnLat!!, returnLon!!))
            isLocationAlreadyShown = true
            hideLoading()
        } else {
            Log.d(TAG, "🔄 Свежий вход/смена режима. Сброс сохранённой камеры.")
            clearPendingCamera()
            checkLocationPermission()
        }

        lastShownMode = currentMode

        spotViewModel.mapMode.observe(viewLifecycleOwner) { mode ->
            if (_binding == null) return@observe
            if (mode != lastShownMode) {
                Log.d(TAG, "🔀 Смена режима: ${lastShownMode} → ${mode}. Сброс камеры.")
                lastShownMode = mode
                clearPendingCamera()
                resetCameraForModeChange()
            }
        }

        val navigateBackToCurrentTab = Runnable {
            val currentTabId = spotViewModel.selectedTabId
            val bundle = Bundle().apply { putInt("active_tab", currentTabId) }
            val navOptions = NavOptions.Builder()
                .setPopUpTo(R.id.mainTabsFragment, inclusive = false)
                .setLaunchSingleTop(true)
                .setEnterAnim(R.anim.slide_in_left)
                .setExitAnim(R.anim.slide_out_right)
                .build()
            findNavController().navigate(R.id.mainTabsFragment, bundle, navOptions)
        }

        binding.btnAddPoint.setOnClickListener {
            val center = mapView.mapCenter
            val bundle = Bundle().apply {
                putDouble("LAT", center.latitude)
                putDouble("LON", center.longitude)
            }
            requireActivity().findNavController(R.id.fragmentContainer)
                .navigate(R.id.action_mainTabs_to_addPoint, bundle)
        }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBackToCurrentTab.run()
                }
            }
        )

        spotViewModel.currentSpots.observe(viewLifecycleOwner) { spots ->
            Log.d(TAG, "LiveData: ${spots.size} spots (${spotViewModel.mapMode.value})")
            drawMarkers(spots)
        }

        spotViewModel.errorMessage.observe(viewLifecycleOwner) { message ->
            if (_binding == null || message.isNullOrBlank()) return@observe
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }

        updateProfileAvatarUI()

        binding.ivProfileAvatar.setOnClickListener {
            EditProfileDialog().show(childFragmentManager, "edit_profile_dialog")
        }

        ProfileCache.avatarUpdated.observe(viewLifecycleOwner) { updatedUserId ->
            val currentUserId = UserSessionManager.getCurrentUserId(requireContext())
            if (updatedUserId == currentUserId) {
                Log.d("MAP_AVATAR", "🔄 Получен сигнал обновления кэша")
                updateProfileAvatarUI()
            }
        }

        // ✅ ПРОВЕРКА НА АДМИНА И КЛИК
        viewLifecycleOwner.lifecycleScope.launch {
            val isAdmin = UserSessionManager.isAdmin()
            Log.d("ADMIN_CHECK", "Пользователь админ? $isAdmin")

            binding.fabAdminPanel.visibility = if (isAdmin) View.VISIBLE else View.GONE

            binding.fabAdminPanel.setOnClickListener {
                Log.d("ADMIN_CHECK", "Переход в админку")
                // Переходим на фрагмент админки (используем action из навигации)
                requireActivity().findNavController(R.id.fragmentContainer).navigate(R.id.action_map_to_adminModeration)
            }
        }
    }

    private fun updateProfileAvatarUI() {
        if (_binding == null) return

        val userId = UserSessionManager.getCurrentUserId(requireContext())
        val cachedUrl = if (!userId.isNullOrEmpty()) {
            ProfileCache.getAvatar(userId)
        } else {
            null
        }

        binding.ivProfileAvatar.apply {
            setBackgroundResource(R.drawable.bg_avatar_shape)

            if (!cachedUrl.isNullOrEmpty()) {
                Glide.with(this@MyMapFragment)
                    .load(cachedUrl)
                    .transform(CircleCrop())
                    .placeholder(R.drawable.bg_avatar_shape)
                    .error(R.drawable.bg_avatar_shape)
                    .transition(DrawableTransitionOptions.withCrossFade(300))
                    .into(this)
            } else {
                setImageResource(R.drawable.group_24dp_000000_fill0_wght400_grad0_opsz24)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        spotViewModel.refreshMap()

        updateProfileAvatarUI()

        if (!isLocationAlreadyShown && _binding != null) {
            if (lastUserLocation != null) {
                binding.mapView.controller.setCenter(lastUserLocation)
                binding.mapView.controller.setZoom(CITY_ZOOM)
                isLocationAlreadyShown = true
                hideLoading()
            } else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                startLocationTracking()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        _binding?.mapView?.onPause()
    }

    override fun onStop() {
        locationOverlay?.disableMyLocation()
        super.onStop()
    }

    private fun clearPendingCamera() {
        returnLat = null
        returnLon = null
        returnZoom = null
        pendingReturnMode = null
    }

    private fun resetCameraForModeChange() {
        if (_binding == null) return
        val mapView = binding.mapView
        isLocationAlreadyShown = false

        val target = lastUserLocation ?: DEFAULT_POINT
        mapView.controller.setCenter(target)
        mapView.controller.setZoom(CITY_ZOOM)

        val hasPermission = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission && lastUserLocation == null) {
            startLocationTracking()
        } else {
            hideLoading()
        }
    }

    private fun startLocationTracking() {
        if (_binding == null) return
        showLoading()
        locationOverlay?.enableMyLocation()
        binding.mapView.controller.setCenter(DEFAULT_POINT)
        binding.mapView.controller.setZoom(CITY_ZOOM)

        val timeoutRunnable = Runnable {
            if (_binding != null && !isLocationAlreadyShown) {
                Log.d(TAG, "⏱️ GPS таймаут")
                hideLoading()
            }
        }
        binding.mapView.postDelayed(timeoutRunnable, 6000)

        locationOverlay?.runOnFirstFix {
            val location = locationOverlay?.myLocation
            if (location != null) {
                val newLocation = GeoPoint(location.latitude, location.longitude)
                requireActivity().runOnUiThread {
                    if (_binding != null) {
                        binding.mapView.removeCallbacks(timeoutRunnable)
                        lastUserLocation = newLocation
                        if (!isLocationAlreadyShown) {
                            binding.mapView.controller.animateTo(lastUserLocation)
                            binding.mapView.controller.setZoom(CITY_ZOOM)
                            isLocationAlreadyShown = true
                        }
                        hideLoading()
                    }
                }
            }
        }
    }

    private fun checkLocationPermission() {
        val permission = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
            startLocationTracking()
        } else {
            requestPermissionLauncher.launch(permission)
        }
    }

    private fun showLoading() {
        if (_binding != null) {
            binding.progressLocation.visibility = View.VISIBLE
            binding.tvLoadingText.visibility = View.VISIBLE
            binding.tvLoadingText.text = "Определяем местоположение..."
        }
    }

    private fun hideLoading() {
        if (_binding != null) {
            binding.progressLocation.visibility = View.GONE
            binding.tvLoadingText.visibility = View.GONE
        }
    }

    private fun drawMarkers(spots: List<FishingSpot>) {
        if (_binding == null) return
        val mapView = binding.mapView

        mapView.overlays.removeAll { it is ClusteredMarkerOverlay }

        val icon = ContextCompat.getDrawable(requireContext(), R.drawable.metka4567)

        val overlay = ClusteredMarkerOverlay(
            context = requireContext(),
            spots = spots,
            singleIcon = icon,
            onSingleClick = { spot ->
                Log.d(TAG, "Клик по точке: ${spot.documentId}")
                returnLat = spot.latitude
                returnLon = spot.longitude
                returnZoom = mapView.zoomLevelDouble
                pendingReturnMode = spotViewModel.mapMode.value

                val detailsBundle = Bundle().apply {
                    putString("document_id", spot.documentId)
                    putInt("source_tab", spotViewModel.selectedTabId)
                }
                findNavController().navigate(R.id.action_map_to_details, detailsBundle)
            },
            onClusterClick = { clusteredSpots ->
                Log.d(TAG, "Клик по кластеру: ${clusteredSpots.size} точек")
                showClusterBottomSheet(clusteredSpots)
            }
        )

        mapView.overlays.add(overlay)
        mapView.invalidate()
    }

    private fun showClusterBottomSheet(spots: List<FishingSpot>) {
        val names = spots.map { it.name }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("Выберите точку")
            .setItems(names) { _, which ->
                val spot = spots[which]
                returnLat = spot.latitude
                returnLon = spot.longitude
                returnZoom = binding.mapView.zoomLevelDouble
                pendingReturnMode = spotViewModel.mapMode.value

                val detailsBundle = Bundle().apply {
                    putString("document_id", spot.documentId)
                    putInt("source_tab", spotViewModel.selectedTabId)
                }
                findNavController().navigate(R.id.action_map_to_details, detailsBundle)
            }
            .show()
    }

    override fun onDestroyView() {
        locationOverlay?.disableMyLocation()
        _binding = null
        super.onDestroyView()
    }
}