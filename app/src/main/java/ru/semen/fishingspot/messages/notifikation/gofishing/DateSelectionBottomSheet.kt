package ru.semen.fishingspot.messages.notifikation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.BottomSheetDateSelectionBinding
import ru.semen.fishingspot.messages.data.enums.AnchorType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DateSelectionBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetDateSelectionBinding? = null
    private val binding get() = _binding!!

    private val calendar = Calendar.getInstance()
    private val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())

    // ✅ Защита от двойного navigate
    private var isNavigating = false

    companion object {
        const val ARG_DATE_MILLIS = "date_millis"
        const val ARG_ANCHOR_TYPE = "anchor_type"
        const val ARG_RECEIVER_ID = "receiver_id"

        fun newInstance(
            anchorType: AnchorType = AnchorType.GOING_FISHING,
            receiverId: String = "",
            selectedDateMillis: Long = System.currentTimeMillis()
        ): DateSelectionBottomSheet {
            return DateSelectionBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_TYPE, anchorType.value)
                    putString(ARG_RECEIVER_ID, receiverId)
                    putLong(ARG_DATE_MILLIS, selectedDateMillis)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetDateSelectionBinding.inflate(inflater, container, false)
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

        binding.btnConfirmDate.setOnClickListener {
            // ✅ Защита от двойного нажатия
            if (isNavigating) return@setOnClickListener

            // ✅ Текст обязателен
            val comment = binding.etGoingFishingComment.text?.toString()?.trim().orEmpty()
            if (comment.isEmpty()) {
                binding.etGoingFishingComment.error = "Напиши, что именно хочешь узнать!"
                binding.etGoingFishingComment.requestFocus()
                return@setOnClickListener
            }

            isNavigating = true

            val dateMillis = calendar.timeInMillis
            val anchorTypeValue = arguments?.getString(ARG_ANCHOR_TYPE) ?: run {
                isNavigating = false
                return@setOnClickListener
            }
            val receiverId = arguments?.getString(ARG_RECEIVER_ID) ?: run {
                isNavigating = false
                return@setOnClickListener
            }

            val bundle = Bundle().apply {
                putString(ARG_ANCHOR_TYPE, anchorTypeValue)
                putString(ARG_RECEIVER_ID, receiverId)
                putLong("planned_date_millis", dateMillis)
                // ✅ Передаём текст автора в SendFishingSignalFragment (он уже читает comment_text)
                putString("comment_text", comment)
            }

            findNavController().navigate(R.id.sendFishingSignalFragment, bundle)
            dismiss()
        }
    }

    private fun updateDateDisplay() {
        binding.tvSelectedDateDisplay.text = dateFormat.format(calendar.time)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}