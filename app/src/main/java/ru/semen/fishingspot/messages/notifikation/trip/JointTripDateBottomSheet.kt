package ru.semen.fishingspot.messages.notifikation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.BottomSheetJointTripDateBinding
import ru.semen.fishingspot.messages.data.enums.AnchorType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class JointTripDateBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetJointTripDateBinding? = null
    private val binding get() = _binding!!

    private val calendar = Calendar.getInstance()
    private val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale.getDefault())

    private var isNavigating = false

    companion object {
        const val ARG_ANCHOR_TYPE = "anchor_type"
        const val ARG_RECEIVER_ID = "receiver_id"
        const val ARG_DATE_MILLIS = "date_millis"

        fun newInstance(
            anchorType: AnchorType = AnchorType.JOINT_TRIP,
            receiverId: String = "",
            selectedDateMillis: Long = System.currentTimeMillis()
        ): JointTripDateBottomSheet {
            return JointTripDateBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_TYPE, anchorType.value)
                    putString(ARG_RECEIVER_ID, receiverId)
                    putLong(ARG_DATE_MILLIS, selectedDateMillis)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetJointTripDateBinding.inflate(inflater, container, false)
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

        binding.btnNext.setOnClickListener {
            if (isNavigating) return@setOnClickListener

            // ✅ Контакт обязателен
            val contact = binding.etContact.text?.toString()?.trim().orEmpty()
            if (contact.isEmpty()) {
                binding.etContact.error = "Укажите способ связи"
                binding.etContact.requestFocus()
                return@setOnClickListener
            }

            // ✅ Роль обязательна
            val role = when (binding.rgJointRole.checkedRadioButtonId) {
                R.id.rbTake -> "take"
                R.id.rbJoin -> "join"
                else -> {
                    binding.rgJointRole.requestFocus()
                    return@setOnClickListener
                }
            }

            isNavigating = true

            val comment = binding.etJointComment.text?.toString()?.trim().orEmpty()
            val dateMillis = calendar.timeInMillis
            val anchorTypeValue = arguments?.getString(ARG_ANCHOR_TYPE) ?: AnchorType.JOINT_TRIP.value
            val receiverId = arguments?.getString(ARG_RECEIVER_ID) ?: ""

            val bundle = Bundle().apply {
                putString(ARG_ANCHOR_TYPE, anchorTypeValue)
                putString(ARG_RECEIVER_ID, receiverId)
                putLong("planned_date_millis", dateMillis)
                if (comment.isNotEmpty()) putString("comment_text", comment)
                putString("joint_role", role)
                putString("contact", contact)
            }

            findNavController().navigate(R.id.sendFishingSignalFragment, bundle)
            dismiss()
        }
    }

    private fun updateDateDisplay() {
        binding.tvSelectedDateDisplay.text = dateFormat.format(calendar.time)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}