package ru.semen.fishingspot.messages.notifikation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.databinding.DialogJointTripReplyBinding
import ru.semen.fishingspot.messages.MessagesViewModel
import ru.semen.fishingspot.messages.data.enums.ReplyType

class JointTripReplyDialog : BottomSheetDialogFragment() {

    private var _binding: DialogJointTripReplyBinding? = null
    private val binding get() = _binding!!

    private val messagesViewModel: MessagesViewModel by activityViewModels()

    companion object {
        const val ARG_ANCHOR_ID = "anchor_id"
        const val ARG_ANCHOR_OWNER_ID = "anchor_owner_id"
        const val ARG_REPLY_TYPE = "reply_type"

        fun newInstance(
            anchorId: String,
            anchorOwnerId: String,
            replyType: ReplyType
        ): JointTripReplyDialog {
            return JointTripReplyDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_ID, anchorId)
                    putString(ARG_ANCHOR_OWNER_ID, anchorOwnerId)
                    putString(ARG_REPLY_TYPE, replyType.value)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = DialogJointTripReplyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnSendReply.setOnClickListener {
            val contact = binding.etContact.text?.toString()?.trim().orEmpty()
            if (contact.isEmpty()) {
                binding.etContact.error = "Укажите способ связи"
                binding.etContact.requestFocus()
                return@setOnClickListener
            }

            val anchorId = arguments?.getString(ARG_ANCHOR_ID) ?: return@setOnClickListener
            val anchorOwnerId = arguments?.getString(ARG_ANCHOR_OWNER_ID) ?: return@setOnClickListener
            val replyTypeValue = arguments?.getString(ARG_REPLY_TYPE) ?: return@setOnClickListener
            val replyType = ReplyType.fromString(replyTypeValue)

            messagesViewModel.sendReply(
                anchorId = anchorId,
                anchorOwnerId = anchorOwnerId,
                replyType = replyType,
                replyText = "",   // текст не обязателен для JOIN/TAKE
                contact = contact
            )

            Toast.makeText(requireContext(), "Отклик отправлен! 🎣", Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}