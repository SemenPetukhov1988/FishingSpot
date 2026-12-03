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

    companion object {
        const val ARG_DATE_MILLIS = "date_millis"
        const val ARG_ANCHOR_TYPE = "anchor_type"
        const val ARG_RECEIVER_ID = "receiver_id"

        // ✅ НОВАЯ СИГНАТУРА: принимает AnchorType и receiverId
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

        // Загружаем начальную дату
        val initialMillis = arguments?.getLong(ARG_DATE_MILLIS)?.takeIf { it > 0 }
            ?: System.currentTimeMillis()

        calendar.timeInMillis = initialMillis
        binding.calendarView.date = initialMillis
        updateDateDisplay()

        // Обработка выбора даты
        binding.calendarView.setOnDateChangeListener { _, year, month, dayOfMonth ->
            calendar.set(year, month, dayOfMonth)
            updateDateDisplay()
        }

        // Подтверждение выбора даты
        binding.btnConfirmDate.setOnClickListener {
            val dateMillis = calendar.timeInMillis
            val anchorTypeValue = arguments?.getString(ARG_ANCHOR_TYPE) ?: return@setOnClickListener
            val receiverId = arguments?.getString(ARG_RECEIVER_ID) ?: return@setOnClickListener

            // ✅ НАВИГАЦИЯ НА ЭКРАН КАРТЫ С НОВЫМИ ПАРАМЕТРАМИ
            val bundle = Bundle().apply {
                putString(ARG_ANCHOR_TYPE, anchorTypeValue)
                putString(ARG_RECEIVER_ID, receiverId)
                putLong("planned_date_millis", dateMillis)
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