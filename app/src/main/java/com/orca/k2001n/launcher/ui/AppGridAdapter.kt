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

class AppGridAdapter(
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (AppInfo) -> Unit
) : RecyclerView.Adapter<AppGridAdapter.AppViewHolder>() {

    private var items: List<AppInfo> = emptyList()
    private var squircleMaskEnabled: Boolean = true

    fun submitList(apps: List<AppInfo>) {
        items = apps
        notifyDataSetChanged()
    }

    fun setSquircleMaskEnabled(enabled: Boolean) {
        if (squircleMaskEnabled == enabled) return
        squircleMaskEnabled = enabled
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_grid, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        val app = items[position]
        SquircleOutlineProvider.applyMask(holder.flIconSquircle, squircleMaskEnabled)
        val iconPadPx = if (squircleMaskEnabled) {
            (4 * holder.itemView.resources.displayMetrics.density).toInt()
        } else {
            0
        }
        holder.ivIcon.setPadding(iconPadPx, iconPadPx, iconPadPx, iconPadPx)
        holder.ivIcon.setImageDrawable(app.icon)
        holder.tvName.text = app.label

        holder.itemView.setOnClickListener { onAppClick(app) }
        holder.itemView.setOnLongClickListener {
            onAppLongClick(app)
            true
        }
    }

    override fun getItemCount(): Int = items.size

    class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val flIconSquircle: FrameLayout = itemView.findViewById(R.id.flAppIconSquircle)
        val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        val tvName: TextView = itemView.findViewById(R.id.tvAppName)
    }
}
