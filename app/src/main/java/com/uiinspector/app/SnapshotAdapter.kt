package com.uiinspector.app

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.uiinspector.app.databinding.ItemSnapshotBinding

class SnapshotAdapter(
    private val onClick: (SnapshotStore.Item) -> Unit,
    private val onMore: (SnapshotStore.Item) -> Unit
) : RecyclerView.Adapter<SnapshotAdapter.VH>() {

    class VH(val b: ItemSnapshotBinding) : RecyclerView.ViewHolder(b.root)

    private var data: List<SnapshotStore.Item> = emptyList()
    private var labels: Map<String, String> = emptyMap()

    fun submit(list: List<SnapshotStore.Item>, labelMap: Map<String, String>) {
        data = list
        labels = labelMap
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemSnapshotBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = data.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val it = data[position]
        holder.b.title.text = "${labels[it.pkg] ?: it.pkg}  •  ${Util.fmtTime(it.millis)}"
        holder.b.subtitle.text = it.activity ?: "(screen class unknown)"
        holder.b.meta.text = "${it.nodes} nodes  •  ${Util.humanSize(it.size)}"
        holder.b.root.setOnClickListener { _ -> onClick(it) }
        holder.b.more.setOnClickListener { _ -> onMore(it) }
    }
}
