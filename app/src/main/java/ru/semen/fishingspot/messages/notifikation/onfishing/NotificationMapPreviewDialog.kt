package ru.semen.fishingspot.messages.notifikation.onfishing

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.DialogNotificationMapPreviewBinding

class NotificationMapPreviewDialog : BottomSheetDialogFragment() {

    private var _binding: DialogNotificationMapPreviewBinding? = null
    private val binding get() = _binding!!

    private var mapView: MapView? = null
    private var signalLat: Double = 0.0
    private var signalLon: Double = 0.0
    private var senderName: String = "Рыбак"

    companion object {
        private const val TAG = "MAP_PREVIEW_DIALOG"
        private const val ARG_LAT = "lat"
        private const val ARG_LON = "lon"
        private const val ARG_SENDER_NAME = "sender_name"

        fun newInstance(lat: Double, lon: Double, name: String): NotificationMapPreviewDialog {
            Log.d(TAG, "🟢 newInstance() вызван. lat=$lat, lon=$lon, name=$name")
            return NotificationMapPreviewDialog().apply {
                arguments = Bundle().apply {
                    putDouble(ARG_LAT, lat)
                    putDouble(ARG_LON, lon)
                    putString(ARG_SENDER_NAME, name)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "🟢 [LIFECYCLE] onCreate()")
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        Log.d(TAG, "🟢 [LIFECYCLE] onCreateView()")
        _binding = DialogNotificationMapPreviewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.d(TAG, "🟢 [LIFECYCLE] onViewCreated()")

        signalLat = arguments?.getDouble(ARG_LAT) ?: 0.0
        signalLon = arguments?.getDouble(ARG_LON) ?: 0.0
        senderName = arguments?.getString(ARG_SENDER_NAME) ?: "Рыбак"
        Log.d(TAG, "📦 Аргументы: lat=$signalLat, lon=$signalLon, name=$senderName")

        initMapAndUI()
    }

    private fun initMapAndUI() {
        Log.d(TAG, "🗺️ [MAP] initMapAndUI() START. mapView=${mapView != null}")

        if (mapView == null) {
            Log.d(TAG, "🗺️ [MAP] Создаём новый MapView")
            mapView = MapView(requireContext()).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                setBackgroundColor(Color.parseColor("#EAEFF5"))
            }
            binding.mapContainer.addView(mapView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        } else {
            Log.d(TAG, "🗺️ [MAP] MapView уже существует")
        }

        binding.btnCancelMapPreview.setOnClickListener {
            Log.d(TAG, "🔘 [CLICK] Кнопка 'Отмена'")
            dismiss()
        }

        binding.btnNavigateToSpot.apply {
            visibility = View.VISIBLE
            setOnClickListener {
                Log.d(TAG, "🔘 [CLICK] Кнопка 'Навигация'")
                val uri = Uri.parse("geo:${signalLat},${signalLon}?q=${signalLat},${signalLon}(${senderName})")
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (e: Exception) {
                    Log.e(TAG, "❌ [NAV] Ошибка: ${e.message}")
                    Toast.makeText(requireContext(), "Не удалось открыть карты", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.tvMapDialogTitle.text = "📍 $senderName сейчас здесь"

        mapView?.controller?.setCenter(GeoPoint(signalLat, signalLon))
        mapView?.controller?.setZoom(16.0)

        mapView?.overlays?.removeAll { it is Marker }
        val marker = Marker(mapView).apply {
            position = GeoPoint(signalLat, signalLon)
            setIcon(resources.getDrawable(R.drawable.metka4567, null))
            title = senderName
        }
        mapView?.overlays?.add(marker)
        mapView?.invalidate()
        Log.d(TAG, "🗺️ [MAP] initMapAndUI() END")
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        Log.d(TAG, "🟢 [LIFECYCLE] onCreateDialog()")
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.setOnShowListener {
            Log.d(TAG, "🟢 [LIFECYCLE] onShow() диалога")
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let { sheet ->
                val behavior = BottomSheetBehavior.from(sheet)

                val displayMetrics = resources.displayMetrics
                val twoThirdsHeight = (displayMetrics.heightPixels * 2 / 3).toInt()
                sheet.layoutParams.height = twoThirdsHeight
                sheet.requestLayout()

                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isDraggable = false
            }
        }
        return dialog
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "🟢 [LIFECYCLE] onResume()")
        mapView?.onResume()
    }

    override fun onPause() {
        Log.d(TAG, "🔴 [LIFECYCLE] onPause()")
        mapView?.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        Log.d(TAG, "🔴 [LIFECYCLE] onDestroyView()")
        mapView = null
        _binding = null
        super.onDestroyView()
    }
}