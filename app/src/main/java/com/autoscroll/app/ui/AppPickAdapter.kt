package com.autoscroll.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.autoscroll.app.R

class AppPickAdapter(
    private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<AppPickAdapter.PickViewHolder>() {

    data class Entry(val packageName: String, val label: String)

    private val all = mutableListOf<Entry>()
    private val visible = mutableListOf<Entry>()
    private val selected = linkedSetOf<String>()
    private var query = ""

    fun submit(entries: List<Entry>) {
        all.clear()
        all.addAll(entries)
        applyFilter()
    }

    fun setQuery(text: String) {
        val next = text.trim()
        if (next == query) return
        query = next
        applyFilter()
    }

    fun selectedPackages(): ArrayList<String> = ArrayList(selected)

    private fun applyFilter() {
        val q = query.lowercase()
        visible.clear()
        if (q.isEmpty()) {
            visible.addAll(all)
        } else {
            visible.addAll(all.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) })
        }
        notifyDataSetChanged()
        onSelectionChanged(selected.size)
    }

    override fun getItemCount(): Int = visible.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PickViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_pick, parent, false)
        return PickViewHolder(view)
    }

    override fun onBindViewHolder(holder: PickViewHolder, position: Int) {
        holder.bind(visible[position])
    }

    inner class PickViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val checkBox: CheckBox = itemView.findViewById(R.id.cbPick)
        private val icon: ImageView = itemView.findViewById(R.id.ivApp)
        private val label: TextView = itemView.findViewById(R.id.tvLabel)
        private val pkg: TextView = itemView.findViewById(R.id.tvPkg)

        fun bind(entry: Entry) {
            label.text = entry.label
            pkg.text = entry.packageName
            val drawable = AppIcons.load(itemView.context, entry.packageName)
            if (drawable != null) {
                icon.setImageDrawable(drawable)
            } else {
                icon.setImageResource(R.drawable.ic_launcher)
            }

            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = selected.contains(entry.packageName)
            checkBox.setOnCheckedChangeListener { _, checked ->
                if (checked) selected.add(entry.packageName) else selected.remove(entry.packageName)
                onSelectionChanged(selected.size)
            }

            itemView.setOnClickListener { checkBox.isChecked = !checkBox.isChecked }
        }
    }
}
