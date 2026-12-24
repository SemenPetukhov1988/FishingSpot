package ru.semen.fishingspot.messages.notifikation

import android.Manifest
import android.app.Dialog
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.databinding.BottomSheetRecommendDateBinding
import ru.semen.fishingspot.messages.MessagesViewModel
import ru.semen.fishingspot.messages.data.enums.AnchorType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class RecommendSpotDateBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRecommendDateBinding? = null
    private val binding get() = _binding!!

    private val messagesViewModel: MessagesViewModel by activityViewModels()

    private val calendar = Calendar.getInstance()
    private val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())

    companion object {
        const val ARG_ANCHOR_TYPE = "anchor_type"
        const val ARG_RECEIVER_ID = "receiver_id"
        const val ARG_DATE_MILLIS = "date_millis"

        fun newInstance(
            anchorType: AnchorType = AnchorType.REQUEST_SPOT,
            receiverId: String = "",
            selectedDateMillis: Long = System.currentTimeMillis()
        ): RecommendSpotDateBottomSheet {
            return RecommendSpotDateBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_TYPE, anchorType.value)
                    putString(ARG_RECEIVER_ID, receiverId)
                    putLong(ARG_DATE_MILLIS, selectedDateMillis)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetRecommendDateBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val initialMillis = arguments?.getLong(ARG_DATE_MILLIS)?.takeIf { it > 0 }
            ?: System.currentTimeMillis()

        calendar.timeInMillis = initialMillis
        binding.calendarView.date = initialMillis
        updateDateDisplay()

        binding.calendarView.setOnDateChangeListener { _, year, month, dayOfMonth ->
            calendar.set(year, month, dayOfMonth)
            updateDateDisplay()
        }

        binding.btnSendRequest.setOnClickListener {
            val comment = binding.etSpotRequestComment.text.toString().trim()

            if (comment.isEmpty()) {
                binding.etSpotRequestComment.error = "Напиши, что именно ищешь!"
                binding.etSpotRequestComment.requestFocus()
                return@setOnClickListener
            }

            val anchorTypeValue = arguments?.getString(ARG_ANCHOR_TYPE) ?: return@setOnClickListener
            val receiverId = arguments?.getString(ARG_RECEIVER_ID) ?: return@setOnClickListener
            val dateMillis = calendar.timeInMillis

            // ✅ Карта НЕ нужна — сразу создаём якорь (спрашиваем место)
            val contentText = comment

            // ✅ Для "всему сообществу" — радиус от текущей геолокации
            var lat = 0.0
            var lon = 0.0
            if (receiverId == "community") {
                val loc = getLastKnownLocation()
                if (loc != null) {
                    lat = loc.first
                    lon = loc.second
                }
            }

            messagesViewModel.createAnchor(
                type = AnchorType.REQUEST_SPOT,
                contentText = contentText,
                lat = lat,
                lon = lon,
                plannedDate = dateMillis,
                receiverId = receiverId
            )

            Toast.makeText(requireContext(), "Запрос отправлен! 🎣", Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    /** ✅ Последняя известная геолокация (для радиуса при "всему сообществу"). */
    private fun getLastKnownLocation(): Pair<Double, Double>? {
        val permission = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(requireContext(), permission) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return try {
            val lm = requireContext().getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val providers = lm.getProviders(true)
            var best: android.location.Location? = null
            for (provider in providers) {
                val loc = lm.getLastKnownLocation(provider) ?: continue
                if (best == null || loc.accuracy < best.accuracy) best = loc
            }
            best?.let { it.latitude to it.longitude }
        } catch (e: Exception) {
            null
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, false)
        }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return@setOnShowListener

            val behavior = BottomSheetBehavior.from(sheet)

            val initialHeight = (resources.displayMetrics.heightPixels * 85 / 100).toInt()
            sheet.layoutParams.height = initialHeight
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

    private fun updateDateDisplay() {
        binding.tvSelectedDateDisplay.text = dateFormat.format(calendar.time)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}