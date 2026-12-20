package app.olauncher.ui

import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.dpToPx
import app.olauncher.helper.expandNotificationDrawer
import app.olauncher.helper.openAlarmApp
import app.olauncher.helper.openCalendar
import app.olauncher.helper.openCameraApp
import app.olauncher.helper.openDialerApp
import app.olauncher.helper.showToast
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.showLauncherSelector
import app.olauncher.listener.OnSwipeTouchListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        val home = binding
        ViewCompat.setAccessibilityPaneTitle(home.homeAppsLayout, getString(R.string.apps_on_home_screen))
        view.launcherInsets { extra, _ ->
            home.homeContent.setPadding(0, 0, 0, extra)
            home.homeActions.setBottomSpace(0, extra)
            home.rail.setBottomSpace(112, extra)
        }
        initObservers()
        setHomeAlignment(prefs.homeAlignment)
        initSwipeTouchListener()
        initClickListeners()
        listening = Listening(this, binding.listening)
        bindControls()
        observeApps()
        home.mainLayout.motion = DrawerMotion(home, ::prepareDrag, { drawer?.dismissSearch() }, ::drawerSettled)
        viewModel.returnHome.observe(viewLifecycleOwner) {
            if (drawer != null) closeDrawer(animate = true)
        }
        if (drawer != null) {
            enableDrawerBack()
            home.mainLayout.motion?.moveTo(true, animate = false)
        }
        parentFragmentManager.setFragmentResultListener("personalise", viewLifecycleOwner) { _, data ->
            binding.root.post {
                if (!isResumed || _binding == null) return@post
                requireContext().openSubmenu({ openSettings(data.getInt("settingsScroll")) }) {
                    when (data.getInt("target")) {
                        R.id.editFavourites -> editFavourites()
                        R.id.homeWidgets -> widgets.manageHome()
                        R.id.fonts -> appearance.show()
                        else -> personalise()
                    }
                }
            }
        }
        HomeAlerts.changed.observe(viewLifecycleOwner) { renderAlerts() }
    }

    override fun onResume() {
        super.onResume()
        if ((activity as? MainActivity)?.repeatingHome == true) return
        binding.mainLayout.motion?.refreshMotionPreference()
        briefing.render()
        populateHomeScreen()
        viewModel.isOlauncherDefault()
        binding.rail.doubleTap = if (canLock()) ::doubleTapLock else null
        if (prefs.showStatusBar) requireActivity().window.showStatusBar() else requireActivity().window.hideStatusBar()
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.clock -> openClockApp()
            R.id.date -> openCalendarApp()
            R.id.setDefaultLauncher -> requireActivity().showLauncherSelector()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()

            else -> {
                try { // Launch app
                    val appLocation = view.tag.toString().toInt()
                    homeAppClicked(appLocation)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun openClockApp() {
        if (prefs.clockAppPackage.isBlank())
            openAlarmApp(requireContext())
        else
            launchApp(
                prefs.clockAppPackage,
                prefs.clockAppClassName,
                prefs.clockAppUser
            )
    }

    private fun openCalendarApp() {
        if (prefs.calendarAppPackage.isBlank())
            openCalendar(requireContext())
        else
            launchApp(
                prefs.calendarAppPackage,
                prefs.calendarAppClassName,
                prefs.calendarAppUser
            )
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            in slots.map { it.id } -> editFavourite(view.tag.toString().toInt())
            R.id.clock -> {
                showAppList(Constants.FLAG_SET_CLOCK_APP)
            }

            R.id.date -> {
                showAppList(Constants.FLAG_SET_CALENDAR_APP)
            }

            R.id.tvScreenTime -> {
                showAppList(Constants.FLAG_SET_SCREEN_TIME_APP)
            }

            R.id.setDefaultLauncher -> {
                prefs.hideSetDefaultLauncher = true
                binding.setDefaultLauncher.visibility = View.GONE
                fitHomeRows()
                if (viewModel.isOlauncherDefault.value != true) {
                    requireContext().showToast(R.string.set_as_default_launcher)
                    openSettings()
                }
            }
        }
        return true
    }

    private fun initObservers() {
        viewModel.refreshHome.observe(viewLifecycleOwner) {
            populateHomeScreen()
        }
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner, Observer {
            binding.setDefaultLauncher.isVisible = !it && !prefs.hideSetDefaultLauncher
            fitHomeRows()
        })
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            setHomeAlignment(it)
        }
        viewModel.toggleDateTime.observe(viewLifecycleOwner) {
            populateDateTime()
        }
        viewModel.screenTimeValue.observe(viewLifecycleOwner) {
            it?.let { binding.tvScreenTime.text = it }
        }

    }

    private fun initSwipeTouchListener() {
        val context = requireContext()
        binding.homeContent.setOnTouchListener(getSwipeGestureListener(context))
        binding.column.setOnTouchListener(getSwipeGestureListener(context))
        slots.forEachIndexed { index, row ->
            row.setOnTouchListener(getViewSwipeTouchListener(context, row) { popup(index + 1) })
            ViewCompat.addAccessibilityAction(row, getString(R.string.open_popup)) { _, _ ->
                popup(index + 1)
                true
            }
        }
    }

    private fun initClickListeners() {
        binding.homeSettings.setOnClickListener { openSettings() }
        binding.clock.setOnClickListener(this)
        binding.date.setOnClickListener(this)
        binding.clock.setOnLongClickListener(this)
        binding.date.setOnLongClickListener(this)
        binding.setDefaultLauncher.setOnClickListener(this)
        binding.setDefaultLauncher.setOnLongClickListener(this)
        binding.tvScreenTime.setOnClickListener(this)
        binding.tvScreenTime.setOnLongClickListener(this)

        slots.forEach {
            it.setOnClickListener(this)
            it.setOnLongClickListener(this)
        }
    }

    private fun setHomeAlignment(horizontalGravity: Int = prefs.homeAlignment) {
        val verticalGravity = if (prefs.homeBottomAlignment) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
        binding.column.gravity = horizontalGravity or verticalGravity
        binding.dateTimeLayout.gravity = horizontalGravity
        slots.forEach { it.gravity = horizontalGravity or Gravity.CENTER_VERTICAL }
    }

    private fun populateDateTime() {
        val mode = requireContext().effectiveDateTime(prefs)
        binding.dateTimeLayout.isVisible = mode != Constants.DateTime.OFF
        binding.clock.isVisible = Constants.DateTime.isTimeVisible(mode)
        binding.date.isVisible = Constants.DateTime.isDateVisible(mode)

        val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
        var dateText = dateFormat.format(Date())

        if (personal.getBoolean("battery", !prefs.showStatusBar)) {
            val battery = (requireContext().getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (battery > 0)
                dateText = getString(R.string.day_battery, dateText, battery)
        }
        binding.date.text = dateText.replace(".,", ",")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun populateScreenTime() {
        binding.tvScreenTime.isVisible = personal.getBoolean("screenTime", false) && requireContext().appUsagePermissionGranted()
        if (!binding.tvScreenTime.isVisible) return
        viewModel.getTodaysScreenTime()
        val horizontalMargin = 24.dpToPx()
        val marginTop = 38.dpToPx()
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = marginTop
            marginStart = horizontalMargin
            marginEnd = horizontalMargin
            gravity = if (prefs.homeAlignment == Gravity.END) Gravity.START else Gravity.END
        }
        binding.tvScreenTime.layoutParams = params
        binding.tvScreenTime.setPadding(10.dpToPx())
    }

    private lateinit var listening: Listening
    internal val suggestions get() = viewModel.suggestions
    private val breaks = BreakSettings(this)
    private val wallpaper = PersonalWallpaper(this)
    internal val widgets get() = (requireActivity() as app.olauncher.MainActivity).widgets
    internal val folders = Folders(this)
    private val briefing = Briefing(this, { binding.brief }, ::renderAlerts)

    private var tickJob: Job? = null

    private fun panelAction(action: PanelAction) {
        when (action) {
            PanelAction.WEATHER -> briefing.weather()
            PanelAction.SEARCH -> showDrawer(keyboard = true)
            PanelAction.CLOCK -> openClockApp()
            PanelAction.DATE -> openCalendarApp()
            PanelAction.BATTERY -> runCatching {
                startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
            }.onFailure { requireContext().showToast("Battery settings unavailable") }
        }
    }

    override fun onStart() {
        super.onStart()
        widgets.attach(binding.glance, binding.glanceBottom, ::panelAction) {
            populateHomeScreen()
            briefing.render()
        }
        tickJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                delay(60_000L - System.currentTimeMillis() % 60_000L)
                populateDateTime()
                widgets.updatePanels()
                if (System.currentTimeMillis() / 60_000L % 5 == 0L) briefing.render()
            }
        }
        listening.start()
    }

    override fun onPause() {
        binding.mainLayout.motion?.interrupt()
        super.onPause()
    }

    override fun onStop() {
        startedDragOnHome = false
        drawer?.endPreview()
        binding.rail.reset()
        tickJob?.cancel()
        listening.stop()
        briefing.stop()
        widgets.detach()
        super.onStop()
    }

    private fun renderAlerts() {
        val notes = HomeAlerts.active()
        listening.notifications(notes)
        val alerts = if (personal.getBoolean("previews", true)) notes else emptyList()
        slots.forEachIndexed { i, row ->
            val n = i + 1
            if (!row.isVisible) return@forEachIndexed
            val app = favourite(n) ?: return@forEachIndexed
            val preview = alerts.firstOrNull {
                it.packageName == app.appPackage && it.user == app.user && !listening.displays(it)
            }?.summary().orEmpty()
            val label = app.choiceLabel(prefs.getAppName(n))
            row.maxLines = if (preview.isEmpty()) 1 else 2
            row.text = if (preview.isEmpty()) label else android.text.SpannableString("$label\n$preview").apply {
                setSpan(android.text.style.RelativeSizeSpan(.74f), label.length + 1, length, 0)
                setSpan(android.text.style.ForegroundColorSpan(requireContext().highlight), label.length + 1, length, 0)
            }
        }
    }

    private val slots get() = with(binding) {
        listOf(homeApp1, homeApp2, homeApp3, homeApp4, homeApp5, homeApp6, homeApp7, homeApp8)
    }
    private val personal get() = requireContext().personal
    internal var apps = emptyList<AppModel>()
        private set
    internal val appCatalogue: androidx.lifecycle.LiveData<List<AppModel>> get() = viewModel.visibleApps

    internal fun favourite(n: Int): AppModel? {
        val folder = prefs.folderId(n)
        if (folder != null) return folders.all.find { it.id == folder }
        return apps.resolve(prefs.getAppPackage(n), prefs.getAppUser(n), prefs.getAppActivityClassName(n),
            prefs.getShortcutId(n).takeIf { prefs.getIsShortcut(n) })
    }

    internal fun refreshHomeLayout() {
        if (prefs.showStatusBar) requireActivity().window.showStatusBar() else requireActivity().window.hideStatusBar()
        setHomeAlignment()
        populateHomeScreen()
        refreshIndex()
        widgets.refresh()
        briefing.render()
    }

    internal fun previewTint(amount: Int) {
        val layout = _binding?.mainLayout ?: return
        val base = if (layout.context.dark) 0x071116 else 0xffffff
        layout.setBackgroundColor(base or (((amount.coerceIn(0, 100) * 255 + 50) / 100) shl 24))
    }

    private fun fitHomeRows() = with(binding) {
        val ctx = root.context
        val hasFooter = setDefaultLauncher.isVisible || ctx.stackIds(BOTTOM_STACK).isNotEmpty()
        val bottom = if (hasFooter) 106 else ctx.homeSpace.bottom
        homeScroll.setBottomSpace(bottom, 0)
        // Reserve horizontal space for actions when the last rows share their vertical space.
        val extra = if (bottom < 106) ctx.px(if (quick.isVisible) 78 else 26) else 0
        if (homeAppsLayout.paddingRight != extra) homeAppsLayout.setPadding(0, 0, extra, 0)
    }

    private fun populateHomeScreen() {
        val ctx = requireContext()
        populateDateTime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) populateScreenTime()
        binding.date.setTextColor(ctx.highlight)
        binding.homeSettings.setColorFilter(ctx.ink)
        binding.setDefaultLauncher.setTextColor(ctx.highlight)
        binding.clock.apply {
            val layout = personal.clockLayout
            val face = ctx.face(personal.getString("clock", "sans-serif-light"))
            setTypeface(face, if (prefs.boldFont) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            format12Hour = layout.twelve
            format24Hour = layout.full
            maxLines = if (layout == ClockLayout.STACK) 2 else 1
            val available = resources.displayMetrics.widthPixels - ctx.px(86)
            val sample = if (android.text.format.DateFormat.is24HourFormat(ctx)) layout.full else layout.twelve
            val width = android.graphics.Paint(paint).apply {
                textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                    layout.size.toFloat(), resources.displayMetrics)
            }.measureText(sample.substringBefore('\n').replace("h", "88").replace("a", "PM")
                .replace(Regex("[Hms]"), "8"))
            textSize = layout.size * minOf(1f, available / width)
        }
        binding.quick.isVisible = !personal.getBoolean("hideButton", false)
        val settingsMargin = ctx.px(if (binding.quick.isVisible) 76 else 20)
        val params = binding.homeSettings.layoutParams as FrameLayout.LayoutParams
        if (params.marginEnd != settingsMargin) {
            params.marginEnd = settingsMargin
            binding.homeSettings.layoutParams = params
        }
        styleButton()
        previewTint(personal.wallpaperTint)
        binding.rail.ink = ctx.ink
        binding.rail.accent = ctx.accent
        binding.rail.quietAtRest = personal.getBoolean("hideRail", false) && drawer == null
        binding.rail.invalidate()
        (binding.setDefaultLauncher.layoutParams as FrameLayout.LayoutParams).rightMargin =
            ctx.px(if (binding.quick.isVisible) 132 else 76)
        fitHomeRows()
        val showAdd = (1..Constants.MAX_FAVOURITES).none(prefs::hasFavourite) || !personal.getBoolean("hideAdd", true)
        val spacing = ctx.px(ctx.favouriteSpacing)
        var add: TextView? = null
        slots.forEachIndexed { index, row ->
            val n = index + 1
            val occupied = prefs.hasFavourite(n) && prefs.getAppName(n).isNotBlank()
            row.isVisible = occupied || (showAdd && add == null)
            row.minHeight = spacing
            if (!row.isVisible) {
                row.cancelIcon()
                return@forEachIndexed
            }
            val app = favourite(n)
            row.gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL
            row.styleRow(app, 32, prefs.getAppName(n))
            if (app is AppModel.Folder) row.showFolderIcon(32)
            row.setTextColor(if (occupied) ctx.ink else ctx.highlight)
            if (occupied) {
                row.maxLines = 1
                row.text = when {
                    app != null -> prefs.getAppName(n)
                    viewModel.visibleApps.value == null -> "…"
                    else -> getString(R.string.unavailable_favourite)
                }
            } else {
                add = row
                row.text = getString(R.string.add_favourite)
                row.textSize = 16f
            }
        }
        // Keep gaps left by removal out of the visible order.
        slots.forEach { it.bringToFront() }
        binding.suggestions.bringToFront()
        add?.bringToFront()
        renderAlerts()
        renderSuggestions()
    }

    internal fun renderSuggestions() {
        val box = _binding?.suggestions ?: return
        box.children.filterIsInstance<TextView>().forEach { it.cancelIcon() }
        box.removeAllViews()
        box.isVisible = false
        if (suggestions.selected.isEmpty()) return
        val slots = 1..Constants.MAX_FAVOURITES
        val occupied = slots.mapNotNull { favourite(it)?.ref }.toSet() + listening.displayed
        val free = Constants.MAX_FAVOURITES - slots.count(prefs::hasFavourite)
        if (free <= 0) return
        val ranked = suggestions.ranked(apps, occupied, free)
        if (ranked.isEmpty()) return
        val ctx = requireContext()
        box.addView(TextView(ctx).apply {
            setText(R.string.suggested_apps)
            textSize = 14f
            setTextColor(ctx.highlight)
            gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL
            minHeight = ctx.px(32)
            ViewCompat.setAccessibilityHeading(this, true)
        }, -1, -2)
        for (app in ranked) box.addView(TextView(ctx).apply {
            styleRow(app, 32)
            text = app.appLabel
            setTextColor(ctx.ink)
            gravity = prefs.homeAlignment or Gravity.CENTER_VERTICAL
            minHeight = ctx.px(ctx.favouriteSpacing)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { launch(app) }
            setOnLongClickListener {
                Actions(ctx, app.appLabel).apply {
                    row("Add to favourites") { pin(app) }
                    row("Stop suggesting") {
                        suggestions.choose(suggestions.selected - app.ref)
                        renderSuggestions()
                    }
                    row("Manage suggestions") { HomeLayout(this@HomeFragment).suggestionSettings() }
                }.show()
                true
            }
            setOnTouchListener(getViewSwipeTouchListener(ctx, this) { appPopup(app) })
        }, -1, -2)
        box.isVisible = true
    }

    private fun observeApps() {
        appCatalogue.observe(viewLifecycleOwner) {
            apps = it
            widgets.updateVisibility()
            refreshIndex()
            populateHomeScreen()
        }
    }

    private fun openWithPause(app: AppModel, flag: Int) {
        requireContext().withPause(app) {
            if (isResumed && apps.any { it.ref == app.ref }) {
                viewModel.selectedApp(app, flag)
                closeDrawer()
            }
        }
    }

    internal fun launch(app: AppModel) = openWithPause(app, Constants.FLAG_LAUNCH_APP)

    private fun styleButton() {
        val ctx = requireContext()
        val value = personal.getString("tap", "search")
        val folder = folders.all.find { it.ref == value }
        val app = apps.find { it.ref == value }
        val (title, icon) = when {
            value == "drawer" -> "All apps" to Glyph.HOME
            value == "widgets" -> "Widgets" to Glyph.WIDGETS
            folder != null -> folder.appLabel to Glyph.FILES
            app != null -> app.appLabel to Glyph.suggestions(app.appLabel, app.appPackage).firstOrNull()
            else -> "Search apps" to null
        }
        binding.quick.apply {
            val ink = ctx.ink
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setPadding(ctx.px(14))
            if (icon == null && app == null) {
                setImageResource(R.drawable.ic_quick)
                setColorFilter(ink)
            } else {
                clearColorFilter()
                setImageDrawable(PersonalGlyph(ink, false, icon, title))
            }
            contentDescription = "$title. Hold to personalise"
        }
    }

    private fun launchRef(key: String) {
        val ref = personal.getString(key, null) ?: if (key == "tap") "search" else "drawer"
        when (ref) {
            "search", "drawer" -> showDrawer(keyboard = ref == "search")
            "widgets" -> widgets.open("button:$key")
            else -> {
                val folder = folders.all.firstOrNull { it.ref == ref }
                val app = apps.firstOrNull { it.ref == ref }
                when {
                    folder != null -> folders.open(folder)
                    app != null -> launch(app)
                    else -> showDrawer(keyboard = key == "tap")
                }
            }
        }
    }

    private fun openSettings(scroll: Int = 0) {
        if (isResumed && findNavController().currentDestination?.id == R.id.mainFragment) {
            findNavController().navigate(R.id.action_mainFragment_to_settingsFragment,
                bundleOf("settingsScroll" to scroll))
        }
    }

    private fun bindControls() {
        binding.rail.jump = { letter, released ->
            if (letter == HOME_MARK) {
                if (released) closeDrawer(animate = !startedDragOnHome)
            } else {
                if (drawer == null) startedDragOnHome = true
                showDrawer(keyboard = false, animate = false)?.jumpTo(letter, preview = !released)
            }
            if (released) startedDragOnHome = false
        }
        binding.rail.cancelled = {
            if (startedDragOnHome) closeDrawer() else drawer?.endPreview()
            startedDragOnHome = false
        }
        binding.quick.setOnClickListener { launchRef("tap") }
        ViewCompat.addAccessibilityAction(binding.quick, getString(R.string.secondary_action)) { _, _ ->
            launchRef("up")
            true
        }
        binding.quick.setOnLongClickListener {
            personalise()
            true
        }
        binding.quick.setOnTouchListener(object : OnSwipeTouchListener(requireContext(), binding.quick) {
            override fun onSwipeUp() { launchRef("up") }
        })
    }

    private fun actionName(key: String): String {
        val ref = personal.getString(key, if (key == "tap") "search" else "drawer")
        return when (ref) {
            "search" -> "Search"
            "drawer" -> "All apps"
            "widgets" -> "Widgets"
            else -> folders.all.find { it.ref == ref }?.appLabel
                ?: apps.find { it.ref == ref }?.choiceLabel() ?: "Unavailable"
        }
    }

    private fun chooseAction(key: String) {
        fun assign(value: String) {
            personal.edit { putString(key, value) }
            styleButton()
        }
        Actions(requireContext(), if (key == "tap") "Button tap" else "Swipe up").apply {
            row("Search") { assign("search") }
            row("All apps") { assign("drawer") }
            row("App or shortcut") {
                chooseApp("Choose an app or shortcut", apps) { assign(it.ref) }
            }
            row("Folder") { folders.pick { assign(it.ref) } }
            row("Widget stack") {
                assign("widgets")
                widgets.manage("button:$key")
            }
        }.show()
    }

    private val appearance = Appearance(this) {
        refreshHomeLayout()
        drawer?.refreshIcons()
    }

    private fun editFavourites() = FavouriteEditor(this) {
        populateHomeScreen()
    }.show()

    private fun personalise() {
        Actions(requireContext(), "Personalise").apply {
            row(getString(R.string.edit_favourites), Glyph.STAR) { editFavourites() }
            row("Home layout", Glyph.HOME) { HomeLayout(this@HomeFragment).show() }
            row(getString(R.string.home_widgets), Glyph.WIDGETS) { widgets.manageHome() }
            row("Appearance", Glyph.PALETTE) { appearance.show() }
            row("Wallpaper", Glyph.PHOTO) { wallpaper.choose() }
            row("At a glance", Glyph.WEATHER) { briefing.settings() }
            row("Folders", Glyph.FILES) { folders.manage() }
            row("Headphones and speakers", Glyph.HEADPHONES) { listening.settings() }
            row("Button actions", Glyph.BUTTON) {
                Actions(requireContext(), "Button actions").apply {
                    row("Tap   ·   ${actionName("tap")}") { chooseAction("tap") }
                    row("Swipe up   ·   ${actionName("up")}") { chooseAction("up") }
                    note("Hold the button to personalise your home screen.")
                }.show()
            }
            row("Focus and time reminders", Glyph.FOCUS) { focusSettings() }
            row(getString(R.string.launcher_settings), Glyph.SETTINGS) { openSettings() }
        }.show()
    }

    private fun focusSettings() {
        Actions(requireContext(), "Focus").apply {
            row("Time reminders") { breaks.show() }
            row("Pause before opening") {
                val choices = apps.filterIsInstance<AppModel.App>().distinctBy { it.user to it.appPackage }
                val paused = personal.getStringSet("pause", emptySet()).orEmpty()
                chooseApps("Pause for three seconds", choices, paused, { "${it.profileKey}|${it.appPackage}" }) {
                    personal.edit { putStringSet("pause", it) }
                }
            }
        }.show()
    }

    internal fun pin(app: AppModel) {
        val limit = Constants.MAX_FAVOURITES
        val existing = (1..limit).firstOrNull { favourite(it)?.ref == app.ref }
        val n = existing ?: (1..limit).firstOrNull { !prefs.hasFavourite(it) }
        if (n == null) {
            requireContext().showToast("All $limit favourites are in use. Hold one to replace it.")
            return
        }
        if (!prefs.hasFavourite(n)) prefs.saveFavourite(n, app)
        closeDrawer()
        populateHomeScreen()
    }

    internal fun appPopup(app: AppModel) = folders.appPopup(app, app.appLabel)

    internal fun changeIcon(app: AppModel) = appearance.iconAssistant(app)

    internal fun inPlayer(note: android.service.notification.StatusBarNotification) = listening.displays(note)

    private fun popup(n: Int) {
        val app = favourite(n) ?: return editFavourite(n)
        if (app is AppModel.Folder) return folders.open(app)
        folders.appPopup(app, prefs.getAppName(n)) {
            row("Edit favourite", Glyph.STAR) { editFavourite(n) }
        }
    }

    private fun editFavourite(n: Int) {
        if (!prefs.hasFavourite(n)) return editFavourites()
        val app = favourite(n)
        val title = if (app != null) prefs.getAppName(n) else "Unavailable favourite"
        Actions(requireContext(), title).apply {
            if (app is AppModel.Folder) {
                row("Open folder") { folders.open(app) }
            } else if (app != null) {
                row("Pop-up and shortcuts") { popup(n) }
                row("Change icon") { changeIcon(app) }
            }
            val filled = (1..Constants.MAX_FAVOURITES).filter { prefs.hasFavourite(it) }
            fun move(to: Int?) {
                prefs.moveFavourite(n, to)
                populateHomeScreen()
            }
            filled.lastOrNull { it < n }?.let { row("Move up") { move(it) } }
            filled.firstOrNull { it > n }?.let { row("Move down") { move(it) } }
            if (app is AppModel.Folder) row("Rename folder") { folders.rename(app) }
            else if (app != null) row("Rename") {
                val field = android.widget.EditText(requireContext()).apply {
                    isSingleLine = true
                    setText(prefs.getAppName(n))
                    selectAll()
                }
                HomeDialog(requireContext()).setTitle("Rename favourite").setInput(field)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        prefs.renameFavourite(n, field.text.toString().trim().ifBlank { app.appLabel })
                        populateHomeScreen()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
            row("Edit favourites") { editFavourites() }
            row("Replace") { showAppList(n) }
            row("Remove from favourites") { move(null) }
        }.show()
    }

    private fun launchAppOrShortcut(
        appName: String, packageName: String, activityClassName: String?, shortcutId: String?,
        isShortcut: Boolean, userString: String, fallback: () -> Unit
    ) {
        if (packageName.isBlank()) {
            if (appName.isBlank()) showLongPressToast() else fallback()
            return
        }
        val app = apps.resolve(packageName, userString, activityClassName, shortcutId.takeIf { isShortcut })
        if (app != null) openWithPause(app, Constants.FLAG_LAUNCH_APP)
        else requireContext().showToast(R.string.app_not_found)
    }

    private fun launchApp(packageName: String, activityClassName: String?, userString: String) {
        val app = apps.resolve(packageName, userString, activityClassName, null)
        if (app != null) openWithPause(app, Constants.FLAG_LAUNCH_APP)
        else requireContext().showToast(R.string.app_not_found)
    }

    private fun homeAppClicked(location: Int) {
        if (!prefs.hasFavourite(location)) return editFavourites()
        val app = favourite(location) ?: return popup(location)
        if (app is AppModel.Folder) return folders.open(app)
        openWithPause(app, Constants.FLAG_LAUNCH_APP)
    }

    private fun openSwipeRightApp() {
        if (!prefs.swipeRightEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeRight,
            packageName = prefs.appPackageSwipeRight,
            activityClassName = prefs.appActivityClassNameRight,
            shortcutId = prefs.shortcutIdSwipeRight,
            isShortcut = prefs.isShortcutSwipeRight,
            userString = prefs.appUserSwipeRight,
            fallback = { openDialerApp(requireContext()) }
        )
    }

    private fun openSwipeLeftApp() {
        if (!prefs.swipeLeftEnabled) return
        launchAppOrShortcut(
            appName = prefs.appNameSwipeLeft,
            packageName = prefs.appPackageSwipeLeft,
            activityClassName = prefs.appActivityClassNameSwipeLeft,
            shortcutId = prefs.shortcutIdSwipeLeft,
            isShortcut = prefs.isShortcutSwipeLeft,
            userString = prefs.appUserSwipeLeft,
            fallback = { openCameraApp(requireContext()) }
        )
    }

    private val drawer get() = childFragmentManager.findFragmentById(R.id.liveDrawer) as? AppDrawerFragment
    private var startedDragOnHome = false

    internal fun setIndexVisible(show: Boolean) {
        _binding?.rail?.isVisible = show
    }

    internal fun refreshIndex() {
        binding.rail.letters = listOf(HOME_MARK) + folders.withFolders(apps).sections()
    }

    internal fun refreshDrawer() {
        populateHomeScreen()
        refreshIndex()
        drawer?.reload()
    }

    private var searchAfterDrag = false

    private fun enableDrawerBack() {
        binding.mainLayout.closeDrawer = { closeDrawer(animate = true) }
        binding.rail.quietAtRest = false
    }

    private fun ensureDrawer(keyboard: Boolean): AppDrawerFragment? {
        if (!isResumed || childFragmentManager.isStateSaved) return null
        drawer?.let { return it }
        val child = AppDrawerFragment().apply { arguments = bundleOf("keyboard" to keyboard) }
        enableDrawerBack()
        binding.liveDrawer.isVisible = true
        childFragmentManager.beginTransaction().add(R.id.liveDrawer, child).commitNow()
        return child
    }

    private fun prepareDrag(fromButton: Boolean): Boolean {
        val current = drawer
        if (current != null) {
            current.cancelPendingLaunch()
            return true
        }
        if (fromButton && personal.getString("up", "drawer") != "drawer") return false
        if (ensureDrawer(keyboard = false) == null) return false
        // Only show the keyboard after committing a swipe, never on a preview.
        searchAfterDrag = !fromButton && prefs.autoShowKeyboard
        return true
    }

    private fun drawerSettled(open: Boolean) {
        val child = drawer
        if (open) {
            if (searchAfterDrag && isResumed) child?.startSearch()
        } else {
            binding.mainLayout.closeDrawer = null
            binding.rail.quietAtRest = personal.getBoolean("hideRail", false)
            binding.rail.reset()
            binding.rail.isVisible = true
            if (child != null && !childFragmentManager.isStateSaved) {
                childFragmentManager.beginTransaction().remove(child).commitNow()
            }
        }
        searchAfterDrag = false
    }

    private fun showDrawer(keyboard: Boolean, animate: Boolean = true): AppDrawerFragment? {
        val existing = drawer
        val child = ensureDrawer(keyboard) ?: return null
        if (existing == null) binding.mainLayout.motion?.moveTo(true, animate)
        else if (keyboard) child.startSearch()
        return child
    }

    internal fun closeDrawer(animate: Boolean = false) {
        if (_binding == null || childFragmentManager.isStateSaved || drawer == null) return
        binding.mainLayout.motion?.moveTo(false, animate)
    }

    private fun showAppList(flag: Int, rename: Boolean = false, keyboard: Boolean = prefs.autoShowKeyboard) {
        if (!isResumed) return
        if (flag == Constants.FLAG_LAUNCH_APP) {
            showDrawer(keyboard)
            return
        }
        closeDrawer()
        findNavController().navigate(
            R.id.action_mainFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to flag, Constants.Key.RENAME to rename, "keyboard" to keyboard)
        )
    }

    private fun canLock() = prefs.lockModeOn &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || app.olauncher.helper.isAccessServiceEnabled(requireContext()))

    private fun doubleTapLock() {
        if (!canLock()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) lockPhone()
        else if (!app.olauncher.helper.MyAccessibilityService.lockScreen()) {
            requireContext().showToast(R.string.please_turn_on_double_tap_to_unlock)
        }
    }

    private fun lockPhone() {
        requireActivity().runOnUiThread {
            try {
                deviceManager.lockNow()
            } catch (e: SecurityException) {
                requireContext().showToast(getString(R.string.please_turn_on_double_tap_to_unlock), Toast.LENGTH_LONG)
                openSettings()
            } catch (e: Exception) {
                requireContext().showToast(getString(R.string.launcher_failed_to_lock_device), Toast.LENGTH_LONG)
                prefs.lockModeOn = false
            }
        }
    }

    private fun openScreenTimeDigitalWellbeing() {
        if (prefs.screenTimeAppPackage.isNotBlank()) {
            launchApp(
                prefs.screenTimeAppPackage,
                prefs.screenTimeAppClassName,
                prefs.screenTimeAppUser
            )
            return
        }
        val intent = Intent()
        try {
            intent.setClassName(
                Constants.DIGITAL_WELLBEING_PACKAGE_NAME,
                Constants.DIGITAL_WELLBEING_ACTIVITY
            )
            startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            try {
                intent.setClassName(
                    Constants.DIGITAL_WELLBEING_SAMSUNG_PACKAGE_NAME,
                    Constants.DIGITAL_WELLBEING_SAMSUNG_ACTIVITY
                )
                startActivity(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showLongPressToast() = requireContext().showToast(getString(R.string.long_press_to_select_app))

    private fun getSwipeGestureListener(context: Context) = object : OnSwipeTouchListener(context) {
        override fun onSwipeLeft() = openSwipeLeftApp()
        override fun onSwipeRight() = openSwipeRightApp()
        override fun onSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
        override fun onSwipeDown() = expandNotificationDrawer(requireContext())
        override fun onLongClick() = openSettings()
        override fun onDoubleClick() = doubleTapLock()
    }

    private fun getViewSwipeTouchListener(context: Context, view: View, swipe: () -> Unit) = object : OnSwipeTouchListener(context, view) {
        override fun onSwipeLeft() = openSwipeLeftApp()
        override fun onSwipeRight() = swipe()
        override fun onSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
        override fun onSwipeDown() = expandNotificationDrawer(requireContext())
    }

    override fun onDestroyView() {
        binding.mainLayout.motion?.dispose()
        binding.mainLayout.motion = null
        binding.mainLayout.closeDrawer = null
        super.onDestroyView()
        slots.forEach { it.cancelIcon() }
        binding.suggestions.children.filterIsInstance<TextView>().forEach { it.cancelIcon() }
        _binding = null
    }
}
