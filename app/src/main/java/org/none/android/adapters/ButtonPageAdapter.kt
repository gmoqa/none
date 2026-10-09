package org.none.android.adapters

import android.content.res.Configuration
import android.content.res.Resources
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.none.android.R
import org.none.android.models.ButtonConfig

/**
 * Adapter for ViewPager2 that displays pages of buttons
 * Each page fills its grid: 2x3 in portrait, 4x2 in landscape.
 */
class ButtonPageAdapter(
    private val buttonsPerPage: Int,
    private var allButtons: List<ButtonConfig> = emptyList(),
    private var isEditMode: Boolean = false,
    private val onButtonClick: (ButtonConfig) -> Unit,
    private val onDeleteClick: (ButtonConfig) -> Unit
) : RecyclerView.Adapter<ButtonPageAdapter.PageViewHolder>() {

    companion object {
        fun isLandscape(res: Resources) = res.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        fun columns(res: Resources) = if (isLandscape(res)) 4 else 2
        fun buttonsPerPage(res: Resources) = if (isLandscape(res)) 8 else 6
    }

    private val pages: List<List<ButtonConfig>>
        get() = allButtons.chunked(buttonsPerPage)

    inner class PageViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val recyclerView: RecyclerView = itemView.findViewById(R.id.recyclerViewPage)
        private var adapter: ButtonCardAdapter? = null

        fun bind(buttonsForPage: List<ButtonConfig>) {
            if (adapter == null) {
                adapter = ButtonCardAdapter(
                    buttonConfigs = buttonsForPage,
                    isEditMode = isEditMode,
                    onButtonClick = onButtonClick,
                    onDeleteClick = onDeleteClick
                )
                recyclerView.adapter = adapter

                recyclerView.layoutManager = GridLayoutManager(itemView.context, columns(itemView.resources))
            } else {
                adapter?.updateData(buttonsForPage)
                adapter?.setEditMode(isEditMode)
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.page_buttons, parent, false)
        return PageViewHolder(view)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        val pageButtons = if (position < pages.size) pages[position] else emptyList()
        holder.bind(pageButtons)
    }

    override fun getItemCount(): Int = if (allButtons.isEmpty()) 1 else pages.size

    fun updateData(newButtons: List<ButtonConfig>) {
        allButtons = newButtons
        notifyDataSetChanged()
    }

    fun setEditMode(editMode: Boolean) {
        isEditMode = editMode
        notifyDataSetChanged()
    }
}
