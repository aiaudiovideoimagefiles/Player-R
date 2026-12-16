
package com.playerr.media

import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class PlaylistAdapter(
    private val onPlay: (Int) -> Unit,
    private val onMove: (Int, Int) -> Unit,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<PlaylistAdapter.Holder>() {

    data class Entry(
        val uri: Uri,
        val name: String
    )

    private val items = mutableListOf<Entry>()

    inner class Holder(val row: LinearLayout) :
        RecyclerView.ViewHolder(row) {

        val name = TextView(row.context)
        val up = MaterialButton(row.context)
        val down = MaterialButton(row.context)
        val remove = MaterialButton(row.context)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): Holder {

        val row = LinearLayout(parent.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 4, 4, 4)
        }

        val holder = Holder(row)

        holder.name.textSize = 13f
        holder.name.maxLines = 2

        holder.up.text = "↑"
        holder.down.text = "↓"
        holder.remove.text = "×"

        holder.up.isAllCaps = false
        holder.down.isAllCaps = false
        holder.remove.isAllCaps = false

        row.addView(
            holder.name,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        row.addView(
            holder.up,
            LinearLayout.LayoutParams(48, 48)
        )

        row.addView(
            holder.down,
            LinearLayout.LayoutParams(48, 48)
        )

        row.addView(
            holder.remove,
            LinearLayout.LayoutParams(48, 48)
        )

        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {

        holder.name.text = items[position].name

        holder.name.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) onPlay(p)
        }

        holder.up.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p > 0) moveItem(p, p - 1)
        }

        holder.down.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION &&
                p < items.lastIndex
            ) moveItem(p, p + 1)
        }

        holder.remove.setOnClickListener {
            val p = holder.bindingAdapterPosition
            if (p != RecyclerView.NO_POSITION) {
                items.removeAt(p)
                notifyItemRemoved(p)
                onRemove(p)
            }
        }
    }

    override fun getItemCount(): Int = items.size

    fun addItem(uri: Uri, name: String) {
        items.add(Entry(uri, name))
        notifyItemInserted(items.lastIndex)
    }

    fun moveItem(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices) return

        val item = items.removeAt(from)
        items.add(to, item)

        notifyItemMoved(from, to)
        onMove(from, to)
    }

    fun clear() {
        items.clear()
        notifyDataSetChanged()
    }
}
