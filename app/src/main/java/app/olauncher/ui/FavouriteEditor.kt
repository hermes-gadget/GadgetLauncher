package app.olauncher.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.data.Prefs.Favourite
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.showToast

/** Keep edits in memory until Done. Never include a hidden app's name or icon. */
internal class FavouriteEditor(private val home: HomeFragment, private val saved: () -> Unit) {
    private val ctx = home.requireContext()
    private val prefs = Prefs(ctx)
    private val sheet = AppListSheet(ctx, ::newFolder)
    private val drafts = linkedMapOf<AppModel.Folder, Set<String>>()
    private val original = (1..8).filter(prefs::hasFavourite)
        .map { Favourite(it, home.favourite(it)) }
    private val selected = original.toMutableList()
    private val count get() = sheet.heading
    private val search get() = sheet.search
    private val list get() = sheet.list
    private var rows = listOf<Favourite>()
    private val adapter = Choices()
    private val drag = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
        ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
    ) {
        override fun getDragDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
            if (search.text.isNotBlank() || viewHolder.bindingAdapterPosition !in selected.indices) return 0
            return super.getDragDirs(recyclerView, viewHolder)
        }

        override fun onMove(rv: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) =
            move(holder.bindingAdapterPosition, target.bindingAdapterPosition)

        override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit
    })

    private fun move(from: Int, to: Int): Boolean {
        if (search.text.isNotBlank() || from !in selected.indices || to !in selected.indices) return false
        selected.add(to, selected.removeAt(from))
        rows = selected + rows.drop(selected.size)
        adapter.notifyItemMoved(from, to)
        return true
    }

    private fun newFolder() {
        if (selected.size >= 8) return ctx.showToast("Deselect a favourite to make room")
        search.hideKeyboard()
        home.folders.promptName(drafts = drafts.keys) { folder ->
            home.chooseApps(folder.appLabel, home.apps, emptySet()) { members ->
                drafts[folder] = members
                toggle(Favourite(null, folder))
                list.scrollToPosition(0)
            }
        }
    }

    fun show() {
        drag.attachToRecyclerView(list)
        sheet.show(adapter, ::reload, done = {
            if (home.isResumed) {
                for ((folder, members) in drafts) {
                    if (selected.any { it.app == folder }) home.folders.save(folder, members)
                }
                prefs.saveFavourites(selected)
                if (drafts.isNotEmpty()) home.refreshIndex()
                saved()
            }
        }, onDismiss = { drag.attachToRecyclerView(null) })
    }

    private fun name(item: Favourite): String {
        val app = item.app ?: return "Unavailable favourite"
        return app.choiceLabel(item.previous?.let { prefs.getAppName(it) }?.ifBlank { null } ?: app.appLabel)
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        val amount = ctx.getString(R.string.favourites_selected, selected.size)
        count.text = if (selected.size > 1) ctx.getString(
            R.string.favourites_reorder_hint, amount, ctx.getString(R.string.reorder_favourites)
        ) else amount
        val refs = selected.mapNotNull { it.app?.ref }.toSet()
        val choices = (home.folders.all + drafts.keys + home.apps).filter { it.ref !in refs }.map { app ->
            original.firstOrNull { it.app?.ref == app.ref } ?: Favourite(null, app)
        }
        rows = (selected + choices).filter {
            search.text.isBlank() || appLabelMatches(name(it), search.text)
        }
        adapter.notifyDataSetChanged()
    }

    private fun toggle(item: Favourite) {
        if (!selected.remove(item)) {
            if (selected.size >= 8) return ctx.showToast("Deselect a favourite to make room")
            selected.add(item)
        }
        if (search.text.isNotEmpty()) {
            search.text.clear()
            search.hideKeyboard()
        } else reload()
    }

    @SuppressLint("ClickableViewAccessibility")
    private inner class Row(val box: LinearLayout) : RecyclerView.ViewHolder(box) {
        private val check = CheckBox(ctx).apply {
            isClickable = false
            isFocusable = false
            buttonTintList = android.content.res.ColorStateList.valueOf(ctx.accent)
        }
        private val label = TextView(ctx).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
        }
        private val handle = TextView(ctx).apply {
            text = "⠿"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(ctx.accent)
            contentDescription = ctx.getString(R.string.reorder_favourites)
            isFocusable = true
            ViewCompat.addAccessibilityAction(this, ctx.getString(R.string.favourite_move_up)) { _, _ ->
                move(bindingAdapterPosition, bindingAdapterPosition - 1)
            }
            ViewCompat.addAccessibilityAction(this, ctx.getString(R.string.favourite_move_down)) { _, _ ->
                move(bindingAdapterPosition, bindingAdapterPosition + 1)
            }
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) drag.startDrag(this@Row)
                false
            }
        }
        init {
            box.layoutParams = RecyclerView.LayoutParams(-1, -2)
            box.gravity = Gravity.CENTER_VERTICAL
            box.minimumHeight = ctx.px(56)
            box.addView(check, ctx.px(42), -2)
            box.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            box.addView(handle, ctx.px(48), ctx.px(48))
            box.setOnClickListener { rows.getOrNull(bindingAdapterPosition)?.let(::toggle) }
        }
        fun bind(item: Favourite) {
            val app = item.app
            check.isChecked = item in selected
            handle.isVisible = check.isChecked && search.text.isBlank()
            label.text = name(item)
            label.styleRow(app, 28, name(item))
            if (app is AppModel.Folder) label.showFolderIcon(28)
            label.contentDescription = if (app is AppModel.Folder) ctx.getString(R.string.folder_name, app.appLabel) else null
        }
        fun recycle() = label.cancelIcon()
    }

    private inner class Choices : RecyclerView.Adapter<Row>() {
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Row(LinearLayout(ctx))
        override fun getItemCount() = rows.size
        override fun onBindViewHolder(holder: Row, position: Int) = holder.bind(rows[position])
        override fun onViewRecycled(holder: Row) = holder.recycle()
    }
}
