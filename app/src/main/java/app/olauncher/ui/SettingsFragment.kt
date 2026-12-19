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
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.bundleOf
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.findNavController
import app.olauncher.BuildConfig
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.DialogNotWorkingBinding
import app.olauncher.databinding.DialogTextSizeBinding
import app.olauncher.databinding.FragmentSettingsBinding
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.createDialog
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isAccessServiceEnabled
import app.olauncher.helper.isTablet
import app.olauncher.helper.openAppInfo
import app.olauncher.helper.openUrl
import app.olauncher.helper.OlDialog
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.showToast
import app.olauncher.helper.showLauncherSelector
import app.olauncher.listener.DeviceAdmin

class SettingsFragment : BaseFragment(), View.OnClickListener, View.OnLongClickListener {

    private lateinit var prefs: Prefs
    private lateinit var viewModel: MainViewModel
    private lateinit var deviceManager: DevicePolicyManager
    private lateinit var componentName: ComponentName

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private var dialog: OlDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = Prefs(requireContext())
        viewModel = activity?.run {
            ViewModelProvider(this)[MainViewModel::class.java]
        } ?: throw Exception("Invalid Activity")
        viewModel.isOlauncherDefault()

        deviceManager = requireContext().getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(requireContext(), DeviceAdmin::class.java)
        checkAdminPermission()

