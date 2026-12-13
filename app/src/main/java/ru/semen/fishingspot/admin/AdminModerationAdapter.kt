package ru.semen.fishingspot.admin

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import ru.semen.fishingspot.R
import ru.semen.fishingspot.databinding.ItemAdminSpotBinding
import ru.semen.fishingspot.map.point.data.FishingSpot

class AdminModerationAdapter(
    private val onApproveClick: (String) -> Unit,
    private val onRejectClick: (FishingSpot) -> Unit, // ✅ Передаем объект
    private val onShowMapClick: (FishingSpot) -> Unit // ✅ Передаем объект
) : ListAdapter<FishingSpot, AdminModerationAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAdminSpotBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemAdminSpotBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(spot: FishingSpot) {
            binding.tvSpotName.text = spot.name
            binding.tvAuthor.text = "Автор: ${spot.authorName}"
            binding.tvDescription.text = spot.description.ifEmpty { "Нет описания" }

            if (spot.photoUrl.isNullOrEmpty()) {
                binding.ivSpotPhoto.setImageResource(R.drawable.add_a_photo_24dp_000000_fill0_wght400_grad0_opsz24__1_)
            } else {
                Glide.with(binding.root)
                    .load(spot.photoUrl)
                    .into(binding.ivSpotPhoto)
            }

            binding.btnShowMap.setOnClickListener {
                onShowMapClick(spot) // ✅ Передаем spot
            }

            binding.btnApprove.setOnClickListener { onApproveClick(spot.documentId) }
            binding.btnReject.setOnClickListener { onRejectClick(spot) } // ✅ Передаем spot
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<FishingSpot>() {
        override fun areItemsTheSame(oldItem: FishingSpot, newItem: FishingSpot) = oldItem.documentId == newItem.documentId
        override fun areContentsTheSame(oldItem: FishingSpot, newItem: FishingSpot) = oldItem == newItem
    }
}