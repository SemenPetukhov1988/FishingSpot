package ru.semen.fishingspot.diary.calendar

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ru.semen.fishingspot.R

data class CalendarDay(
    val dayNumber: Int,
    val spotsCount: Int = 0,
    val isToday: Boolean = false,
    val isSelected: Boolean = false
)

class CalendarAdapter(
    private val onDayClick: (CalendarDay) -> Unit
) : RecyclerView.Adapter<CalendarAdapter.DayViewHolder>() {

    private var days: List<CalendarDay> = emptyList()
    private var selectedDayIndex: Int = -1

    fun submitList(newDays: List<CalendarDay>) {
        days = newDays
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DayViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_calendar_day, parent, false)
        return DayViewHolder(view)
    }

    override fun onBindViewHolder(holder: DayViewHolder, position: Int) {
        holder.bind(days[position], position == selectedDayIndex)
        holder.itemView.setOnClickListener {
            selectedDayIndex = position
            notifyDataSetChanged()
            onDayClick(days[position])
        }
    }

    override fun getItemCount(): Int = days.size

    inner class DayViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvDayNumber: TextView = itemView.findViewById(R.id.tvDayNumber)
        private val flIndicator: FrameLayout = itemView.findViewById(R.id.flIndicator)
        private val ivBadgeBg: View = itemView.findViewById(R.id.ivBadgeBg)
        private val tvBadgeCount: TextView = itemView.findViewById(R.id.tvBadgeCount)
        private val viewDot: View = itemView.findViewById(R.id.viewDot)

        fun bind(day: CalendarDay, isSelected: Boolean) {
            tvDayNumber.text = day.dayNumber.toString()

            if (isSelected) {
                tvDayNumber.setBackgroundResource(R.drawable.bg_circle_blue_light)
                tvDayNumber.setTextColor(itemView.context.getColor(R.color.blue_active_icon))
            } else if (day.isToday) {
                tvDayNumber.setBackgroundResource(R.drawable.bg_circle_gray_light)
                tvDayNumber.setTextColor(itemView.context.getColor(android.R.color.black))
            } else {
                tvDayNumber.background = null
                tvDayNumber.setTextColor(itemView.context.getColor(android.R.color.black))
            }

            // ✅ Для любого количества > 0 — бейдж с цифрой (1, 2, ... 9+)
            if (day.spotsCount == 0) {
                flIndicator.visibility = View.GONE
                ivBadgeBg.visibility = View.GONE
                tvBadgeCount.visibility = View.GONE
                viewDot.visibility = View.GONE
            } else {
                flIndicator.visibility = View.VISIBLE
                ivBadgeBg.visibility = View.VISIBLE
                tvBadgeCount.visibility = View.VISIBLE
                tvBadgeCount.text = if (day.spotsCount > 9) "9+" else day.spotsCount.toString()
                viewDot.visibility = View.GONE
            }
        }
    }
}