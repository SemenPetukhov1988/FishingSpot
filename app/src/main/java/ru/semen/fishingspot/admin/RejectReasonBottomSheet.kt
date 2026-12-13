package ru.semen.fishingspot.admin

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.BottomSheetRejectReasonBinding

class RejectReasonBottomSheet(
    private val onRejectConfirm: (reason: String) -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRejectReasonBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetRejectReasonBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Логика показа/скрытия поля для своего текста
        binding.radioGroupReasons.setOnCheckedChangeListener { _, checkedId ->
            if (checkedId == R.id.rbOther) {
                binding.layoutCustomReason.visibility = View.VISIBLE
            } else {
                binding.layoutCustomReason.visibility = View.GONE
            }
        }

        binding.btnConfirmReject.setOnClickListener {
            val checkedId = binding.radioGroupReasons.checkedRadioButtonId

            if (checkedId == -1) {
                Toast.makeText(requireContext(), "Выберите причину", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val reason = when (checkedId) {
                R.id.rbNotFishing -> "Точка сделана не на рыбалке"
                R.id.rbNotFishingPhoto -> "Фото не рыболовной тематики"
                R.id.rbOther -> {
                    val custom = binding.etCustomReason.text.toString().trim()
                    if (custom.isEmpty()) {
                        binding.layoutCustomReason.error = "Введите текст"
                        return@setOnClickListener
                    }
                    custom
                }
                else -> ""
            }

            onRejectConfirm(reason) // Возвращаем причину
            dismiss()
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}