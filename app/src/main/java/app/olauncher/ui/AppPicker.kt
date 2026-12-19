package app.olauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.helper.appLabelMatches
import app.olauncher.helper.hideKeyboard
import app.olauncher.helper.hideStatusBar
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/** A fixed header keeps the commit action reachable when the list scrolls or the keyboard opens. */
internal class AppListSheet(private val ctx: Context, private val newFolder: (() -> Unit)? = null) {
    private val dialog = BottomSheetDialog(ctx).onHome(ctx)
    val heading = TextView(ctx).apply {
        textSize = 17f
        setTextColor(ctx.accent)
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
        ViewCompat.setAccessibilityHeading(this, true)
    }
    val search = EditText(ctx).apply {
        setHint(R.string.search_apps)
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(0xffadc1c4.toInt())
        textSize = 19f
        minHeight = ctx.px(50)
    }
    val list = RecyclerView(ctx).apply {
        layoutManager = LinearLayoutManager(ctx)
        itemAnimator = null
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && search.hasFocus()) search.hideKeyboard()
            }
        })
    }
    private val empty = TextView(ctx).apply {
        setText(R.string.no_matching_apps)
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        textSize = 16f
        minHeight = ctx.px(80)
    }
    fun dismiss() = dialog.dismiss()
    fun show(
        adapter: RecyclerView.Adapter<*>,
        filter: () -> Unit,
        done: (() -> Unit)? = null,
        onDismiss: () -> Unit = {}
    ) {
        val header = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.px(48)
            addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        }
        if (done != null) header.addView(TextView(ctx).apply {
            setText(R.string.finish_choosing)
            gravity = Gravity.CENTER
            minWidth = ctx.px(82)
            minHeight = ctx.px(48)
            textSize = 16f
            setTextColor(0xff102025.toInt())
            background = GradientDrawable().apply { cornerRadius = ctx.px(24).toFloat(); setColor(ctx.accent) }
            setOnClickListener { dismiss(); done() }
        })
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xff152126.toInt())
                val r = ctx.px(24).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            setPadding(ctx.px(18), ctx.px(16), ctx.px(18), ctx.px(12))
            addView(header, -1, -2)
            if (newFolder == null) addView(search, -1, -2)
            else addView(LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(search, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(ctx).apply {
                    setText(R.string.new_folder)
                    setTextColor(ctx.accent)
                    gravity = Gravity.CENTER
                    setPadding(ctx.px(10), 0, ctx.px(4), 0)
                    minHeight = ctx.px(48)
                    setOnClickListener { newFolder.invoke() }
                }, -2, -2)
            }, -1, -2)
            addView(empty, -1, -2)
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        list.adapter = adapter
        fun refresh() {
            filter()
            empty.isVisible = adapter.itemCount == 0
            list.scrollToPosition(0)
        }
        search.doAfterTextChanged { refresh() }
        refresh()
        dialog.setContentView(panel, ViewGroup.LayoutParams(-1, (ctx.resources.displayMetrics.heightPixels * .84f).toInt()))
        dialog.behavior.isDraggable = false
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnDismissListener {
            list.adapter = null
            onDismiss()
        }
        dialog.show()
        dialog.findViewById<android.view.View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
        if (!Prefs(ctx).showStatusBar) dialog.window?.hideStatusBar()
    }
}

internal fun HomeFragment.chooseApp(title: String, choices: List<AppModel>, pick: (AppModel) -> Unit) {
    AppChoices(this, title, choices, null, { it.ref }, pick).show()
}

internal fun HomeFragment.chooseApps(
    title: String, choices: List<AppModel>, saved: Set<String>, key: (AppModel) -> String = { it.ref },
    save: (Set<String>) -> Unit
) {
    AppChoices(this, title, choices, saved, key, null).show(save)
}

private class AppChoices(
    private val home: HomeFragment,
    private val title: String,
    private val choices: List<AppModel>,
    private val saved: Set<String>?,
    key: (AppModel) -> String,
    private val pick: ((AppModel) -> Unit)?
) : RecyclerView.Adapter<AppChoices.Row>() {
    private val ctx = home.requireContext()
    private val sheet = AppListSheet(ctx)
    private val keys = choices.map(key)
    private val checked = BooleanArray(choices.size) { keys[it] in saved.orEmpty() }
    private var displayed = choices.indices.toList()

    @SuppressLint("NotifyDataSetChanged")
    fun show(save: ((Set<String>) -> Unit)? = null) {
        sheet.heading.text = title
        sheet.show(this, filter = {
            displayed = choices.indices.filter { appLabelMatches(choices[it].appLabel, sheet.search.text) }
            notifyDataSetChanged()
        }, done = if (save == null) null else {
            { if (home.isResumed) save(updateSelection(saved.orEmpty(), keys, checked)) }
        })
    }

    inner class Row(val box: LinearLayout) : RecyclerView.ViewHolder(box) {
        val label = TextView(ctx).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
        }
        val check = CheckBox(ctx).apply {
            isVisible = saved != null
            isClickable = false
            isFocusable = false
            buttonTintList = ColorStateList.valueOf(ctx.accent)
        }
        init {
            box.layoutParams = RecyclerView.LayoutParams(-1, -2)
            box.gravity = Gravity.CENTER_VERTICAL
            box.minimumHeight = ctx.px(56)
            box.addView(check, ctx.px(42), -2)
            box.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
            val ripple = android.util.TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            box.setBackgroundResource(ripple.resourceId)
            box.setOnClickListener {
                val index = displayed.getOrNull(bindingAdapterPosition) ?: return@setOnClickListener
                val choice = choices[index]
                if (pick != null) {
                    sheet.dismiss()
                    if (home.isResumed && home.apps.any { it.ref == choice.ref }) pick.invoke(choice)
                } else {
                    checked[index] = !checked[index]
                    check.isChecked = checked[index]
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Row(LinearLayout(ctx))
    override fun getItemCount() = displayed.size
    override fun onBindViewHolder(holder: Row, position: Int) {
        val index = displayed[position]
        val app = choices[index]
        holder.label.text = app.choiceLabel()
        holder.label.styleRow(app, 28)
        holder.check.isChecked = checked[index]
    }
    override fun onViewRecycled(holder: Row) = holder.label.cancelIcon()
}
