package app.olauncher.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.navigation.fragment.findNavController
import app.olauncher.R
import app.olauncher.data.Constants.DateTime
import app.olauncher.databinding.FragmentClockBinding
import app.olauncher.helper.showToast
import com.google.android.material.chip.Chip

internal class ClockDraft : ViewModel() {
    var mode: Int? = null
    var layout: ClockLayout? = null
    var font: String? = null
    var battery: Boolean? = null
    var pending: ImportedFont? = null
        set(value) {
            field?.file?.delete()
            field = value
        }

    override fun onCleared() { pending = null }
}

class ClockFragment : LauncherFragment() {
    private val draft by viewModels<ClockDraft>()
    private val picker = FontPicker(this) { font ->
        draft.pending = font
        draft.font = FontSlot.CLOCK.key
        render(FragmentClockBinding.bind(requireView()))
    }
    private val modes = linkedMapOf(
        DateTime.AUTO to R.string.automatic, DateTime.ON to R.string.date_and_clock,
        DateTime.TIME_ONLY to R.string.time_only, DateTime.DATE_ONLY to R.string.date_only, DateTime.OFF to R.string.off
    )
    private val mode get() = draft.mode ?: prefs.dateTimeVisibility
    private val font get() = draft.font ?: personal.getString("clock", LABEL_FONT).orEmpty()
    private val layout get() = draft.layout ?: personal.clockLayout
    private val battery get() = draft.battery ?: personal.getBoolean("battery", !prefs.showStatusBar)
    private fun fonts() = requireContext().fontNames(FontSlot.CLOCK, draft.pending != null)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentClockBinding.inflate(inflater, container, false).root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentClockBinding.bind(view)
        val ctx = requireContext()
        editorToolbar(view, ui.clockToolbar)
        val height = (resources.configuration.screenHeightDp / 3).coerceIn(128, 200)
        ui.clockPreview.minimumHeight = ctx.px(height)
        ui.saveClock.setTextColor(ctx.highlight)
        ui.saveClock.setOnClickListener { save() }
        ui.clockMode.settingAction {
            HomeDialog(ctx).setTitle(R.string.display_mode)
                .setSingleChoiceItems(modes.values.map { getString(it) }.toTypedArray(),
                    modes.keys.indexOf(mode)) { dialog, index ->
                    dialog.dismiss()
                    draft.mode = modes.keys.elementAt(index)
                    render(ui)
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
        ui.batteryPercentage.apply {
            applyAccent()
            isChecked = battery
            setOnCheckedChangeListener { _, checked ->
                draft.battery = checked
                render(ui)
            }
        }
        for (option in ClockLayout.entries) {
            val chip = Chip(ctx).apply {
                id = View.generateViewId()
                text = option.title
                isCheckable = true
                isSaveEnabled = false
                isChecked = option == this@ClockFragment.layout
                val checked = intArrayOf(android.R.attr.state_checked)
                val states = arrayOf(checked, intArrayOf())
                chipBackgroundColor = ColorStateList(states, intArrayOf(
                    ColorUtils.setAlphaComponent(ctx.highlight, 47), ctx.getColor(R.color.setting_group)))
                chipStrokeColor = ColorStateList(states, intArrayOf(ctx.highlight, ctx.getColor(R.color.settings_track)))
                setTextColor(ctx.getColor(R.color.settings_ink))
                setOnClickListener {
                    draft.layout = option
                    render(ui)
                }
            }
            ui.clockLayouts.addView(chip)
        }
        ui.clockFont.settingAction {
            ctx.selectFont(R.string.clock_font, fonts(), font) {
                draft.font = it
                render(ui)
            }
        }
        ui.importClockFont.setOnClickListener { picker.open() }
        render(ui)
    }

    private fun render(ui: FragmentClockBinding) {
        val ctx = requireContext()
        val visible = ctx.effectiveDateTime(mode)
        val time = DateTime.isTimeVisible(visible)
        val date = DateTime.isDateVisible(visible)
        ui.clockMode.setText(modes[mode] ?: R.string.automatic)
        ui.clockOptions.isVisible = time
        ui.batteryPercentage.isVisible = date
        ui.previewTime.isVisible = time
        ui.previewDate.isVisible = date
        ui.previewDate.text = ctx.homeDate(battery)
        ui.previewDate.setTextColor(ctx.highlight)
        ui.clockHidden.isVisible = !time && !date
        ui.clockHidden.setText(if (mode == DateTime.AUTO) R.string.automatic_clock_hidden else R.string.clock_hidden)
        ui.automaticHelp.isVisible = mode == DateTime.AUTO && time
        ui.clockFont.text = fonts()[font] ?: typefaces[LABEL_FONT]
        val face = draft.pending?.takeIf { font == FontSlot.CLOCK.key }?.face ?: ctx.face(font)
        ui.clockFont.typeface = face
        if (time) ui.clockPreview.doOnLayout {
            val dateHeight = if (date) ui.previewDate.measuredHeight else 0
            ui.previewTime.showClock(layout, face, prefs.boldFont,
                it.width - it.paddingLeft - it.paddingRight,
                it.minimumHeight - it.paddingTop - it.paddingBottom - dateHeight)
        }
    }

    private fun save() {
        draft.pending?.takeIf { font == FontSlot.CLOCK.key }?.let {
            if (!FontSlot.CLOCK.store(requireContext(), it)) {
                requireContext().showToast("Could not save this font")
                return
            }
        }
        personal.edit {
            draft.font?.let { putString("clock", it) }
            draft.layout?.let { putString("clockLayout", it.name) }
            draft.battery?.let { putBoolean("battery", it) }
        }
        draft.mode?.let { prefs.dateTimeVisibility = it }
        viewModel.toggleDateTime()
        findNavController().popBackStack()
    }
}