        val ctx = requireContext()
        binding.settingsToolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            val bars = insets.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            root.setPadding(bars.left, bars.top, bars.right, bars.bottom + ctx.px(24))
            insets
        }
        binding.chooseWallpaper.setText(R.string.pick_wallpaper)
        binding.dimSearch.isChecked = ctx.personal.getBoolean("dimSearch", false)
        binding.dimSearch.setOnCheckedChangeListener { _, value ->
            ctx.personal.edit { putBoolean("dimSearch", value) }
        }
        binding.accent.setOnClickListener { chooseAccent(ctx) { populateAccent() } }
        populateAccent()
        binding.homeAppsNum.text = getString(R.string.number_value, minOf(prefs.homeAppsNum, ctx.favouriteLimit))
        populateKeyboardText()
        populateScreenTimeOnOff()
        populateLockSettings()
        populateAppThemeText()
        populateTextSize()
        populateBoldFont()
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
                    showDialog(ctx.createDialog(
                        title = R.string.screen_time, message = R.string.app_usage_message, action = R.string.permission,
                        onAction = {
                            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                                .onFailure { ctx.showToast("Usage access unavailable") }
                        }
                    ))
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
            R.id.homeAppsNum -> showHomeAppsNumMenu()
            R.id.chooseWallpaper -> wallpaper.choose()
            R.id.alignment -> showAlignmentMenu()
            R.id.statusBar -> toggleStatusBar()
            R.id.dateTime -> showDateTimeMenu()
            R.id.appThemeText -> showAppThemeMenu()
            R.id.textSizeValue -> showTextSizeDialog()
            R.id.boldFont -> toggleBoldFont()

            R.id.swipeLeftApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_LEFT_APP)
            R.id.swipeRightApp -> showAppListIfEnabled(Constants.FLAG_SET_SWIPE_RIGHT_APP)

            R.id.personalise, R.id.fonts, R.id.editFavourites, R.id.homeWidgets -> {
                parentFragmentManager.setFragmentResult("personalise", bundleOf("target" to view.id))
                findNavController().popBackStack()
            }
            R.id.privacy -> about()
        }
    }

    private fun about() {
        Actions(requireContext(), getString(R.string.app_name)).apply {
            note("Based on Olauncher by Tanuj and contributors   ·   GPL v3   ·   ${BuildConfig.VERSION_NAME}")
            note("Your choices are stored here. Android backup settings may apply. The launcher has no ads, analytics, subscriptions or wallpaper feed.")
            note("Calendar access shows upcoming events. Notification access enables previews, replies and media controls. Notification content is kept in memory only. Android widgets are supplied by the apps you choose.")
            note("Usage access powers screen time and optional reminders. Alerts require permission to send notifications. Double-tap lock uses Android accessibility or device administrator access.")
            note("Weather sends your place search and selected coordinates to Open-Meteo. Opening or refreshing an online theme catalogue contacts the address you provide. Shared themes contain appearance settings only.")
            row("Android app info") { openAppInfo(requireContext(), Process.myUserHandle(), BuildConfig.APPLICATION_ID) }
            row("Original Olauncher source") { requireContext().openUrl(Constants.URL_OLAUNCHER_GITHUB) }
        }.show()
    }

    override fun onLongClick(view: View): Boolean {
        when (view.id) {
            R.id.alignment -> {
                prefs.appLabelAlignment = prefs.homeAlignment
                findNavController().navigate(R.id.action_settingsFragment_to_appListFragment)
                requireContext().showToast(getString(R.string.alignment_changed))
            }

            R.id.swipeLeftApp -> toggleSwipeLeft()
            R.id.swipeRightApp -> toggleSwipeRight()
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
        binding.editFavourites.setOnClickListener(this)
        binding.homeWidgets.setOnClickListener(this)
        binding.fonts.setOnClickListener(this)
        binding.appInfo.setOnClickListener(this)
        binding.setLauncher.setOnClickListener(this)
        binding.personalise.setOnClickListener(this)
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
        binding.homeAppsNum.setOnClickListener(this)
        binding.screenTimeOnOff.setOnClickListener(this)
        binding.chooseWallpaper.setOnClickListener(this)
        binding.alignment.setOnClickListener(this)
        binding.statusBar.setOnClickListener(this)
        binding.dateTime.setOnClickListener(this)
        binding.swipeLeftApp.setOnClickListener(this)
        binding.swipeRightApp.setOnClickListener(this)
        binding.appThemeText.setOnClickListener(this)
        binding.textSizeValue.setOnClickListener(this)
        binding.boldFont.setOnClickListener(this)

        binding.privacy.setOnClickListener(this)
        for (control in listOf(binding.dimSearch, binding.accent, binding.displayPrivateSpace, binding.homeAppsNum, binding.autoShowKeyboard, binding.openSingleMatch, binding.dateTime,
            binding.alignment, binding.screenTimeOnOff, binding.chooseWallpaper, binding.statusBar,
            binding.appThemeText, binding.textSizeValue, binding.boldFont, binding.swipeLeftApp,
            binding.swipeRightApp, binding.toggleLock)) {
            val row = control.parent as ViewGroup
            val label = row.getChildAt(0) as android.widget.TextView
            label.labelFor = control.id
            row.setOnClickListener { control.performClick() }
        }

        binding.alignment.setOnLongClickListener(this)
        binding.swipeLeftApp.setOnLongClickListener(this)
        binding.swipeRightApp.setOnLongClickListener(this)
        binding.toggleLock.setOnLongClickListener(this)
    }

    private val wallpaper = PersonalWallpaper(this)

    private fun initObservers() {
        viewModel.isOlauncherDefault.observe(viewLifecycleOwner) {
            binding.setLauncher.setText(if (it) R.string.change_default_launcher else R.string.set_as_default_launcher)
        }
        viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) { available ->
            binding.privateSpaceRow.visibility = if (available) View.VISIBLE else View.GONE
            binding.displayPrivateSpace.isChecked = prefs.showPrivateSpace
        }
        viewModel.homeAppAlignment.observe(viewLifecycleOwner) {
            populateAlignment()
        }
        viewModel.visibleApps.observe(viewLifecycleOwner) { populateSwipeApps() }
        viewModel.updateSwipeApps.observe(viewLifecycleOwner) { populateSwipeApps() }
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
        binding.setLauncher.setTextColor(ctx.highlight)
        for (toggle in listOf(binding.dimSearch, binding.autoShowKeyboard, binding.openSingleMatch,
            binding.displayPrivateSpace, binding.screenTimeOnOff, binding.toggleLock, binding.statusBar, binding.boldFont)) {
            val checked = intArrayOf(android.R.attr.state_checked)
            val states = arrayOf(checked, intArrayOf())
            toggle.trackTintList = android.content.res.ColorStateList(states,
                intArrayOf(ctx.highlight, ctx.getColorFromAttr(com.google.android.material.R.attr.colorSurfaceVariant)))
            toggle.thumbTintList = android.content.res.ColorStateList(states,
                intArrayOf(ctx.getColor(R.color.settings_surface), ctx.getColor(R.color.settings_detail)))
        }
    }

    private fun select(title: Int, options: List<Pair<Int, String>>, current: Int, apply: (Int) -> Unit) {
        HomeDialog(requireContext()).setTitle(title)
            .setSingleChoiceItems(options.map { it.second }.toTypedArray(), options.indexOfFirst { it.first == current }) { d, i ->
                d.dismiss()
                apply(options[i].first)
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun showHomeAppsNumMenu() {
        val max = requireContext().favouriteLimit
        select(R.string.apps_on_home_screen, (0..max).map { it to it.toString() },
            minOf(max, prefs.homeAppsNum), ::updateHomeAppsNum)
    }

    private fun showDateTimeMenu() {
        select(R.string.date_and_clock, listOf(
            Constants.DateTime.AUTO to getString(R.string.clock_auto),
            Constants.DateTime.ON to getString(R.string.date_and_clock),
            Constants.DateTime.TIME_ONLY to getString(R.string.time_only),
            Constants.DateTime.DATE_ONLY to getString(R.string.date_only),
            Constants.DateTime.OFF to getString(R.string.off)
        ), prefs.dateTimeVisibility, ::toggleDateTime)
    }

    private fun showAlignmentMenu() {
        Actions(requireContext(), getString(R.string.home_layout_alignment)).apply {
            row(getString(R.string.left)) { viewModel.updateHomeAlignment(Gravity.START) }
            row(getString(R.string.center)) { viewModel.updateHomeAlignment(Gravity.CENTER) }
            row(getString(R.string.right)) { viewModel.updateHomeAlignment(Gravity.END) }
            divider()
            row(getString(if (prefs.homeBottomAlignment) R.string.bottom_on else R.string.bottom_off)) {
                updateHomeBottomAlignment()
            }
        }.show()
    }

    private fun showAppThemeMenu() {
        select(R.string.theme_mode, listOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM to getString(R.string.system_default),
            AppCompatDelegate.MODE_NIGHT_NO to getString(R.string.light),
            AppCompatDelegate.MODE_NIGHT_YES to getString(R.string.dark)
        ), prefs.appTheme, ::updateTheme)
    }

    // Dialogs

    private fun showDialog(newDialog: OlDialog) {
        dialog?.dismiss()
        dialog = newDialog
        newDialog.showRespectingStatusBar()
    }

    private fun showTextSizeDialog() {
        var stepper: DialogTextSizeBinding? = null
        val dialog = requireContext().createDialog(R.string.text_size, R.string.okay) { container ->
            DialogTextSizeBinding.inflate(layoutInflater, container, false).also { stepper = it }.root
        }
        stepper?.apply {
            textSizeCurrent.text = formatScale(pendingOrCurrentTextSizeScale())
            textSizeMinus.setOnClickListener { adjustTextSizePreview(-0.1f, this) }
            textSizePlus.setOnClickListener { adjustTextSizePreview(0.1f, this) }
        }
        dialog.setOnDismissListener { applyTextSizeScale() }
        showDialog(dialog)
    }

    // Play policy: prominent disclosure and an explicit Accept before sending the user to
    // accessibility settings. Not now, the close icon, back or tapping outside never count as consent.
    private fun showAccessibilityDialog() {
        showDialog(
            requireContext().createDialog(
                title = R.string.accessibility_permission,
                action = R.string.accept,
                message = R.string.accessibility_disclosure,
                neutral = R.string.not_now,
                onAction = { openAccessibilityService() },
            ) { container ->
                DialogNotWorkingBinding.inflate(layoutInflater, container, false).root.apply {
                    setOnClickListener { requireContext().openUrl(Constants.URL_DOUBLE_TAP) }
                }
            }
        )
    }

    private fun toggleSwipeLeft() {
        prefs.swipeLeftEnabled = !prefs.swipeLeftEnabled
        if (prefs.swipeLeftEnabled) {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_left_app_enabled))
        } else {
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_left_app_disabled))
        }
    }

    private fun toggleSwipeRight() {
        prefs.swipeRightEnabled = !prefs.swipeRightEnabled
        if (prefs.swipeRightEnabled) {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColor))
            requireContext().showToast(getString(R.string.swipe_right_app_enabled))
        } else {
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
            requireContext().showToast(getString(R.string.swipe_right_app_disabled))
        }
    }

    private fun toggleStatusBar() {
        prefs.showStatusBar = !prefs.showStatusBar
        populateStatusBar()
    }

    private fun populateStatusBar() {
        if (prefs.showStatusBar) {
            requireActivity().window.showStatusBar()
            binding.statusBar.isChecked = true
        } else {
            requireActivity().window.hideStatusBar()
            binding.statusBar.isChecked = false
        }
    }

    private fun toggleDateTime(selected: Int) {
        prefs.dateTimeVisibility = selected
        populateDateTime()
        viewModel.toggleDateTime()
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

    private fun updateHomeAppsNum(num: Int) {
        binding.homeAppsNum.text = getString(R.string.number_value, num)
        prefs.homeAppsNum = num
        viewModel.refreshHome(true)
    }

    private var pendingTextSizeScale: Float = -1f

    private fun pendingOrCurrentTextSizeScale(): Float =
        if (pendingTextSizeScale > 0) pendingTextSizeScale else prefs.textSizeScale

    private fun formatScale(scale: Float): String = String.format(java.util.Locale.getDefault(), "%.1f", scale)

    private fun adjustTextSizePreview(delta: Float, dialogBinding: DialogTextSizeBinding) {
        val maxScale = if (isTablet(requireContext())) 2.0f else 1.5f
        val current = pendingOrCurrentTextSizeScale()
        val newScale = Math.round((current + delta) * 10f) / 10f
        val clamped = newScale.coerceIn(0.5f, maxScale)
        if (clamped == current) return
        pendingTextSizeScale = clamped
        val formatted = formatScale(clamped)
        binding.textSizeValue.text = formatted
        dialogBinding.textSizeCurrent.text = formatted
    }

    private fun applyTextSizeScale() {
        if (pendingTextSizeScale < 0 || prefs.textSizeScale == pendingTextSizeScale) {
            pendingTextSizeScale = -1f
            return
        }
        prefs.textSizeScale = pendingTextSizeScale
        pendingTextSizeScale = -1f
        val activity = activity ?: return
        if (!activity.isChangingConfigurations) activity.recreate()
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

    private fun populateTextSize() {
        binding.textSizeValue.text = formatScale(prefs.textSizeScale)
    }

    private fun toggleBoldFont() {
        prefs.boldFont = !prefs.boldFont
        populateBoldFont()
        requireActivity().recreate()
    }

    private fun populateBoldFont() {
        binding.boldFont.isChecked = prefs.boldFont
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
        } else binding.screenTimeLayout.visibility = View.GONE
    }

    private fun populateKeyboardText() {
        binding.openSingleMatch.isChecked = prefs.openSingleMatch
        binding.autoShowKeyboard.isChecked = prefs.autoShowKeyboard
    }

    private fun updateHomeBottomAlignment() {
        if (viewModel.isOlauncherDefault.value != true) {
            requireContext().showToast(getString(R.string.please_set_olauncher_as_default_first), Toast.LENGTH_LONG)
            return
        }
        prefs.homeBottomAlignment = !prefs.homeBottomAlignment
        populateAlignment()
        viewModel.updateHomeAlignment(prefs.homeAlignment)
    }

    private fun populateAlignment() {
        when (prefs.homeAlignment) {
            Gravity.START -> binding.alignment.text = getString(R.string.left)
            Gravity.CENTER -> binding.alignment.text = getString(R.string.center)
            Gravity.END -> binding.alignment.text = getString(R.string.right)
        }
    }

    private fun populateLockSettings() {
        binding.toggleLock.isChecked = prefs.lockModeOn &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || isAccessServiceEnabled(requireContext()))
    }

    private fun populateSwipeApps() {
        val apps = viewModel.visibleApps.value.orEmpty()
        binding.swipeLeftApp.text = if (prefs.appPackageSwipeLeft.isBlank()) prefs.appNameSwipeLeft else
            apps.resolve(prefs.appPackageSwipeLeft, prefs.appUserSwipeLeft, prefs.appActivityClassNameSwipeLeft,
                prefs.shortcutIdSwipeLeft.takeIf { prefs.isShortcutSwipeLeft })?.choiceLabel()
                ?: getString(R.string.app_not_found)
        binding.swipeRightApp.text = if (prefs.appPackageSwipeRight.isBlank()) prefs.appNameSwipeRight else
            apps.resolve(prefs.appPackageSwipeRight, prefs.appUserSwipeRight, prefs.appActivityClassNameRight,
                prefs.shortcutIdSwipeRight.takeIf { prefs.isShortcutSwipeRight })?.choiceLabel()
                ?: getString(R.string.app_not_found)
        if (!prefs.swipeLeftEnabled)
            binding.swipeLeftApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
        if (!prefs.swipeRightEnabled)
            binding.swipeRightApp.setTextColor(requireContext().getColorFromAttr(R.attr.primaryColorTrans50))
    }

    private fun showAppListIfEnabled(flag: Int) {
        if ((flag == Constants.FLAG_SET_SWIPE_LEFT_APP) and !prefs.swipeLeftEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        if ((flag == Constants.FLAG_SET_SWIPE_RIGHT_APP) and !prefs.swipeRightEnabled) {
            requireContext().showToast(getString(R.string.long_press_to_enable))
            return
        }
        viewModel.getAppList()
        findNavController().navigate(
            R.id.action_settingsFragment_to_appListFragment,
            bundleOf(Constants.Key.FLAG to flag)
        )
    }

    override fun onDestroyView() {
        // Dismissing the text size dialog applies any pending scale via its dismiss listener
        dialog?.dismiss()
        dialog = null
        applyTextSizeScale()
        super.onDestroyView()
        _binding = null
    }

}
