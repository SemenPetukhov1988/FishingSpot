package ru.semen.fishingspot.profile_avatar

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import ru.semen.fishingspot.R
import ru.semen.fishingspot.friends.FriendsRepository
import ru.semen.fishingspot.utils.loadUserAvatar

data class FriendSheetItem(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val status: FriendsRepository.FriendRequestStatus,
    val isOwnProfile: Boolean
)

class FriendSheetAdapter(
    private val onAddFriendClick: (userId: String, userName: String) -> Unit,
    private val onAcceptClick: (userId: String, messageId: String) -> Unit,
    private val onRemoveClick: (userId: String, userName: String) -> Unit
) : RecyclerView.Adapter<FriendSheetAdapter.VH>() {

    private var items: List<FriendSheetItem> = emptyList()

    fun submitList(newList: List<FriendSheetItem>) {
        items = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_friend_sheet, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.ivAvatar.loadUserAvatar(item.avatarUrl, item.id)
        holder.tvName.text = item.name.ifEmpty { "Рыбак" }

        // По умолчанию
        holder.btnAction.isEnabled = true
        holder.btnAction.alpha = 1f

        if (item.isOwnProfile) {
            // Свой профиль: мои друзья → «Убрать»
            holder.btnAction.text = "Убрать"
            holder.btnAction.setBackgroundColor(holder.itemView.context.getColor(R.color.blue_active_icon))
            holder.btnAction.setOnClickListener {
                onRemoveClick(item.id, item.name)
            }
        } else {
            // Чужой профиль: по статусу
            when (item.status) {
                is FriendsRepository.FriendRequestStatus.Friend -> {
                    holder.btnAction.text = "Уже в друзьях"
                    holder.btnAction.isEnabled = false
                    holder.btnAction.alpha = 0.5f
                    holder.btnAction.setOnClickListener(null)
                }
                is FriendsRepository.FriendRequestStatus.Outgoing -> {
                    holder.btnAction.text = "Заявка отправлена"
                    holder.btnAction.isEnabled = false
                    holder.btnAction.alpha = 0.5f
                    holder.btnAction.setOnClickListener(null)
                }
                is FriendsRepository.FriendRequestStatus.Incoming -> {
                    holder.btnAction.text = "Принять"
                    holder.btnAction.setOnClickListener {
                        onAcceptClick(item.id, (item.status as FriendsRepository.FriendRequestStatus.Incoming).messageId)
                    }
                }
                is FriendsRepository.FriendRequestStatus.None -> {
                    holder.btnAction.text = "Добавить"
                    holder.btnAction.setOnClickListener {
                        onAddFriendClick(item.id, item.name)
                    }
                }
            }
        }
    }

    override fun getItemCount() = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val ivAvatar: ShapeableImageView = view.findViewById(R.id.ivFriendAvatar)
        val tvName: TextView = view.findViewById(R.id.tvFriendName)
        val btnAction: MaterialButton = view.findViewById(R.id.btnFriendAction)
    }
}