package app.olauncher.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.data.Prefs
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Read widget labels off the main thread. Load previews only for visible rows. */
internal class WidgetPicker(
    private val owner: AppCompatActivity,
    private val select: (AppWidgetProviderInfo) -> Unit
) {
    private data class Choice(val title: String, val info: AppWidgetProviderInfo)
    private lateinit var dialog: AlertDialog

    private fun choices(context: Context): List<Choice> {
        val hidden = Prefs(context).hiddenApps
        val pm = context.packageManager
        val user = Process.myUserHandle()
        return AppWidgetManager.getInstance(context).getInstalledProvidersForProfile(user)
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .filter { Build.VERSION.SDK_INT < 28 ||
                it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0 }
            .filterNot { "${it.provider.packageName}|$user" in hidden }
            .mapNotNull { provider ->
                runCatching {
                    val label = provider.loadLabel(pm)
                    val name = pm.getApplicationInfo(provider.provider.packageName, 0).loadLabel(pm).toString()
                    Choice(if (name == label || label.isNullOrBlank()) name else "$name  ·  $label", provider)
                }.getOrNull()
            }.sortedBy { it.title.lowercase() }
    }

    fun show() {
        val context = owner.applicationContext
        val chooser = HomeDialog(owner)
        owner.lifecycleScope.launch {
            val available = withContext(Dispatchers.IO) { runCatching { choices(context) }.getOrDefault(emptyList()) }
            if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            if (available.isEmpty()) return@launch owner.showToast("No home widgets available")
            val adapter = Options(available)
            val panel = LinearLayout(owner).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(owner.px(18), owner.px(8), owner.px(18), 0)
            }
            val list = RecyclerView(owner).apply {
                layoutManager = LinearLayoutManager(owner)
                this.adapter = adapter
                itemAnimator = null
            }
            val search = EditText(owner).apply {
                setSingleLine()
                hint = "Find an app or widget"
                doAfterTextChanged { query ->
                    adapter.results = available.filter { it.title.contains(query.toString().trim(), ignoreCase = true) }
                    list.scrollToPosition(0)
                }
            }
            panel.addView(search, -1, -2)
            panel.addView(list, -1, (owner.resources.displayMetrics.heightPixels * .52).toInt())
            dialog = chooser.setTitle("Choose a widget").setView(panel)
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener { list.adapter = null }.show()
        }
    }

    private inner class Options(initial: List<Choice>) : RecyclerView.Adapter<Item>() {
        var results = initial
            set(value) {
                val old = field.size
                field = value
                notifyItemRangeRemoved(0, old)
                notifyItemRangeInserted(0, value.size)
            }
        override fun getItemCount() = results.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Item()
        override fun onBindViewHolder(holder: Item, position: Int) = holder.bind(results[position])
        override fun onViewRecycled(holder: Item) { holder.previewJob?.cancel() }
    }

    private inner class Item(private val row: LinearLayout = LinearLayout(owner)) : RecyclerView.ViewHolder(row) {
        private val preview = ImageView(owner)
        private val title = TextView(owner)
        private val detail = TextView(owner)
        var previewJob: Job? = null

        init {
            row.apply {
                layoutParams = RecyclerView.LayoutParams(-1, -2)
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = owner.px(86)
                isFocusable = true
                val ripple = android.util.TypedValue()
                owner.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
                setBackgroundResource(ripple.resourceId)
            }
            preview.apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply {
                    setColor(0xff263338.toInt())
                    cornerRadius = owner.px(12).toFloat()
                }
                val padding = owner.px(6)
                setPadding(padding, padding, padding, padding)
            }
            row.addView(preview, owner.px(84), owner.px(66))
            title.textSize = 16f
            title.setTextColor(owner.ink)
            detail.textSize = 13f
            detail.setTextColor(owner.highlight)
            row.addView(LinearLayout(owner).apply {
                orientation = LinearLayout.VERTICAL
                setPaddingRelative(owner.px(14), owner.px(6), 0, owner.px(6))
                addView(title)
                addView(detail)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }

        fun bind(choice: Choice) {
            val info = choice.info
            val display = owner.resources.displayMetrics
            val width = (info.minWidth / display.density).roundToInt()
            val height = (info.minHeight / display.density).roundToInt()
            title.text = choice.title
            detail.text = if (Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0 && info.targetCellHeight > 0)
                "${info.targetCellWidth} × ${info.targetCellHeight}" else "$width × $height dp"
            row.setOnClickListener {
                dialog.dismiss()
                select(info)
            }
            preview.setImageDrawable(null)
            previewJob?.cancel()
            previewJob = owner.lifecycleScope.launch {
                val image = withContext(Dispatchers.IO) {
                    runCatching { info.loadPreviewImage(owner, display.densityDpi) }.getOrNull()
                        ?: runCatching { info.loadIcon(owner, display.densityDpi) }.getOrNull()
                }
                preview.setImageDrawable(image)
            }
        }
    }
}
