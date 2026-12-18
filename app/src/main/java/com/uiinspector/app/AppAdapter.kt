package com.uiinspector.app

import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.uiinspector.app.databinding.ItemAppBinding

data class AppEntry(val label: String, val pkg: String, val icon: Drawable)

class AppAdapter(
    private var selected: String?,
    private val onClick: (AppEntry) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    class VH(val b: ItemAppBinding) : RecyclerView.ViewHolder(b.root)

    private var data: List<AppEntry> = emptyList()

    fun submit(list: List<AppEntry>) {
        data = list
        notifyDataSetChanged()
    }

    fun select(pkg: String?) {
        selected = pkg
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = data.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = data[position]
        holder.b.icon.setImageDrawable(e.icon)
        holder.b.label.text = e.label
        holder.b.pkg.text = e.pkg
        holder.b.check.visibility = if (e.pkg == selected) View.VISIBLE else View.INVISIBLE
        holder.b.root.setOnClickListener { onClick(e) }
    }
}
