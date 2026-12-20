package app.olauncher.ui

import android.annotation.SuppressLint
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.Prefs.Favourite
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.showToast

/** Keep edits in memory until Done. Never include a hidden app's name or icon. */
internal class FavouriteEditor(private val owner: LauncherFragment, private val saved: () -> Unit = {}) {
    private val ctx = owner.requireContext()
    private val prefs = Prefs(ctx).apply { expireFavourites() }
    private val sheet = AppListSheet(ctx, ::newFolder)
    private val drafts = linkedMapOf<AppModel.Folder, Set<String>>()
    private val original = (1..Constants.MAX_FAVOURITES).filter(prefs::hasFavourite)
        .mapTo(mutableListOf()) { Favourite(it, owner.favourite(it)) }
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
        if (selected.size >= Constants.MAX_FAVOURITES) return ctx.showToast("Deselect a favourite to make room")
        search.hideKeyboard()
        owner.folderEditor.promptName(drafts = drafts.keys) { folder ->
            owner.chooseApps(folder.appLabel, owner.apps, emptySet()) { members ->
                drafts[folder] = members
                toggle(Favourite(null, folder))
                list.scrollToPosition(0)
            }
        }
    }

    fun show() {
        drag.attachToRecyclerView(list)
        // The first scan can finish while this sheet is open. Resolve any
        // existing slots without discarding edits or clearing the search.
        val catalogue = owner.appCatalogue
        val initialScan = object : Observer<List<AppModel>> {
            override fun onChanged(value: List<AppModel>) {
                if (value.isNotEmpty()) catalogue.removeObserver(this)
                fun resolve(item: Favourite) = if (item.previous != null && item.app == null)
                    item.copy(app = owner.favourite(item.previous)) else item
                original.replaceAll(::resolve)
                selected.replaceAll(::resolve)
                reload()
                sheet.empty.setText(R.string.no_matching_apps)
                sheet.empty.isVisible = rows.isEmpty()
            }
        }
        if (catalogue.value == null) sheet.empty.setText(R.string.loading_apps)
        sheet.show(adapter, ::reload, done = {
            if (owner.isResumed) {
                for ((folder, members) in drafts) {
                    if (selected.any { it.app == folder }) owner.folderEditor.save(folder, members)
                }
                owner.changeFavourites("Favourites updated") {
                    prefs.saveFavourites(selected)
                    prefs.expireFavourites()
                }
                saved()
            }
        }, onDismiss = {
            catalogue.removeObserver(initialScan)
            drag.attachToRecyclerView(null)
        })
        if (owner.apps.isEmpty()) catalogue.observe(owner.viewLifecycleOwner, initialScan)
    }

    private fun name(item: Favourite): String {
        val app = item.app ?: return "Unavailable favourite"
        return app.choiceLabel(item.previous?.let { prefs.getAppName(it) }?.ifBlank { null } ?: app.appLabel)
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        val amount = ctx.getString(R.string.favourites_selected, selected.size, Constants.MAX_FAVOURITES)
        count.text = if (selected.size > 1) ctx.getString(R.string.favourites_reorder_hint, amount) else amount
        val refs = selected.mapNotNull { it.app?.ref }.toSet()
        val choices = (owner.folderEditor.all + drafts.keys + owner.apps).filter { it.ref !in refs }.map { app ->
            original.firstOrNull { it.app?.ref == app.ref } ?: Favourite(null, app)
        }
        rows = (selected + choices).filter {
            search.text.isBlank() || appLabelMatches(name(it), search.text)
        }
        adapter.notifyDataSetChanged()
    }

    private fun toggle(item: Favourite) {
        if (!selected.remove(item)) {
            if (selected.size >= Constants.MAX_FAVOURITES) return ctx.showToast("Deselect a favourite to make room")
            selected.add(item)
        }
        if (search.text.isNotEmpty()) {
            search.text.clear()
            search.hideKeyboard()
        } else reload()
    }

    @SuppressLint("ClickableViewAccessibility")
    private inner class Row(val box: LinearLayout) : RecyclerView.ViewHolder(box) {
        private val check = com.google.android.material.checkbox.MaterialCheckBox(ctx).apply {
            isClickable = false
            isFocusable = false
            buttonTintList = android.content.res.ColorStateList.valueOf(ctx.highlight)
        }
        private val label = TextView(ctx).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(ctx.getColor(R.color.settings_ink))
        }
        private val handle = TextView(ctx).apply {
            text = "⠿"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(ctx.highlight)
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
