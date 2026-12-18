package ru.semen.fishingspot.diary.calendar

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch
import ru.semen.fishingspot.databinding.FragmentFishingCalendarBottomSheetBinding
import java.util.Calendar

class FishingCalendarBottomSheet : BottomSheetDialogFragment() {

    private var _binding: FragmentFishingCalendarBottomSheetBinding? = null
    private val binding get() = _binding!!

    var onDateSelected: ((selectedDateMillis: Long, spotsCount: Int) -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    private lateinit var adapter: CalendarAdapter

    private var displayYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    private var displayMonth: Int = Calendar.getInstance().get(Calendar.MONTH)

    private var yearsList: List<Int> = emptyList()
    private var isSettingSpinner: Boolean = false

    companion object {
        fun newInstance() = FishingCalendarBottomSheet()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentFishingCalendarBottomSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { dialogInterface ->
            val bottomSheet = (dialogInterface as? BottomSheetDialog)
                ?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isFitToContents = true
                it.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = CalendarAdapter { day ->
            val cal = Calendar.getInstance().apply {
                set(displayYear, displayMonth, day.dayNumber, 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            onDateSelected?.invoke(cal.timeInMillis, day.spotsCount)
            dismiss()
        }

        binding.rvCalendarDays.adapter = adapter

        binding.btnPrevMonth.setOnClickListener { stepMonth(-1) }
        binding.btnNextMonth.setOnClickListener { stepMonth(+1) }

        setupYearSpinner()

        updateHeaderText()
        loadCalendarData()
    }

    private fun stepMonth(delta: Int) {
        var m = displayMonth + delta
        if (m < 0) {
            m = 11
            displayYear--
        } else if (m > 11) {
            m = 0
            displayYear++
        }
        displayMonth = m
        syncSpinnerToYear()
        updateHeaderText()
        loadCalendarData()
    }

    private fun updateHeaderText() {
        _binding?.tvCurrentMonthYear?.text =
            getMonthName(displayMonth).replaceFirstChar { it.uppercase() }
    }

    private fun setupYearSpinner() {
        yearsList = (displayYear - 10..displayYear + 5).toList()
        val yearsAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, yearsList).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            binding.spinnerYear.adapter = it
        }

        syncSpinnerToYear()

        binding.spinnerYear.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: android.widget.AdapterView<*>?, p1: View?, pos: Int, id: Long) {
                if (isSettingSpinner) return
                val newYear = yearsList.getOrNull(pos) ?: return
                if (newYear != displayYear) {
                    displayYear = newYear
                    updateHeaderText()
                    loadCalendarData()
                }
            }
            override fun onNothingSelected(p0: android.widget.AdapterView<*>?) {}
        }
    }

    private fun syncSpinnerToYear() {
        val idx = yearsList.indexOf(displayYear)
        if (idx >= 0 && _binding != null) {
            isSettingSpinner = true
            binding.spinnerYear.setSelection(idx, false)
            isSettingSpinner = false
        }
    }

    private fun loadCalendarData() {
        viewLifecycleOwner.lifecycleScope.launch {
            val userId = ru.semen.fishingspot.utils.UserSessionManager.getCurrentUserId(requireContext())
            if (userId.isNullOrEmpty()) {
                adapter.submitList(emptyList())
                return@launch
            }

            // ✅ Сбрасываем кэш — чтобы всегда были свежие точки (включая только что созданные)
            DiaryFilterManager.clearCache()
            DiaryFilterManager.loadMyCreatedSpotsMetadata(userId)

            if (_binding == null) return@launch

            val realDays = DiaryFilterManager.getDaysForMonth(displayYear, displayMonth)
            adapter.submitList(realDays)
        }
    }

    private fun getMonthName(month: Int): String {
        val months = arrayOf("январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь")
        return months[month]
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onDismiss?.invoke()
    }
}