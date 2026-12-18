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
import ru.semen.fishingspot.diary.calendar.DiaryFilterManager
import ru.semen.fishingspot.diary.calendar.FishingCalendarBottomSheet
import ru.semen.fishingspot.diary.calendar.PublicMonthFilterManager
import ru.semen.fishingspot.map.point.SpotViewModel
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.profile_avatar.EditProfileDialog
import ru.semen.fishingspot.utils.ProfileCache
import ru.semen.fishingspot.utils.UserSessionManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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

    // Дневник (MY_SPOTS)
    private var diaryFilterDateMillis: Long? = null

    // Фильтр публичных точек по месяцам (PUBLIC_SPOTS)
    private var selectedMonthYear: Int? = null
    private var selectedMonth: Int? = null // 0-based

    private var currentSpotsCache: List<FishingSpot> = emptyList()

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
            mapView.controller.setZoom(returnZoom ?: CITY_ZOOM)
            mapView.controller.setCenter(GeoPoint(returnLat!!, returnLon!!))
            isLocationAlreadyShown = true
            hideLoading()
        } else {
            clearPendingCamera()
            checkLocationPermission()
        }

        lastShownMode = currentMode

        updateBottomButtonForMode(currentMode)

        spotViewModel.mapMode.observe(viewLifecycleOwner) { mode ->
            if (_binding == null) return@observe
            updateBottomButtonForMode(mode)
            if (mode != lastShownMode) {
                lastShownMode = mode
                clearPendingCamera()
                diaryFilterDateMillis = null
                selectedMonthYear = null
                selectedMonth = null
                binding.monthFilterPanel.visibility = View.GONE
                binding.tvNoSpotsInMonth.visibility = View.GONE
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

        binding.btnDiary.setOnClickListener {
            when (spotViewModel.mapMode.value) {
                SpotViewModel.MapMode.MY_SPOTS -> showDiaryCalendar()
                SpotViewModel.MapMode.PUBLIC_SPOTS -> toggleMonthFilterPanel()
                else -> {}
            }
        }

        binding.btnClearFilter.setOnClickListener {
            diaryFilterDateMillis = null
            applyFiltersAndDrawMarkers()
        }

        binding.btnPrevMonthFilter.setOnClickListener { stepMonthFilter(-1) }
        binding.btnNextMonthFilter.setOnClickListener { stepMonthFilter(+1) }
        binding.btnClearMonthFilter.setOnClickListener {
            selectedMonthYear = null
            selectedMonth = null
            applyFiltersAndDrawMarkers()
        }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateBackToCurrentTab.run()
                }
            }
        )

        spotViewModel.currentSpots.observe(viewLifecycleOwner) { spots ->
            if (_binding == null) return@observe
            currentSpotsCache = spots
            applyFiltersAndDrawMarkers()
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
                updateProfileAvatarUI()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val isAdmin = UserSessionManager.isAdmin()
            if (_binding == null) return@launch
            binding.fabAdminPanel.visibility = if (isAdmin) View.VISIBLE else View.GONE
            binding.fabAdminPanel.setOnClickListener {
                requireActivity().findNavController(R.id.fragmentContainer).navigate(R.id.action_map_to_adminModeration)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val userId = UserSessionManager.getCurrentUserId(requireContext())
            if (!userId.isNullOrEmpty()) {
                DiaryFilterManager.loadMyCreatedSpotsMetadata(userId)
            }
        }
    }

    private fun updateBottomButtonForMode(mode: SpotViewModel.MapMode?) {
        if (_binding == null) return
        binding.btnDiary.visibility = View.VISIBLE
        if (mode == SpotViewModel.MapMode.PUBLIC_SPOTS) {
            binding.btnDiary.setImageResource(R.drawable.calendar_month_24dp_000000_fill0_wght400_grad0_opsz24)
        } else {
            binding.btnDiary.setImageResource(android.R.drawable.ic_menu_my_calendar)
        }
    }

    private fun showDiaryCalendar() {
        if (spotViewModel.mapMode.value != SpotViewModel.MapMode.MY_SPOTS) return

        FishingCalendarBottomSheet.newInstance().apply {
            onDateSelected = { dateMillis, spotsCount ->
                diaryFilterDateMillis = dateMillis
                applyFiltersAndDrawMarkers()

                _binding?.let {
                    Toast.makeText(
                        it.root.context,
                        "Показано точек за эту дату: $spotsCount",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            onDismiss = { /* фильтр не сбрасываем — сброс по чипу/смене режима */ }
        }.show(childFragmentManager, "diary_calendar")
    }

    private fun toggleMonthFilterPanel() {
        if (_binding == null) return
        if (binding.monthFilterPanel.visibility == View.VISIBLE) {
            binding.monthFilterPanel.visibility = View.GONE
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            // ✅ Сбрасываем кэш — чтобы новая публичная точка сразу появилась в фильтре
            PublicMonthFilterManager.clearCache()
            PublicMonthFilterManager.loadPublicSpotsMetadata()
            if (_binding == null) return@launch

            val months = PublicMonthFilterManager.getMonthsWithSpots()
            if (months.isEmpty()) {
                Toast.makeText(requireContext(), "Нет публичных точек за последние 2 года", Toast.LENGTH_SHORT).show()
                return@launch
            }

            if (selectedMonthYear == null || selectedMonth == null) {
                val now = Calendar.getInstance()
                selectedMonthYear = now.get(Calendar.YEAR)
                selectedMonth = now.get(Calendar.MONTH)
            }

            binding.monthFilterPanel.visibility = View.VISIBLE
            updateMonthLabel()
            applyFiltersAndDrawMarkers()
        }
    }

    private fun stepMonthFilter(delta: Int) {
        val y = selectedMonthYear ?: return
        val m = selectedMonth ?: return

        val months = PublicMonthFilterManager.getMonthsWithSpots()
        if (months.isEmpty()) return

        val minMonth = months.first()
        val now = Calendar.getInstance()
        val maxMonth = now.get(Calendar.YEAR) to now.get(Calendar.MONTH)

        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, delta)
        }
        var newY = cal.get(Calendar.YEAR)
        var newM = cal.get(Calendar.MONTH)

        if (newY < minMonth.first || (newY == minMonth.first && newM < minMonth.second)) {
            newY = minMonth.first
            newM = minMonth.second
        }
        if (newY > maxMonth.first || (newY == maxMonth.first && newM > maxMonth.second)) {
            newY = maxMonth.first
            newM = maxMonth.second
        }

        selectedMonthYear = newY
        selectedMonth = newM
        updateMonthLabel()
        applyFiltersAndDrawMarkers()
    }

    private fun updateMonthLabel() {
        val y = selectedMonthYear ?: return
        val m = selectedMonth ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val label = SimpleDateFormat("LLLL yyyy", Locale("ru")).format(cal.time)
        _binding?.tvMonthFilterLabel?.text = label.replaceFirstChar { it.uppercase() }
    }

    private fun applyFiltersAndDrawMarkers() {
        if (_binding == null) return

        val mode = spotViewModel.mapMode.value
        val filteredSpots: List<FishingSpot> = when {
            mode == SpotViewModel.MapMode.MY_SPOTS && diaryFilterDateMillis != null -> {
                val allowedIds = DiaryFilterManager.getSpotIdsForDate(diaryFilterDateMillis!!)
                currentSpotsCache.filter { it.documentId in allowedIds }
            }
            mode == SpotViewModel.MapMode.PUBLIC_SPOTS && selectedMonthYear != null && selectedMonth != null -> {
                val allowedIds = PublicMonthFilterManager.getSpotIdsForMonth(selectedMonthYear!!, selectedMonth!!)
                currentSpotsCache.filter { it.documentId in allowedIds }
            }
            else -> currentSpotsCache
        }

        if (mode == SpotViewModel.MapMode.MY_SPOTS && diaryFilterDateMillis != null) {
            binding.chipDiaryFilter.visibility = View.VISIBLE
            binding.tvFilterText.text = "📅 ${formatFilterDate(diaryFilterDateMillis!!)} • ${filteredSpots.size} точек"
        } else {
            binding.chipDiaryFilter.visibility = View.GONE
        }

        val showNoSpots = mode == SpotViewModel.MapMode.PUBLIC_SPOTS &&
                selectedMonthYear != null && selectedMonth != null &&
                filteredSpots.isEmpty()
        binding.tvNoSpotsInMonth.visibility = if (showNoSpots) View.VISIBLE else View.GONE

        drawMarkers(filteredSpots)
    }

    private fun formatFilterDate(timestampMillis: Long): String {
        return SimpleDateFormat("d MMMM", Locale("ru")).format(Date(timestampMillis))
    }

    private fun updateProfileAvatarUI() {
        if (_binding == null) return
        val userId = UserSessionManager.getCurrentUserId(requireContext())
        val cachedUrl = if (!userId.isNullOrEmpty()) ProfileCache.getAvatar(userId) else null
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

        // ✅ При возврате на карту (с модерации, создания точки и т.д.) сбрасываем фильтры,
        //    чтобы показывались все точки (дневник и публичные месяцы).
        diaryFilterDateMillis = null
        selectedMonthYear = null
        selectedMonth = null
        _binding?.let {
            it.monthFilterPanel.visibility = View.GONE
            it.tvNoSpotsInMonth.visibility = View.GONE
            it.chipDiaryFilter.visibility = View.GONE
        }
        applyFiltersAndDrawMarkers()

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
        if (hasPermission && lastUserLocation == null) startLocationTracking() else hideLoading()
    }

    private fun startLocationTracking() {
        if (_binding == null) return
        showLoading()
        locationOverlay?.enableMyLocation()
        binding.mapView.controller.setCenter(DEFAULT_POINT)
        binding.mapView.controller.setZoom(CITY_ZOOM)

        val timeoutRunnable = Runnable {
            if (_binding != null && !isLocationAlreadyShown) hideLoading()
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
            onClusterClick = { clusteredSpots -> showClusterBottomSheet(clusteredSpots) }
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