package app.olauncher.ui

import android.app.Application
import android.app.WallpaperManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Constants.DateTime
import app.olauncher.databinding.FragmentWallpaperBinding
import app.olauncher.databinding.SettingSliderBinding
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class WallpaperDraft(private val app: Application) : AndroidViewModel(app) {
    enum class State { READY, READING, SAVING, SAVED }
    val state = MutableLiveData(State.READY)
    var image: Bitmap? = null
        private set
    var crop = WallpaperCrop(1, 1)
        private set
    var tint = app.personal.wallpaperTint
    val photo get() = image?.let { it.width > 1 || it.height > 1 } == true

    fun select(bitmap: Bitmap?) {
        image = bitmap?.apply { density = Bitmap.DENSITY_NONE }
        crop = WallpaperCrop(bitmap?.width ?: 1, bitmap?.height ?: 1)
        state.value = State.READY
    }

    fun load(uri: Uri) = viewModelScope.launch {
        state.value = State.READING
        val result = withContext(Dispatchers.IO) {
            runCatching { decodeWallpaper(app, uri) }.getOrNull()
        }
        if (result != null) select(result)
        else {
            state.value = State.READY
            app.showToast("Could not open that image")
        }
    }

    fun save(width: Int, height: Int) = viewModelScope.launch {
        if (state.value != State.READY || width <= 0 || height <= 0) return@launch
        state.value = State.SAVING
        val amount = tint
        val source = image
        val saved = withContext(Dispatchers.IO) {
            val success = source == null || runCatching {
                val bitmap = wallpaperBitmap(source, crop, width, height)
                try {
                    WallpaperManager.getInstance(app).setBitmap(bitmap, null, false, WallpaperManager.FLAG_SYSTEM) > 0
                } finally {
                    bitmap.recycle()
                }
            }.getOrDefault(false)
            if (success) app.personal.edit {
                putInt("tintAmount", amount)
                putBoolean("tint", amount > 0)
            }
            success
        }
        state.value = if (saved) State.SAVED else State.READY
        if (!saved) app.showToast("Could not set wallpaper. Your changes have not been applied.")
    }
}

