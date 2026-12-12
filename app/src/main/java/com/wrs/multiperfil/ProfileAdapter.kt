package com.wrs.multiperfil

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ProfileAdapter(
    private var items: List<Profile>,
    private val onClick: (Profile) -> Unit,
    private val onLongClick: (Profile, View) -> Unit
) : RecyclerView.Adapter<ProfileAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.txtName)
        val proxy: TextView = v.findViewById(R.id.txtProxy)
        val info: TextView = v.findViewById(R.id.txtInfo)
    }

    fun update(list: List<Profile>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_profile, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = items[position]
        holder.name.text = p.name
        holder.proxy.text = p.proxy?.let { "${it.type.uppercase()} · ${it.host}:${it.port}" }
            ?: "Sin proxy · IP directa"
        val fp = p.fingerprint
        holder.info.text = "${fp.screenW}x${fp.screenH} · ${fp.timezone} · ${fp.locale}"
        holder.itemView.setOnClickListener { onClick(p) }
        holder.itemView.setOnLongClickListener {
            onLongClick(p, holder.itemView)
            true
        }
    }
}
