package ru.semen.fishingspot.messages.notifikation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import ru.semen.fishingspot.databinding.DialogAnchorReplyBinding
import ru.semen.fishingspot.messages.MessagesViewModel
import ru.semen.fishingspot.messages.data.enums.ReplyType

class AnchorReplyDialog : BottomSheetDialogFragment() {

    private var _binding: DialogAnchorReplyBinding? = null
    private val binding get() = _binding!!

    private val messagesViewModel: MessagesViewModel by activityViewModels()

    companion object {
        const val ARG_ANCHOR_ID = "anchor_id"
        const val ARG_ANCHOR_OWNER_ID = "anchor_owner_id"
        const val ARG_PARENT_REPLY_ID = "parent_reply_id"
        const val ARG_PARENT_SENDER_NAME = "parent_sender_name"   // ✅ НОВЫЙ

        fun newInstance(
            anchorId: String,
            anchorOwnerId: String,
            parentReplyId: String,
            parentSenderName: String = ""   // ✅ НОВЫЙ
        ): AnchorReplyDialog {
            return AnchorReplyDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_ANCHOR_ID, anchorId)
                    putString(ARG_ANCHOR_OWNER_ID, anchorOwnerId)
                    putString(ARG_PARENT_REPLY_ID, parentReplyId)
                    putString(ARG_PARENT_SENDER_NAME, parentSenderName)
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = DialogAnchorReplyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // ✅ Заголовок «Ответ: {имя}»
        val parentSenderName = arguments?.getString(ARG_PARENT_SENDER_NAME)?.trim().orEmpty()
        binding.tvTitle.text = if (parentSenderName.isNotEmpty()) {
            "Ответ: $parentSenderName"
        } else {
            "Ответить на сообщение"
        }

        binding.btnSendReply.setOnClickListener {
            val text = binding.etReplyText.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) {
                binding.etReplyText.error = "Напишите ответ"
                binding.etReplyText.requestFocus()
                return@setOnClickListener
            }

            val anchorId = arguments?.getString(ARG_ANCHOR_ID) ?: return@setOnClickListener
            val anchorOwnerId = arguments?.getString(ARG_ANCHOR_OWNER_ID) ?: return@setOnClickListener
            val parentReplyId = arguments?.getString(ARG_PARENT_REPLY_ID) ?: return@setOnClickListener

            messagesViewModel.sendReply(
                anchorId = anchorId,
                anchorOwnerId = anchorOwnerId,
                replyType = ReplyType.ADVICE,
                replyText = text,
                parentReplyId = parentReplyId
            )

            Toast.makeText(requireContext(), "Ответ отправлен! 🎣", Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}