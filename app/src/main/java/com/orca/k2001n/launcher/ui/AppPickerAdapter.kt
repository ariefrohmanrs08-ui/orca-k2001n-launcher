package com.orca.k2001n.launcher.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.orca.k2001n.launcher.R
import com.orca.k2001n.launcher.model.AppInfo

class AppPickerAdapter(
    private val apps: List<AppInfo>,
    private val onAppSelected: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppPickerAdapter.PickerViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PickerViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_picker, parent, false)
        return PickerViewHolder(view)
    }

    override fun onBindViewHolder(holder: PickerViewHolder, position: Int) {
        val app = apps[position]
        SquircleOutlineProvider.applyMask(holder.flIconSquircle, true)
        holder.ivIcon.setImageDrawable(app.icon)
        holder.tvLabel.text = app.label
        holder.tvPackage.text = app.packageName
        holder.itemView.setOnClickListener { onAppSelected(app) }
    }

    override fun getItemCount(): Int = apps.size

    class PickerViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val flIconSquircle: FrameLayout = itemView.findViewById(R.id.flPickerIconSquircle)
        val ivIcon: ImageView = itemView.findViewById(R.id.ivPickerIcon)
        val tvLabel: TextView = itemView.findViewById(R.id.tvPickerLabel)
        val tvPackage: TextView = itemView.findViewById(R.id.tvPickerPackage)
    }
}
