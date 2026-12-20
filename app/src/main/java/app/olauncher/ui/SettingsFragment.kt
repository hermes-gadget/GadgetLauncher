package app.olauncher.ui

import androidx.core.content.edit
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.navigation.fragment.findNavController
import app.olauncher.BuildConfig
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.databinding.FragmentSettingsBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isAccessServiceEnabled
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openUrl
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.showToast
import app.olauncher.helper.showLauncherSelector
import app.olauncher.listener.DeviceAdmin
import com.google.android.material.materialswitch.MaterialSwitch

internal const val HOME_EDITOR = "homeEditor"

class SettingsFragment : LauncherFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var componentName: ComponentName

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewModel.isOlauncherDefault()

        deviceManager = requireContext().getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(requireContext(), DeviceAdmin::class.java)
        checkAdminPermission()

        val ctx = requireContext()
        binding.settingsToolbar.fitTitle()
        binding.settingsToolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        if (savedInstanceState == null) {
            val scroll = arguments?.getInt("settingsScroll") ?: 0
            if (scroll > 0) binding.root.post { _binding?.root?.scrollTo(0, scroll) }
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val bars = insets.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.dimSearch.isChecked = ctx.personal.getBoolean("dimSearch", false)
        binding.dimSearch.setOnCheckedChangeListener { _, value ->
            ctx.personal.edit { putBoolean("dimSearch", value) }
        }
        binding.accent.setOnClickListener { chooseAccent(ctx) { populateAccent() } }
        populateAccent()
        populateKeyboardText()
        populateScreenTimeOnOff()
        populateLockSettings()
        populateAppThemeText()
        populateAlignment()
        populateStatusBar()
        populateDateTime()
        populateSwipeApps()
        initClickListeners()
        initObservers()

    }

    override fun onClick(view: View) {
        when (view.id) {
            R.id.hiddenApps -> showHiddenApps()
            R.id.screenTimeOnOff -> {
                val ctx = requireContext()
                val enabled = ctx.personal.getBoolean("screenTime", false) && ctx.appUsagePermissionGranted()
                ctx.personal.edit { putBoolean("screenTime", !enabled) }
                if (!enabled && !ctx.appUsagePermissionGranted()) {
                    HomeDialog(ctx).setTitle(R.string.screen_time).setMessage(R.string.app_usage_message)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.permission) { _, _ ->
                            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                                .onFailure { ctx.showToast("Usage access unavailable") }
                        }.show()
                }
                populateScreenTimeOnOff()
            }
            R.id.appInfo -> openAppInfo(requireContext(), Process.myUserHandle(), BuildConfig.APPLICATION_ID)
            R.id.setLauncher -> requireActivity().showLauncherSelector()
            R.id.toggleLock -> toggleLockMode()
            R.id.autoShowKeyboard -> toggleKeyboardText()
            R.id.openSingleMatch -> {
                prefs.openSingleMatch = !prefs.openSingleMatch
                populateKeyboardText()
            }
            R.id.chooseWallpaper -> findNavController().navigate(R.id.editWallpaper)
            R.id.alignment -> showAlignmentMenu()
            R.id.statusBar -> toggleStatusBar()
            R.id.dateTime -> findNavController().navigate(R.id.editClock)
            R.id.appThemeText -> showAppThemeMenu()
            R.id.swipeLeftApp -> editSwipe(left = true)
            R.id.swipeRightApp -> editSwipe(left = false)
            R.id.privacy -> about()
        }
    }

    private fun chooseAudioApps() {
        chooseApps("With headphones or a speaker", apps, personal.audioApps) { selected ->
            personal.edit {
                putStringSet("audioApps", selected)
                remove("music")
            }
        }
    }

    private fun choosePausedApps() {
        val choices = apps.filterIsInstance<AppModel.App>().distinctBy { it.user to it.appPackage }
        val paused = personal.getStringSet("pause", emptySet()).orEmpty()
        chooseApps("Pause for three seconds", choices, paused, { "${it.profileKey}|${it.appPackage}" }) {
            personal.edit { putStringSet("pause", it) }
        }
    }

    private fun actionName(key: String, default: String): String {
        return when (val ref = personal.getString(key, default)) {
            "none" -> getString(R.string.gesture_none)
            "search" -> getString(R.string.search_apps)
            "drawer" -> getString(R.string.all_applications)
            "widgets" -> getString(R.string.widget_stack)
            else -> folderEditor.all.find { it.ref == ref }?.appLabel
                ?: apps.find { it.ref == ref }?.choiceLabel() ?: getString(R.string.app_not_found)
        }
    }

    private fun chooseAction(key: String, title: Int) {
        fun assign(value: String) {
            personal.edit { putString(key, value) }
            populateSwipeApps()
        }
        Actions(requireContext(), getString(title)).apply {
            row(getString(R.string.gesture_none)) { assign("none") }
            row(getString(R.string.search_apps)) { assign("search") }
            row(getString(R.string.all_applications)) { assign("drawer") }
            row("App or shortcut") {
                chooseApp("Choose an app or shortcut", apps) { assign(it.ref) }
            }
            row("Folder") { folderEditor.pick { assign(it.ref) } }
            row(getString(R.string.widget_stack)) {
                assign("widgets")
                widgets.manage("button:$key")
            }
        }.show()
    }

    private fun about() {
        Actions(requireContext(), getString(R.string.app_name)).apply {
            note("Based on Olauncher by Tanuj and contributors   ·   GPL v3   ·   ${BuildConfig.VERSION_NAME}")
            note("Your choices are stored here. Android backup settings may apply. The launcher has no ads, analytics, subscriptions or wallpaper feed.")
            note("Calendar access shows upcoming events. Notification access enables previews, replies and media controls. Notification content is kept in memory only. Android widgets are supplied by the apps you choose.")
            note("Usage access powers screen time and optional reminders. Alerts require permission to send notifications. Double-tap lock uses Android accessibility or device administrator access.")
            note("Weather sends your place search and selected coordinates to Open-Meteo. Opening or refreshing an online theme catalogue contacts the address you provide. Shared themes contain appearance settings only.")
            row("Original Olauncher source") { requireContext().openUrl(Constants.URL_OLAUNCHER_GITHUB) }
        }.show()
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.toggleLock -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // Turning the service off needs no disclosure, turning it on does
                if (isAccessServiceEnabled(requireContext()))
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                else
                    showAccessibilityDialog()
            }
        }
        return true
    }

    private fun initClickListeners() {
        // These editors need a live Home surface for previews and folder actions.
        for (control in listOf(binding.homeWidgets, binding.homeLayout, binding.atAGlance, binding.folders)) {
            control.setOnClickListener {
                parentFragmentManager.setFragmentResult(HOME_EDITOR, bundleOf(
                    "target" to it.id, "settingsScroll" to binding.root.scrollY
                ))
                findNavController().popBackStack()
            }
        }
        binding.fonts.setOnClickListener { findNavController().navigate(R.id.editAppearance) }
        binding.themes.setOnClickListener { gallery.show() }
        binding.listAlignment.setOnClickListener {
            select(R.string.list_alignment, alignmentOptions(), prefs.appLabelAlignment) {
                prefs.appLabelAlignment = it
                populateAlignment()
            }
        }
        binding.editFavourites.setOnClickListener { FavouriteEditor(this).show() }
        binding.searchCommands.setOnClickListener { ActionPicker(this).commands() }
        binding.backupRestore.setOnClickListener { backup.show() }
        binding.homeProfiles.setOnClickListener {
            ProfileMenu(this) {
                populateAlignment()
                populateDateTime()
                viewModel.refreshHome(true)
            }.show()
        }
        binding.audioApps.setOnClickListener { chooseAudioApps() }
        binding.timeReminders.setOnClickListener { breaks.show() }
        binding.pauseApps.setOnClickListener { choosePausedApps() }
        binding.buttonTap.setOnClickListener { chooseAction("tap", R.string.button_tap) }
        binding.buttonSwipe.setOnClickListener { chooseAction("up", R.string.button_swipe) }
        binding.appInfo.setOnClickListener(this)
        binding.setLauncher.setOnClickListener(this)
        binding.hiddenApps.setOnClickListener(this)
        binding.displayPrivateSpace.setOnClickListener {
            prefs.showPrivateSpace = !prefs.showPrivateSpace
            binding.displayPrivateSpace.isChecked = prefs.showPrivateSpace
            viewModel.clearPrivateSpace()
            viewModel.getPrivateSpaceAppList()
        }
        binding.autoShowKeyboard.setOnClickListener(this)
        binding.openSingleMatch.setOnClickListener(this)
        binding.toggleLock.setOnClickListener(this)
        binding.screenTimeOnOff.setOnClickListener(this)
        binding.chooseWallpaper.setOnClickListener(this)
        binding.alignment.setOnClickListener(this)
        binding.statusBar.setOnClickListener(this)
        binding.dateTime.setOnClickListener(this)
        binding.swipeLeftApp.setOnClickListener(this)
        binding.swipeRightApp.setOnClickListener(this)
        binding.appThemeText.setOnClickListener(this)

        binding.privacy.setOnClickListener(this)
        for (control in listOf(binding.homeProfiles, binding.accent, binding.dateTime, binding.alignment, binding.chooseWallpaper,
            binding.appThemeText, binding.listAlignment, binding.swipeLeftApp, binding.swipeRightApp,
            binding.buttonTap, binding.buttonSwipe)) {
            val row = control.parent as ViewGroup
            val label = row.getChildAt(0) as android.widget.TextView
            label.labelFor = control.id
            row.setOnClickListener { control.performClick() }
        }

        binding.toggleLock.setOnLongClickListener(this)
    }

    private val gallery = ThemeGallery(this) { populateAccent() }
    private val backup = BackupMenu(this)

    internal fun onBackupRestored() {
        val host = requireActivity()
        viewModel.getAppList()
        viewModel.refreshHome(true)
        findNavController().popBackStack(R.id.mainFragment, false)
        host.showToast("Backup restored")
        host.recreate()
    }
    private val breaks = BreakSettings(this)

    private fun initObservers() {
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner) {
            binding.setLauncher.setText(if (it) R.string.change_default_launcher else R.string.set_as_default_launcher)
        }
        viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) { available ->
            binding.displayPrivateSpace.visibility = if (available) View.VISIBLE else View.GONE
            binding.displayPrivateSpace.isChecked = prefs.showPrivateSpace
        }
        viewModel.visibleApps.observe(viewLifecycleOwner) { populateSwipeApps() }
    }

    private fun populateAccent() {
        val ctx = requireContext()
        binding.accent.apply {
            text = ctx.personal.accentName
            val sample = swatch(ctx.personal.customAccent ?: ctx.personal.palette.accent)
            sample.setBounds(0, 0, ctx.px(20), ctx.px(20))
            compoundDrawablePadding = ctx.px(8)
            setCompoundDrawablesRelative(sample, null, null, null)
        }
        binding.chooseWallpaper.text = getString(R.string.tint_summary, personal.wallpaperTint)
        binding.setLauncher.setTextColor(ctx.highlight)
        for (toggle in listOf(binding.dimSearch, binding.autoShowKeyboard, binding.openSingleMatch,
            binding.displayPrivateSpace, binding.screenTimeOnOff, binding.toggleLock, binding.statusBar)) {
            toggle.applyAccent()
        }
    }

    private fun select(title: Int, options: List<Pair<Int, String>>, current: Int, apply: (Int) -> Unit) {
        HomeDialog(requireContext()).setTitle(title)
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), options.indexOfFirst { it.first == current }) { d, i ->
                d.dismiss()
                apply(options[i].first)
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun alignmentOptions() = listOf(
        Gravity.START to getString(R.string.left), Gravity.CENTER to getString(R.string.center),
        Gravity.END to getString(R.string.right)
    )

    private fun showAlignmentMenu() {
        val ctx = requireContext()
        val options = alignmentOptions()
        var gravity = prefs.homeAlignment
        val bottom = MaterialSwitch(ctx).apply {
            setText(R.string.align_bottom)
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
            setTextColor(ctx.getColor(R.color.settings_ink))
            setPadding(ctx.px(24), ctx.px(8), ctx.px(24), ctx.px(8))
            minHeight = ctx.px(56)
            isChecked = prefs.homeBottomAlignment
            applyAccent()
        }
        HomeDialog(ctx).setTitle(R.string.home_layout_alignment)
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), options.indexOfFirst { it.first == gravity }) { _, i ->
                gravity = options[i].first
            }
            .setView(bottom)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save_settings) { _, _ ->
                prefs.homeAlignment = gravity
                prefs.homeBottomAlignment = bottom.isChecked
                populateAlignment()
            }.show()
    }

    private fun showAppThemeMenu() {
        select(R.string.theme_mode, listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to getString(R.string.system_default),
            AppCompatDelegate.MODE_NIGHT_NO to getString(R.string.light),
            AppCompatDelegate.MODE_NIGHT_YES to getString(R.string.dark)
        ), prefs.appTheme, ::updateTheme)
    }

    // Only an explicit acceptance of the disclosure opens the accessibility settings.
    private fun showAccessibilityDialog() {
        HomeDialog(requireContext())
            .setTitle(R.string.accessibility_permission)
            .setMessage(R.string.accessibility_disclosure)
            .setNegativeButton(R.string.not_now, null)
            .setNeutralButton(R.string.not_working) { _, _ -> requireContext().openUrl(Constants.URL_DOUBLE_TAP) }
            .setPositiveButton(R.string.accept) { _, _ -> openAccessibilityService() }
            .show()
    }

    private fun toggleStatusBar() {
        prefs.showStatusBar = !prefs.showStatusBar
        populateStatusBar()
    }

    private fun populateStatusBar() {
        binding.root.clipToPadding = prefs.showStatusBar
        if (prefs.showStatusBar) {
            requireActivity().window.showStatusBar()
            binding.statusBar.isChecked = true
        } else {
            requireActivity().window.hideStatusBar()
            binding.statusBar.isChecked = false
        }
    }

    private fun populateDateTime() {
        binding.dateTime.text = getString(
            when (prefs.dateTimeVisibility) {
                Constants.DateTime.AUTO -> R.string.automatic
                Constants.DateTime.DATE_ONLY -> R.string.date
                Constants.DateTime.TIME_ONLY -> R.string.time_only
                Constants.DateTime.ON -> R.string.on
                else -> R.string.off
            }
        )
    }

    private fun showHiddenApps() {
        if (prefs.hiddenApps.isEmpty()) {
            requireContext().showToast(getString(R.string.no_hidden_apps))
            return
        }
        viewModel.getAppList()
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to Constants.FLAG_HIDDEN_APPS)
        )
    }

    private fun checkAdminPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            prefs.lockModeOn = deviceManager.isAdminActive(componentName)
    }

    private fun openAccessibilityService() {
        prefs.lockModeOn = true
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { requireContext().showToast("Accessibility settings unavailable") }
    }

    private fun toggleLockMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!isAccessServiceEnabled(requireContext())) {
                populateLockSettings()
                showAccessibilityDialog()
                return
            }
            prefs.lockModeOn = !prefs.lockModeOn
        } else {
            val isAdmin: Boolean = deviceManager.isAdminActive(componentName)
            if (isAdmin) {
                removeActiveAdmin("Admin permission removed.")
                prefs.lockModeOn = false
            } else {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
                intent.putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    getString(R.string.admin_permission_message)
                )
                runCatching { startActivity(intent) }
                    .onFailure { requireContext().showToast(R.string.unable_to_open_app) }
            }
        }
        populateLockSettings()
    }

    private fun removeActiveAdmin(toastMessage: String? = null) {
        try {
            deviceManager.removeActiveAdmin(componentName) // for backward compatibility
            requireContext().showToast(toastMessage)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun toggleKeyboardText() {
        prefs.autoShowKeyboard = !prefs.autoShowKeyboard
        populateKeyboardText()
    }

    private fun updateTheme(appTheme: Int) {
        if (AppCompatDelegate.getDefaultNightMode() == appTheme) return
        prefs.appTheme = appTheme
        populateAppThemeText(appTheme)
        requireActivity().recreate()
    }

    private fun populateAppThemeText(appTheme: Int = prefs.appTheme) {
        when (appTheme) {
            AppCompatDelegate.MODE_NIGHT_YES -> binding.appThemeText.text = getString(R.string.dark)
            AppCompatDelegate.MODE_NIGHT_NO -> binding.appThemeText.text = getString(R.string.light)
            else -> binding.appThemeText.text = getString(R.string.system_default)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.isOlauncherDefault()
        checkAdminPermission()
        populateScreenTimeOnOff()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !isAccessServiceEnabled(requireContext())) {
            prefs.lockModeOn = false
        }
        populateLockSettings()
    }

    private fun populateScreenTimeOnOff() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            binding.screenTimeOnOff.isChecked = requireContext().personal.getBoolean("screenTime", false)
                && requireContext().appUsagePermissionGranted()
        } else binding.screenTimeOnOff.visibility = View.GONE
    }

    private fun populateKeyboardText() {
        binding.openSingleMatch.isChecked = prefs.openSingleMatch
        binding.autoShowKeyboard.isChecked = prefs.autoShowKeyboard
    }

    private fun populateAlignment() {
        val profiles = HomeProfiles(requireContext())
        binding.homeProfiles.text = profiles.names[profiles.active]
        val options = alignmentOptions().toMap()
        val home = options[prefs.homeAlignment] ?: getString(R.string.left)
        binding.alignment.text = if (prefs.homeBottomAlignment) getString(R.string.bottom_alignment_summary, home) else home
        binding.listAlignment.text = options[prefs.appLabelAlignment] ?: getString(R.string.left)
    }

    private fun populateLockSettings() {
        binding.toggleLock.isChecked = prefs.lockModeOn &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || isAccessServiceEnabled(requireContext()))
    }

    private fun populateSwipeApps() {
        binding.buttonTap.text = actionName("tap", "search")
        binding.buttonSwipe.text = actionName("up", "drawer")
        binding.swipeLeftApp.text = when {
            !prefs.swipeLeftEnabled -> getString(R.string.gesture_none)
            prefs.appPackageSwipeLeft.isBlank() -> prefs.appNameSwipeLeft
            else -> apps.resolve(prefs.appPackageSwipeLeft, prefs.appUserSwipeLeft, prefs.appActivityClassNameSwipeLeft,
                prefs.shortcutIdSwipeLeft.takeIf { prefs.isShortcutSwipeLeft })?.choiceLabel()
                ?: getString(R.string.app_not_found)
        }
        binding.swipeRightApp.text = when {
            !prefs.swipeRightEnabled -> getString(R.string.gesture_none)
            prefs.appPackageSwipeRight.isBlank() -> prefs.appNameSwipeRight
            else -> apps.resolve(prefs.appPackageSwipeRight, prefs.appUserSwipeRight, prefs.appActivityClassNameRight,
                prefs.shortcutIdSwipeRight.takeIf { prefs.isShortcutSwipeRight })?.choiceLabel()
                ?: getString(R.string.app_not_found)
        }
    }

    private fun editSwipe(left: Boolean) {
        val title = getString(if (left) R.string.swipe_left_app else R.string.swipe_right_app)
        chooseSwipeApp(title) { app ->
            prefs.saveSwipeApp(left, app)
            populateSwipeApps()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

}