class WallpaperFragment : LauncherFragment() {
    private val draft by viewModels<WallpaperDraft> {
        ViewModelProvider.AndroidViewModelFactory(requireActivity().application)
    }
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) draft.load(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
        FragmentWallpaperBinding.inflate(inflater, container, false).root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ui = FragmentWallpaperBinding.bind(view)
        val ctx = requireContext()
        editorToolbar(ui.wallpaperControls, ui.wallpaperToolbar)
        ui.root.launcherInsets { extra, _ ->
            ui.wallpaperHome.fitFavouriteSpace(ui.wallpaperLabels,
                showDefault = viewModel.isOlauncherDefault.value == false && !prefs.hideSetDefaultLauncher,
                showQuick = !personal.getBoolean("hideButton", false), navigationExtra = extra)
        }
        ui.wallpaperPanel.clipToOutline = true
        ui.saveWallpaper.setTextColor(ctx.highlight)
        ui.saveWallpaper.setOnClickListener { draft.save(view.width, view.height) }
        val manager = WallpaperManager.getInstance(ctx)
        val canChange = manager.isWallpaperSupported && manager.isSetWallpaperAllowed
        ui.currentWallpaper.setOnClickListener { draft.select(null) }
        ui.photoWallpaper.setOnClickListener {
            if (!canChange) ctx.showToast("Wallpaper changes are disabled on this device")
            else runCatching { picker.launch("image/*") }.onFailure { ctx.showToast("No image picker available") }
        }
        ui.colourWallpaper.setOnClickListener {
            if (!canChange) ctx.showToast("Wallpaper changes are disabled on this device")
            else {
                val initial = draft.image?.takeUnless { draft.photo }?.get(0, 0) ?: ctx.getColor(R.color.settings_surface)
                customColour(ctx, initial, getString(R.string.wallpaper_preview)) { colour ->
                    draft.select(createBitmap(1, 1).apply { eraseColor(colour) })
                }
            }
        }
        ui.wallpaperTint.configure(R.string.wallpaper_tint, 0..100, draft.tint, "%") {
            draft.tint = it
            ui.wallpaperShade.setBackgroundColor(ctx.wallpaperShade(it))
        }
        ui.wallpaperZoom.configure(R.string.wallpaper_zoom, 100..400, 100, "%") {
            val image = ui.wallpaperImage
            draft.crop.magnify(image.width, image.height, image.width / 2f, image.height / 2f, it / 100f)
            transform(ui)
        }
        ui.resetWallpaper.setOnClickListener {
            draft.tint = DEFAULT_TINT
            draft.crop.reset()
            display(ui)
        }
        ui.wallpaperPosition.setOnClickListener { position(ui) }
        ui.wallpaperImage.setOnClickListener { preview(ui, ui.wallpaperControls.isVisible) }
        ui.previewWallpaper.setOnClickListener { preview(ui, true) }
        ui.wallpaperImage.onCropChanged = { transform(ui) }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            when {
                draft.state.value == WallpaperDraft.State.SAVING -> return@addCallback
                ui.wallpaperHome.isVisible -> preview(ui, false)
                else -> findNavController().popBackStack()
            }
        }
        appCatalogue.observe(viewLifecycleOwner) { if (ui.wallpaperHome.isVisible) labels(ui) }
        draft.state.observe(viewLifecycleOwner) { state ->
            ui.wallpaperImage.isEnabled = state == WallpaperDraft.State.READY
            when (state) {
                WallpaperDraft.State.SAVED -> findNavController().popBackStack()
                WallpaperDraft.State.READY -> {
                    ui.wallpaperBusy.isVisible = false
                    ui.wallpaperControls.isVisible = true
                    display(ui)
                }
                else -> {
                    ui.wallpaperBusy.isVisible = true
                    ui.wallpaperControls.isVisible = false
                }
            }
        }
    }

    private fun display(ui: FragmentWallpaperBinding) {
        val ctx = requireContext()
        ui.wallpaperImage.setImageDrawable(draft.image?.toDrawable(resources))
        ui.wallpaperImage.crop = draft.crop.takeIf { draft.photo }
        ui.wallpaperImage.doOnLayout { transform(ui) }
        ui.wallpaperShade.setBackgroundColor(ctx.wallpaperShade(draft.tint))
        ui.wallpaperTint.slider.value = draft.tint.toFloat()
        ui.wallpaperZoom.root.isVisible = draft.photo
        ui.wallpaperPosition.isVisible = draft.photo
        ui.wallpaperHint.setText(when {
            !draft.photo -> R.string.wallpaper_source_hint
            resources.configuration.screenWidthDp < 360 || resources.configuration.fontScale > 1.15f ->
                R.string.wallpaper_crop_short
            else -> R.string.wallpaper_crop_hint
        })
        val selected = when {
            draft.image == null -> ui.currentWallpaper
            draft.photo -> ui.photoWallpaper
            else -> ui.colourWallpaper
        }
        for (button in listOf(ui.currentWallpaper, ui.photoWallpaper, ui.colourWallpaper)) {
            button.isSelected = button == selected
            button.backgroundTintList = ColorStateList.valueOf(if (button == selected) ctx.highlight else 0)
            button.setTextColor(ctx.getColor(if (button == selected) R.color.settings_surface else R.color.settings_ink))
        }
    }

    private fun transform(ui: FragmentWallpaperBinding) {
        val image = ui.wallpaperImage
        image.imageMatrix = draft.crop.matrix(image.width, image.height)
        ui.wallpaperZoom.slider.value = (draft.crop.zoom * 100).roundToInt().toFloat()
    }

    private fun position(ui: FragmentWallpaperBinding) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.px(8), 0, ctx.px(8), 0)
        }
        val crop = draft.crop
        val x = crop.x
        val y = crop.y
        fun restore() {
            crop.x = x
            crop.y = y
            transform(ui)
        }
        val horizontal = SettingSliderBinding.inflate(layoutInflater, box, true)
        val vertical = SettingSliderBinding.inflate(layoutInflater, box, true)
        horizontal.configure(R.string.wallpaper_position_x, 0..100, (x * 100).roundToInt(), "%") {
            crop.x = it / 100f
            transform(ui)
        }
        vertical.configure(R.string.wallpaper_position_y, 0..100, (y * 100).roundToInt(), "%") {
            crop.y = it / 100f
            transform(ui)
        }
        val dialog = HomeDialog(ctx).setTitle(R.string.wallpaper_position).setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel) { _, _ -> restore() }
            .setOnCancelListener { restore() }.create()
        dialog.window?.apply { setGravity(Gravity.BOTTOM); setDimAmount(0f) }
        dialog.show()
    }

    private fun preview(ui: FragmentWallpaperBinding, show: Boolean) {
        if (draft.state.value != WallpaperDraft.State.READY) return
        ui.wallpaperControls.isVisible = !show
        ui.wallpaperHome.isVisible = show
        ui.wallpaperImage.contentDescription = getString(if (show) R.string.wallpaper_show_controls else R.string.wallpaper_preview)
        if (!show) return
        val ctx = requireContext()
        val mode = ctx.effectiveDateTime(prefs)
        ui.wallpaperHome.gravity = prefs.homeAlignment or if (prefs.homeBottomAlignment) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        ui.wallpaperDateTime.isVisible = mode != DateTime.OFF
        ui.wallpaperDateTime.gravity = prefs.homeAlignment
        ui.wallpaperClock.isVisible = DateTime.isTimeVisible(mode)
        ui.wallpaperClock.showClock(personal.clockLayout, ctx.face(personal.getString("clock", LABEL_FONT)),
            prefs.boldFont, ui.root.width - ui.wallpaperHome.paddingLeft - ui.wallpaperHome.paddingRight)
        ui.wallpaperDate.isVisible = DateTime.isDateVisible(mode)
        ui.wallpaperDate.text = ctx.homeDate(personal.getBoolean("battery", !prefs.showStatusBar))
        ui.wallpaperDate.setTextColor(ctx.highlight)
        labels(ui)
    }

    private fun labels(ui: FragmentWallpaperBinding) {
        val ctx = requireContext()
        val box = ui.wallpaperLabels
        box.children.filterIsInstance<TextView>().forEach { it.cancelIcon() }
        box.removeAllViews()
        for (n in 1..Constants.MAX_FAVOURITES) {
            if (!prefs.hasFavourite(n)) continue
            val app = favourite(n) ?: continue
            box.addView(TextView(ctx, null, 0, R.style.TextLarge).apply {
                text = prefs.getAppName(n)
                setTextColor(ctx.ink)
                gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL
                minHeight = ctx.px(ctx.favouriteSpacing)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                styleRow(app, 32, text.toString())
                if (app is AppModel.Folder) showFolderIcon(32)
            }, -1, -2)
        }
    }

    override fun onDestroyView() {
        FragmentWallpaperBinding.bind(requireView()).apply {
            wallpaperLabels.children.filterIsInstance<TextView>().forEach { it.cancelIcon() }
            wallpaperImage.onCropChanged = null
            wallpaperImage.setImageDrawable(null)
        }
        super.onDestroyView()
    }
}
