package com.autoscroll.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.autoscroll.app.R
import com.autoscroll.app.data.TaskItem
import com.autoscroll.app.util.Format

class TaskAdapter(
    private val onEdit: (Int) -> Unit,
    private val onMoveUp: (Int) -> Unit,
    private val onMoveDown: (Int) -> Unit,
    private val onDelete: (Int) -> Unit
) : RecyclerView.Adapter<TaskAdapter.TaskViewHolder>() {

    private val items = mutableListOf<TaskItem>()

    fun submit(tasks: List<TaskItem>) {
        items.clear()
        items.addAll(tasks)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_task, parent, false)
        return TaskViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    inner class TaskViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val tvOrder: TextView = itemView.findViewById(R.id.tvOrder)
        private val ivIcon: ImageView = itemView.findViewById(R.id.ivIcon)
        private val tvName: TextView = itemView.findViewById(R.id.tvName)
        private val tvDetail: TextView = itemView.findViewById(R.id.tvDetail)
        private val btnUp: ImageButton = itemView.findViewById(R.id.btnUp)
        private val btnDown: ImageButton = itemView.findViewById(R.id.btnDown)
        private val btnDelete: ImageButton = itemView.findViewById(R.id.btnDelete)

        init {
            itemView.setOnClickListener { safePosition()?.let(onEdit) }
            btnUp.setOnClickListener { safePosition()?.let(onMoveUp) }
            btnDown.setOnClickListener { safePosition()?.let(onMoveDown) }
            btnDelete.setOnClickListener { safePosition()?.let(onDelete) }
        }

        private fun safePosition(): Int? =
            bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION }

        fun bind(task: TaskItem, position: Int) {
            tvOrder.text = (position + 1).toString()
            tvName.text = task.label
            tvDetail.text = "${Format.minutes(task.minutes)} · ${task.packageName}"
            val icon = AppIcons.load(itemView.context, task.packageName)
            if (icon != null) {
                ivIcon.setImageDrawable(icon)
            } else {
                ivIcon.setImageResource(R.drawable.ic_launcher)
            }
            btnUp.alpha = if (position == 0) 0.25f else 0.7f
            btnDown.alpha = if (position == itemCount - 1) 0.25f else 0.7f
        }
    }
}
