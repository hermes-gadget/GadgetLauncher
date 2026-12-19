package app.olauncher.ui

import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.View
import androidx.core.view.isVisible
import androidx.core.view.ViewCompat
import androidx.core.view.children
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.databinding.AdapterAppDrawerBinding
import app.olauncher.databinding.AdapterPrivateSpaceHeaderBinding
import app.olauncher.listener.OnSwipeTouchListener

internal data class DrawerEntry(
    val app: AppModel,
    val heading: String?,
    val indexed: Boolean,
    val privateSpace: Boolean
)

/** Always bind the committed snapshot. A pending search or profile change may be diffing. */
internal class AppDrawerAdapter(
    private val gravity: Int,
    private val click: (AppModel) -> Unit,
    private val options: (AppModel) -> Unit,
    private val swipe: (AppModel) -> Unit,
) : ListAdapter<DrawerEntry, AppDrawerAdapter.Row>(object : DiffUtil.ItemCallback<DrawerEntry>() {
    override fun areItemsTheSame(oldItem: DrawerEntry, newItem: DrawerEntry) = oldItem.app.ref == newItem.app.ref
    override fun areContentsTheSame(oldItem: DrawerEntry, newItem: DrawerEntry) = oldItem == newItem
}) {
    private var highlighted = -1
    private var preview: String? = null

    fun previewSection(target: String?, list: RecyclerView) {
        if (preview == target) return
        preview = target
        list.children.forEach { (list.getChildViewHolder(it) as? Row)?.visibility() }
    }

    override fun onViewAttachedToWindow(holder: Row) = holder.visibility()


    fun highlight(position: Int) {
        if (position == highlighted) return
        val old = highlighted
        highlighted = position
        if (old in currentList.indices) notifyItemChanged(old, HIGHLIGHT)
        if (position in currentList.indices) notifyItemChanged(position, HIGHLIGHT)
    }

    override fun getItemViewType(position: Int) =
        if (getItem(position).app is AppModel.PrivateSpaceHeader) R.layout.adapter_private_space_header
        else R.layout.adapter_app_drawer

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == R.layout.adapter_private_space_header) {
            val header = AdapterPrivateSpaceHeaderBinding.inflate(inflater, parent, false)
            Row(header.privateSpaceTitle, header.root)
        } else with(AdapterAppDrawerBinding.inflate(inflater, parent, false)) {
            Row(appTitle, root, sectionLabel)
        }
    }

    override fun onBindViewHolder(holder: Row, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == HIGHLIGHT }) holder.tint(position == highlighted)
        else onBindViewHolder(holder, position)
    }

    override fun onBindViewHolder(holder: Row, position: Int) {
        holder.bind(getItem(position))
        holder.tint(position == highlighted)
    }

    override fun onViewRecycled(holder: Row) {
        holder.title.cancelIcon()
    }

    inner class Row(val title: TextView, root: View, private val header: TextView? = null) : RecyclerView.ViewHolder(root) {
        private fun current() = currentList.getOrNull(bindingAdapterPosition)?.app

        fun visibility() {
            val item = currentList.getOrNull(bindingAdapterPosition)
            val visible = preview == null || item != null && item.indexed && section(item.app.appLabel) == preview
            itemView.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        }

        init {
            title.gravity = gravity or Gravity.CENTER_VERTICAL
            title.setOnClickListener { current()?.let(click) }
            title.setOnLongClickListener { current()?.let(options); true }
            title.setOnTouchListener(object : OnSwipeTouchListener(title.context, title) {
                override fun onSwipeRight() { current()?.let(swipe) }
            })
        }

        fun bind(entry: DrawerEntry) = with(title) {
            val ctx = context
            val app = entry.app
            header?.apply {
                text = entry.heading
                isVisible = !text.isNullOrBlank()
                setTextColor(ctx.highlight)
                ViewCompat.setAccessibilityHeading(this, true)
            }
            visibility()
            when (app) {
                is AppModel.PrivateSpaceHeader -> {
                    val action = if (app.isLocked) R.string.unlock_space else R.string.lock_space
                    text = ctx.getString(R.string.private_space_action, ctx.getString(R.string.private_space), ctx.getString(action))
                }
                is AppModel.Folder -> {
                    styleRow(app, 30)
                    showFolderIcon()
                    text = app.appLabel
                }
                else -> {
                    styleRow(app, 30)
                    text = app.choiceLabel()
                }
            }
            contentDescription = when {
                app is AppModel.Folder -> ctx.getString(R.string.folder_name, app.appLabel)
                entry.privateSpace -> ctx.getString(R.string.private_space) + ", " + app.appLabel
                else -> text
            }
        }

        fun tint(selected: Boolean) = with(title) {
            setTextColor(if (selected || header == null) context.highlight else context.ink)
        }
    }

    private companion object {
        const val HIGHLIGHT = "highlight"
    }
}
