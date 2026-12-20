package app.olauncher.ui

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.edit
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.databinding.FragmentAppearanceBinding
import app.olauncher.databinding.SettingSliderBinding
import app.olauncher.helper.isTablet
import app.olauncher.helper.showToast
import kotlin.math.roundToInt

class AppearanceFragment : LauncherFragment() {
    private val icons = Appearance(this) { view?.let { update(FragmentAppearanceBinding.bind(it)) } }
    private val picker = FontPicker(this) { draft ->
        if (FontSlot.APP.store(requireContext(), draft)) {
            personal.edit { putString("font", FontSlot.APP.key) }
            update(FragmentAppearanceBinding.bind(requireView()))
        } else {
            draft.file.delete()
            requireContext().showToast("Could not save this font")
        }
    }
    private val font get() = personal.getString("font", LABEL_FONT) ?: LABEL_FONT

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentAppearanceBinding.inflate(inflater, container, false).root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentAppearanceBinding.bind(view)
        val ctx = requireContext()
        editorToolbar(view, ui.appearanceToolbar)
        ui.labelFont.settingAction {
            ctx.selectFont(R.string.label_font, ctx.fontNames(FontSlot.APP), font) { key ->
                personal.edit { putString("font", key) }
                update(ui)
            }
        }
        ui.importLabelFont.setOnClickListener { picker.open() }
        ui.labelSize.configure(R.string.label_size, 14..28, personal.getInt("size", LABEL_SIZE), " sp") {
            personal.edit { putInt("size", it) }
            ui.firstLabel.textSize = it.toFloat()
            ui.secondLabel.textSize = it.toFloat()
        }
        ui.rowSpacing.configure(R.string.row_spacing, 48..70, ctx.favouriteSpacing, " dp") {
            personal.edit { putInt("spacing", it) }
            ui.firstLabel.minHeight = ctx.px(it)
            ui.secondLabel.minHeight = ctx.px(it)
        }
        ui.iconStyle.settingAction { icons.chooseStyle() }
        ui.iconSize.configure(R.string.icon_size, 24..44, personal.getInt("iconSize", 32), " dp") {
            personal.edit { putInt("iconSize", it) }
            preview(ui)
        }
        ui.fillIconGaps.applyAccent()
        ui.fillIconGaps.setOnClickListener {
            personal.edit { putBoolean("fillIconGaps", ui.fillIconGaps.isChecked) }
            preview(ui)
        }
        ui.iconAssistant.setOnClickListener {
            val choices = apps.filterIsInstance<AppModel.App>().distinctBy { it.appPackage to it.user }
            chooseApp(getString(R.string.pick_application), choices, icons::iconAssistant)
        }
        ui.boldFont.applyAccent()
        ui.boldFont.isChecked = prefs.boldFont
        ui.boldFont.setOnClickListener {
            prefs.boldFont = ui.boldFont.isChecked
            requireActivity().recreate()
        }
        ui.textSizeValue.text = getString(R.string.editor_measurement, (prefs.textSizeScale * 100).roundToInt(), "%")
        ui.textSizeValue.settingAction { scaleDialog() }
        appCatalogue.observe(viewLifecycleOwner) { preview(ui) }
        update(ui)
    }

    private fun update(ui: FragmentAppearanceBinding) {
        val ctx = requireContext()
        ui.labelFont.text = ctx.fontNames(FontSlot.APP)[font] ?: typefaces[LABEL_FONT]
        ui.labelFont.typeface = ctx.face(font)
        ui.iconStyle.text = icons.iconTitle()
        ui.iconSize.root.isVisible = personal.iconStyle !in setOf(IconStyle.NONE, IconStyle.DOTS)
        ui.fillIconGaps.isVisible = personal.contains("iconPack")
        ui.fillIconGaps.isChecked = personal.getBoolean("fillIconGaps", true)
        ui.iconAssistant.isVisible = personal.iconStyle != IconStyle.NONE
        preview(ui)
    }

    private fun preview(ui: FragmentAppearanceBinding) {
        val ctx = requireContext()
        // Prefer the person's own visible favourites and aliases. Never preview a hidden app.
        val examples = (1..Constants.MAX_FAVOURITES).asSequence().filter(prefs::hasFavourite)
            .mapNotNull { n -> favourite(n)?.let { it to prefs.getAppName(n) } }
            .plus(apps.asSequence().map { it to it.appLabel }).distinctBy { it.first.ref }.take(2).toList()
        listOf(ui.firstLabel, ui.secondLabel).forEachIndexed { index, label ->
            val example = examples.getOrNull(index)
            val app = example?.first
            label.isVisible = index == 0 || (example != null && resources.configuration.screenHeightDp >= 430)
            label.text = example?.second ?: getString(R.string.app_name)
            label.gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL
            label.minHeight = ctx.px(ctx.favouriteSpacing)
            label.styleRow(app, 32, label.text.toString())
            if (app is AppModel.Folder) label.showFolderIcon(32)
        }
    }

    private fun scaleDialog() {
        val ctx = requireContext()
        val scale = SettingSliderBinding.inflate(layoutInflater)
        val initial = (prefs.textSizeScale * 10).roundToInt().coerceAtLeast(5) * 10
        val maximum = if (isTablet(ctx)) 200 else 150
        val size = scale.label.textSize
        scale.configure(R.string.text_size, 50..maximum, initial, "%") {
            scale.label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * it / initial)
        }
        scale.slider.stepSize = 10f
        HomeDialog(ctx).setView(scale.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.wallpaper_reset, null)
            .setPositiveButton(R.string.okay) { _, _ ->
                val selected = scale.slider.value / 100f
                if (prefs.textSizeScale != selected) {
                    prefs.textSizeScale = selected
                    requireActivity().recreate()
                }
            }.show().getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                scale.slider.value = 100f
                scale.label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * 100 / initial)
            }
    }

    override fun onDestroyView() {
        FragmentAppearanceBinding.bind(requireView()).apply {
            firstLabel.cancelIcon()
            secondLabel.cancelIcon()
        }
        super.onDestroyView()
    }
}
