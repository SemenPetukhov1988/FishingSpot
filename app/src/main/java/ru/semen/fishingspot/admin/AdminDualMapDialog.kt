package ru.semen.fishingspot.admin

import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.DialogAdminMapBinding

class AdminDualMapDialog : BottomSheetDialogFragment() {

    private var _binding: DialogAdminMapBinding? = null
    private val binding get() = _binding!!

    private var mapView: MapView? = null

    companion object {
        private const val ARG_SPOT_LAT = "spot_lat"
        private const val ARG_SPOT_LON = "spot_lon"
        private const val ARG_AUTHOR_LAT = "author_lat"
        private const val ARG_AUTHOR_LON = "author_lon"

        fun newInstance(
            spotLat: Double, spotLon: Double,
            authorLat: Double, authorLon: Double
        ): AdminDualMapDialog {
            return AdminDualMapDialog().apply {
                arguments = Bundle().apply {
                    putDouble(ARG_SPOT_LAT, spotLat)
                    putDouble(ARG_SPOT_LON, spotLon)
                    putDouble(ARG_AUTHOR_LAT, authorLat)
                    putDouble(ARG_AUTHOR_LON, authorLon)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogAdminMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val spotLat = arguments?.getDouble(ARG_SPOT_LAT) ?: 0.0
        val spotLon = arguments?.getDouble(ARG_SPOT_LON) ?: 0.0
        val authorLat = arguments?.getDouble(ARG_AUTHOR_LAT) ?: 0.0
        val authorLon = arguments?.getDouble(ARG_AUTHOR_LON) ?: 0.0

        initMap(spotLat, spotLon, authorLat, authorLon)

        binding.btnClose.setOnClickListener { dismiss() }
    }

    private fun initMap(spotLat: Double, spotLon: Double, authorLat: Double, authorLon: Double) {
        mapView = MapView(requireContext()).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
        }

        binding.mapContainer.addView(mapView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        // ✅ ЛОГИ ДЛЯ ПРОВЕРКИ
        Log.d("ADMIN_MAP", "Точка: $spotLat, $spotLon | Автор: $authorLat, $authorLon")

        // 1. Точка, где создан якорь (Синяя / Твоя иконка)
        val spotPoint = GeoPoint(spotLat, spotLon)
        val spotMarker = Marker(mapView).apply {
            position = spotPoint
            title = "Место точки"
            setIcon(resources.getDrawable(R.drawable.metka4567, null))
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }
        mapView?.overlays?.add(spotMarker)

        // 2. Точка, где был автор (Красная)
        // ✅ ПРОВЕРЯЕМ: если координаты не нулевые, рисуем маркер
        if (authorLat != 0.0 && authorLon != 0.0) {
            val authorPoint = GeoPoint(authorLat, authorLon)
            val authorMarker = Marker(mapView).apply {
                position = authorPoint
                title = "Автор был здесь"
                // ✅ ЯВНО СТАВИМ ИКОНКУ (стандартный маркер osmdroid)
                setIcon(resources.getDrawable(org.osmdroid.library.R.drawable.marker_default, null))
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            mapView?.overlays?.add(authorMarker)
            Log.d("ADMIN_MAP", "Маркер автора добавлен")
        } else {
            Log.e("ADMIN_MAP", "ОШИБКА: Координаты автора пустые (0.0)!")
        }

        // Центрируем карту
        if (authorLat != 0.0 && authorLon != 0.0) {
            mapView?.controller?.setCenter(GeoPoint(authorLat, authorLon))
        } else {
            mapView?.controller?.setCenter(GeoPoint(spotLat, spotLon))
        }
        mapView?.controller?.setZoom(16.0)

        // ✅ Принудительная перерисовка
        mapView?.invalidate()
    }
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                val height = (resources.displayMetrics.heightPixels * 0.8).toInt()
                it.layoutParams.height = height
                it.requestLayout()
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                // ✅ БЛОКИРУЕМ СВАЙП ВНИЗ
                behavior.isDraggable = false
                behavior.skipCollapsed = true
            }
        }
        return dialog
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        mapView?.onPause()
        super.onPause()
    }

    override fun onDestroyView() {
        mapView = null
        _binding = null
        super.onDestroyView()
    }
}