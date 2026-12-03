package ru.semen.fishingspot.messages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.databinding.BottomSheetSignalTypeBinding
import ru.semen.fishingspot.messages.data.enums.AnchorType
import ru.semen.fishingspot.messages.friends.RecipientSelectionBottomSheet

class SignalTypeBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetSignalTypeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSignalTypeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ✅ Кнопки теперь передают только AnchorType
        binding.btnOnFishing.setOnClickListener {
            dismiss()
            openRecipientSheet(AnchorType.ON_FISHING)
        }

        binding.btnGoingFishing.setOnClickListener {
            dismiss()
            openRecipientSheet(AnchorType.GOING_FISHING)
        }

        binding.btnRequestSpot.setOnClickListener {
            dismiss()
            openRecipientSheet(AnchorType.REQUEST_SPOT)
        }
    }

    private fun openRecipientSheet(anchorType: AnchorType) {
        if (parentFragmentManager.findFragmentByTag("recipient_sheet") != null) return

        // ⚠️ ВАЖНО: RecipientSelectionBottomSheet должен быть обновлен
        // (см. код ниже), чтобы принимать anchorType вместо старых параметров
        RecipientSelectionBottomSheet.newInstance(anchorType)
            .show(parentFragmentManager, "recipient_sheet")
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}