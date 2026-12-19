package ru.semen.fishingspot.messages.notifikation

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import ru.semen.fishingspot.databinding.DialogReplyToPlanBinding
import ru.semen.fishingspot.messages.MessagesViewModel
import ru.semen.fishingspot.messages.data.enums.ReplyType

class ReplyToPlanDialog : BottomSheetDialogFragment() {

    private var _binding: DialogReplyToPlanBinding? = null
    private val binding get() = _binding!!
    private var mapView: MapView? = null

    private val messagesViewModel: MessagesViewModel by activityViewModels()

    private var anchorId: String = ""
    private var anchorOwnerId: String = "" // ✅ НОВОЕ ПОЛЕ
    private var spotLat: Double = 0.0
    private var spotLon: Double = 0.0

    companion object {
        private const val ARG_ANCHOR_ID = "anchor_id"
        private const val ARG_ANCHOR_OWNER_ID = "anchor_owner_id" // ✅ НОВЫЙ АРГУМЕНТ
        private const val ARG_LAT = "lat"
        private const val ARG_LON = "lon"

        // ✅ ОБНОВЛЕННАЯ СИГНАТУРА: добавлен anchorOwnerId
        fun newInstance(anchorId: String, anchorOwnerId: String, lat: Double, lon: Double): ReplyToPlanDialog {
            return ReplyToPlanDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_ID, anchorId)
                    putString(ARG_ANCHOR_OWNER_ID, anchorOwnerId) // ✅ Передаем
                    putDouble(ARG_LAT, lat)
                    putDouble(ARG_LON, lon)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogReplyToPlanBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        anchorId = arguments?.getString(ARG_ANCHOR_ID) ?: run { dismiss(); return }
        anchorOwnerId = arguments?.getString(ARG_ANCHOR_OWNER_ID) ?: "" // ✅ Извлекаем
        spotLat = arguments?.getDouble(ARG_LAT) ?: 0.0
        spotLon = arguments?.getDouble(ARG_LON) ?: 0.0

        initMap()

        binding.btnCloseReply.setOnClickListener { dismiss() }

        binding.btnSendReply.setOnClickListener {
            val replyText = binding.etReplyText.text.toString().trim()
            if (replyText.isEmpty()) {
                binding.etReplyText.error = "Напишите ответ!"
                return@setOnClickListener
            }

            val replyType = if (replyText.lowercase().contains("хорошей") ||
                replyText.lowercase().contains("ни хвоста")) {
                ReplyType.WISH
            } else {
                ReplyType.ADVICE
            }

            // ✅ ПЕРЕДАЕМ anchorOwnerId В VIEWMODEL
            messagesViewModel.sendReply(
                anchorId = anchorId,
                anchorOwnerId = anchorOwnerId,
                replyType = replyType,
                replyText = replyText
            )

            Toast.makeText(requireContext(), "Ответ отправлен! 🎣", Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    private fun initMap() {
        mapView = MapView(requireContext()).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
        }
        binding.mapContainer.addView(mapView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val point = GeoPoint(spotLat, spotLon)
        mapView?.controller?.setCenter(point)
        mapView?.controller?.setZoom(16.0)

        val marker = Marker(mapView).apply {
            position = point
            title = "Место вопроса"
        }
        mapView?.overlays?.add(marker)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.window?.let { window ->
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return@setOnShowListener

            val behavior = BottomSheetBehavior.from(sheet)

            // Высота шторки: 85% экрана (было 2/3) — чтобы карта и поле ответа влезали целиком
            val initialHeight = (resources.displayMetrics.heightPixels * 85 / 100).toInt()
            sheet.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            sheet.minimumHeight = initialHeight
            sheet.requestLayout()

            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
            behavior.isDraggable = false

            ViewCompat.setOnApplyWindowInsetsListener(sheet) { view, insets ->
                val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
                val systemBarsInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                val bottomPadding = maxOf(imeInsets.bottom, systemBarsInsets.bottom)
                view.updatePadding(bottom = bottomPadding)
                insets
            }
        }
        return dialog
    }


    override fun onResume() { super.onResume(); mapView?.onResume() }
    override fun onPause() { mapView?.onPause(); super.onPause() }

    override fun onDestroyView() {
        mapView = null
        _binding = null
        super.onDestroyView()
    }
}