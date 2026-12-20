package ru.semen.fishingspot.messages.notifikation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.BottomSheetAnchorCommentBinding
import ru.semen.fishingspot.messages.data.enums.AnchorType

class AnchorCommentBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAnchorCommentBinding? = null
    private val binding get() = _binding!!

    companion object {
        private const val ARG_ANCHOR_TYPE = "anchor_type"
        private const val ARG_RECEIVER_ID = "receiver_id"

        fun newInstance(anchorType: AnchorType, receiverId: String): AnchorCommentBottomSheet {
            return AnchorCommentBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_TYPE, anchorType.value)
                    putString(ARG_RECEIVER_ID, receiverId)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAnchorCommentBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val anchorTypeValue = arguments?.getString(ARG_ANCHOR_TYPE) ?: AnchorType.ON_FISHING.value
        val receiverId = arguments?.getString(ARG_RECEIVER_ID) ?: ""

        binding.btnNext.setOnClickListener {
            val comment = binding.etAnchorComment.text?.toString()?.trim().orEmpty()

            val bundle = Bundle().apply {
                putString("anchor_type", anchorTypeValue)
                putString("receiver_id", receiverId)
                if (comment.isNotEmpty()) {
                    putString("comment_text", comment)
                }
            }

            dismiss()
            findNavController().navigate(R.id.sendFishingSignalFragment, bundle)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}