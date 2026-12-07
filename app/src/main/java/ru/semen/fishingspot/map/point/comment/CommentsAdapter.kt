package ru.semen.fishingspot.map.point.comment

import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.imageview.ShapeableImageView
import ru.semen.fishingspot.R
import ru.semen.fishingspot.utils.loadUserAvatar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CommentsAdapter(
    private val onReplyClick: ((Comment) -> Unit)? = null,
    private val highlightCommentId: String? = null // ✅ НОВЫЙ ПАРАМЕТР ДЛЯ ПОДСВЕТКИ
) : RecyclerView.Adapter<CommentsAdapter.CommentViewHolder>() {

    private var items: List<Comment> = emptyList()

    fun submitList(newList: List<Comment>) {
        items = newList
        notifyDataSetChanged()
    }

    class CommentViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivAuthorAvatar: ShapeableImageView = view.findViewById(R.id.ivAuthorAvatar)
        val tvAuthorName: TextView = view.findViewById(R.id.tvAuthorName)
        val tvReviewDate: TextView = view.findViewById(R.id.tvReviewDate)
        val tvReviewText: TextView = view.findViewById(R.id.tvReviewText)
        val tvReplyButton: TextView = view.findViewById(R.id.tvReplyButton)

        // Элементы для стиля VK
        val contentContainer: LinearLayout = view.findViewById(R.id.contentContainer)
        val viewThreadLine: View = view.findViewById(R.id.viewThreadLine)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CommentViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_review, parent, false)
        return CommentViewHolder(view)
    }

    override fun onBindViewHolder(holder: CommentViewHolder, position: Int) {
        val comment = items[position]
        val parentComment = items.find { it.id == comment.parentId }

        // Загрузка аватарки
        holder.ivAuthorAvatar.loadUserAvatar(comment.authorAvatarUrl, comment.userId)
        holder.tvAuthorName.text = comment.userName.ifEmpty { "Рыбак" }

        val dateFormat = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
        holder.tvReviewDate.text = dateFormat.format(Date(comment.createdAt))

        // Логика отображения ответа (VK STYLE)
        if (parentComment != null) {
            val marginPx = (48 * holder.itemView.context.resources.displayMetrics.density).toInt()
            val params = holder.contentContainer.layoutParams as? ViewGroup.MarginLayoutParams
            params?.marginStart = marginPx
            holder.contentContainer.layoutParams = params

            holder.viewThreadLine.visibility = View.VISIBLE

            val targetName = parentComment.userName.ifEmpty { "Рыбак" }
            val fullText = "$targetName, ${comment.text}"

            val spannable = SpannableString(fullText)
            val colorBlue = Color.parseColor("#0288D1")
            spannable.setSpan(
                ForegroundColorSpan(colorBlue),
                0,
                targetName.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            holder.tvReviewText.text = spannable

        } else {
            val params = holder.contentContainer.layoutParams as? ViewGroup.MarginLayoutParams
            params?.marginStart = 0
            holder.contentContainer.layoutParams = params
            holder.viewThreadLine.visibility = View.GONE
            holder.tvReviewText.text = comment.text
        }

        // ✅ ЛОГИКА ПОДСВЕТКИ И АВТОМАТИЧЕСКОГО ИСЧЕЗНОВЕНИЯ ФОНА
        if (comment.id == highlightCommentId) {
            // Устанавливаем светло-синий фон (как в VK)
            holder.itemView.setBackgroundColor(Color.parseColor("#E3F2FD"))

            // Через 2 секунды плавно возвращаем прозрачный фон
            holder.itemView.postDelayed({
                // Проверяем, что ViewHolder всё ещё существует и не переразметился
                if (holder.bindingAdapterPosition == position) {
                    holder.itemView.setBackgroundColor(Color.TRANSPARENT)
                }
            }, 2000L)
        } else {
            // Гарантируем прозрачный фон для всех остальных элементов
            // (важно из-за переиспользования ViewHolder'ов)
            holder.itemView.setBackgroundColor(Color.TRANSPARENT)
        }

        holder.tvReplyButton.setOnClickListener {
            onReplyClick?.invoke(comment)
        }
    }

    override fun getItemCount() = items.size
}