package app.olauncher.ui

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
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
import androidx.navigation.fragment.findNavController
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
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

class HomeFragment : LauncherFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var deviceManager: DevicePolicyManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private var slots = emptyList<TextView>()
    private var pendingEditor: Bundle? = null
    private val expirePins = Runnable {
        if (_binding != null && prefs.expireFavourites()) populateHomeScreen()
    }

    private fun scheduleExpiry() {
        binding.root.removeCallbacks(expirePins)
        val next = (1..Constants.MAX_FAVOURITES).map(prefs::favouriteUntil).filter { it > 0 }.minOrNull() ?: return
        binding.root.postDelayed(expirePins, (next - System.currentTimeMillis()).coerceAtLeast(0L))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        deviceManager = context?.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

        val home = binding
        // Capture the original slot order once. The empty Add row can move to the end.
        slots = home.homeAppsLayout.children.filterIsInstance<TextView>().toList()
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
        // Fragment results can arrive at STARTED, while the slide from Settings is still running.
        parentFragmentManager.setFragmentResultListener(HOME_EDITOR, viewLifecycleOwner) { _, request ->
            pendingEditor = request
            if (isResumed) showPendingEditor()
        }
        viewModel.returnHome.observe(viewLifecycleOwner) {
            pendingEditor = null
            if (drawer != null) closeDrawer(animate = true)
        }
        if (drawer != null) {
            enableDrawerBack()
            home.mainLayout.motion?.moveTo(true, animate = false)
        }
        HomeAlerts.changed.observe(viewLifecycleOwner) { renderAlerts() }
    }

    private fun showPendingEditor() {
        val request = pendingEditor ?: return
        pendingEditor = null
        requireContext().openSubmenu({ openSettings(request.getInt("settingsScroll")) }) {
            when (request.getInt("target")) {
                R.id.homeWidgets -> widgets.manageHome()
                R.id.homeLayout -> HomeLayout(this).show()
                R.id.atAGlance -> briefing.settings()
                R.id.folders -> folders.manage()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val changed = prefs.expireFavourites()
        if ((activity as? MainActivity)?.repeatingHome == true && !changed) return
        binding.mainLayout.motion?.refreshMotionPreference()
        briefing.render()
        populateHomeScreen()
        viewModel.isOlauncherDefault()
        binding.rail.doubleTap = if (canLock()) ::doubleTapLock else null
        if (prefs.showStatusBar) requireActivity().window.showStatusBar() else requireActivity().window.hideStatusBar()
        showPendingEditor()
    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.clock -> openClockApp()
            R.id.date -> openCalendarApp()
            R.id.setDefaultLauncher -> requireActivity().showLauncherSelector()
            R.id.tvScreenTime -> openScreenTimeDigitalWellbeing()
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
        val drag = FavouriteDrag(binding, slots, prefs) { from, to ->
            changeFavourites("Favourites reordered") { prefs.reorderFavourite(from, to) }
            populateHomeScreen()
        }
        binding.mainLayout.favouriteDrag = drag
        slots.forEachIndexed { index, row ->
            val slot = index + 1
            row.setOnClickListener { homeAppClicked(slot) }
            row.setOnLongClickListener {
                editFavourite(slot)
                true
            }
            row.setOnTouchListener(object : OnSwipeTouchListener(context, row) {
                override fun onSwipeLeft() = openSwipeLeftApp()
                override fun onSwipeRight() = rightSwipe(slot)
                override fun onSwipeUp() = showAppList(Constants.FLAG_LAUNCH_APP)
                override fun onSwipeDown() = expandNotificationDrawer(context)
                override fun onHold(event: MotionEvent): ((MotionEvent) -> Unit)? =
                    if (drag.begin(slot, event)) drag::touch else null
            })
            ViewCompat.addAccessibilityAction(row, getString(R.string.open_popup)) { _, _ ->
                popup(slot)
                true
            }
            ViewCompat.addAccessibilityAction(row, getString(R.string.favourite_right_action)) { _, _ ->
                rightSwipe(slot)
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

        binding.date.text = requireContext().homeDate(personal.getBoolean("battery", !prefs.showStatusBar))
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
                if (prefs.expireFavourites()) populateHomeScreen()
                populateDateTime()
                widgets.updatePanels()
                if (System.currentTimeMillis() / 60_000L % 5 == 0L) briefing.render()
            }
        }
        listening.start()
    }

    override fun onPause() {
        binding.mainLayout.favouriteDrag?.cancel()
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

    internal fun refreshHomeLayout() {
        if (prefs.showStatusBar) requireActivity().window.showStatusBar() else requireActivity().window.hideStatusBar()
        setHomeAlignment()
        populateHomeScreen()
        refreshIndex()
        widgets.refresh()
        briefing.render()
    }

    private fun fitHomeRows() = with(binding) {
        homeScroll.fitFavouriteSpace(homeAppsLayout, setDefaultLauncher.isVisible, quick.isVisible)
    }

    private fun populateHomeScreen() {
        binding.mainLayout.favouriteDrag?.cancel()
        scheduleExpiry()
        val ctx = requireContext()
        populateDateTime()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) populateScreenTime()
        binding.date.setTextColor(ctx.highlight)
        binding.homeSettings.setColorFilter(ctx.ink)
        binding.setDefaultLauncher.setTextColor(ctx.highlight)
        binding.clock.showClock(personal.clockLayout, ctx.face(personal.getString("clock", LABEL_FONT)),
            prefs.boldFont, resources.displayMetrics.widthPixels - binding.column.paddingLeft - binding.column.paddingRight)
        binding.quick.isVisible = !personal.getBoolean("hideButton", false)
        val settingsMargin = ctx.px(if (binding.quick.isVisible) 76 else 20)
        val params = binding.homeSettings.layoutParams as FrameLayout.LayoutParams
        if (params.marginEnd != settingsMargin) {
            params.marginEnd = settingsMargin
            binding.homeSettings.layoutParams = params
        }
        styleButton()
        binding.mainLayout.setBackgroundColor(ctx.wallpaperShade(personal.wallpaperTint))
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
            value == "none" -> getString(R.string.gesture_none) to Glyph.BUTTON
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
            contentDescription = getString(R.string.quick_button_description, title)
        }
    }

    private fun launchRef(key: String) {
        val ref = personal.getString(key, null) ?: if (key == "tap") "search" else "drawer"
        when (ref) {
            "none" -> return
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
        if (personal.getString("up", "drawer") != "none") {
            ViewCompat.addAccessibilityAction(binding.quick, getString(R.string.secondary_action)) { _, _ ->
                launchRef("up")
                true
            }
        }
        binding.quick.setOnLongClickListener {
            openSettings()
            true
        }
        binding.quick.setOnTouchListener(object : OnSwipeTouchListener(requireContext(), binding.quick) {
            override fun onSwipeUp() { launchRef("up") }
        })
    }

    private val appearance = Appearance(this) {
        refreshHomeLayout()
        drawer?.refreshIcons()
    }

    private fun editFavourites() = FavouriteEditor(this) {
        refreshIndex()
        populateHomeScreen()
    }.show()

    internal fun pin(app: AppModel, until: Long = 0L) {
        prefs.expireFavourites()
        val limit = Constants.MAX_FAVOURITES
        val existing = (1..limit).firstOrNull { favourite(it)?.ref == app.ref }
        val n = existing ?: (1..limit).firstOrNull { !prefs.hasFavourite(it) }
        if (n == null) {
            requireContext().showToast("All $limit favourites are in use. Hold one to replace it.")
            return
        }
        if (existing == null) prefs.saveFavourite(n, app, until)
        else if (until != 0L && prefs.favouriteUntil(n) == 0L) {
            requireContext().showToast("Already a permanent favourite")
            return
        } else prefs.setFavouriteUntil(n, until)
        closeDrawer()
        populateHomeScreen()
    }

    internal fun appPopup(app: AppModel) = folders.appPopup(app, app.appLabel)

    internal fun changeIcon(app: AppModel) = appearance.iconAssistant(app)

    internal fun inPlayer(note: android.service.notification.StatusBarNotification) = listening.displays(note)

    private fun rightSwipe(slot: Int) {
        val action = QuickAction.decode(prefs.rightAction(slot))
        if (action == null || favourite(slot) == null) popup(slot) else runAction(action)
    }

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
            }
            val filled = (1..Constants.MAX_FAVOURITES).filter { prefs.hasFavourite(it) }
            fun move(to: Int?) {
                changeFavourites(if (to == null) "Favourite removed" else "Favourite moved") {
                    prefs.moveFavourite(n, to)
                }
                populateHomeScreen()
            }
            row("Edit favourites") { editFavourites() }
            row("Replace") { showAppList(n) }
            row("Remove from favourites") { move(null) }
            divider()
            if (app is AppModel.Folder) row("Rename folder") { folders.rename(app) }
            else if (app != null) row("Rename") {
                val field = android.widget.EditText(requireContext()).apply {
                    isSingleLine = true
                    setText(prefs.getAppName(n))
                    selectAll()
                }
                HomeDialog(requireContext()).setTitle("Rename favourite").setInput(field)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        changeFavourites("Favourite renamed") {
                            prefs.renameFavourite(n, field.text.toString().trim().ifBlank { app.appLabel })
                        }
                        populateHomeScreen()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
            if (app != null) {
                if (app !is AppModel.Folder && personal.iconStyle != IconStyle.NONE) {
                    row("Change icon") { changeIcon(app) }
                }
                val swipe = QuickAction.decode(prefs.rightAction(n))
                val label = if (swipe == null) "Pop-up and shortcuts"
                    else swipe.description(this@HomeFragment) ?: "Unavailable"
                row("Swipe right   ·   $label") {
                    fun assign(action: QuickAction?) {
                        if (favourite(n)?.ref == app.ref) {
                            changeFavourites("Swipe updated") { prefs.setRightAction(n, action?.encode()) }
                        }
                    }
                    ActionPicker(this@HomeFragment).choose("Swipe right", { assign(null) }, ::assign)
                }
                val until = prefs.favouriteUntil(n)
                row(if (until == 0L) "Make temporary" else "Temporary favourite") {
                    requireContext().pinDuration(until) { end ->
                        if (favourite(n)?.ref == app.ref) {
                            changeFavourites("Favourite updated") { prefs.setFavouriteUntil(n, end) }
                            scheduleExpiry()
                        }
                    }
                }
            }
            filled.lastOrNull { it < n }?.let { row("Move up") { move(it) } }
            filled.firstOrNull { it > n }?.let { row("Move down") { move(it) } }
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
        if (prefs.expireFavourites()) {
            populateHomeScreen()
            if (!prefs.hasFavourite(location)) return
        }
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
        pendingEditor = null
        binding.root.removeCallbacks(expirePins)
        binding.mainLayout.favouriteDrag?.cancel()
        binding.mainLayout.favouriteDrag = null
        binding.mainLayout.motion?.dispose()
        binding.mainLayout.motion = null
        binding.mainLayout.closeDrawer = null
        super.onDestroyView()
        slots.forEach { it.cancelIcon() }
        slots = emptyList()
        binding.suggestions.children.filterIsInstance<TextView>().forEach { it.cancelIcon() }
        _binding = null
    }
}
