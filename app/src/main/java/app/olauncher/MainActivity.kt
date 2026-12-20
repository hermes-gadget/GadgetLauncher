package app.olauncher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.findNavController
import app.olauncher.ui.WidgetStack
import app.olauncher.ui.MenuBack
import app.olauncher.ui.HomeSurface
import app.olauncher.ui.CONFIGURE_WIDGET
import app.olauncher.data.Prefs
import app.olauncher.databinding.ActivityMainBinding
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.transparentNavigation
import app.olauncher.helper.showStatusBar
import app.olauncher.helper.hasBeenMinutes
import app.olauncher.helper.isEinkDisplay
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    internal val widgets = WidgetStack(this)
    internal var undoBar: com.google.android.material.snackbar.Snackbar? = null
    // Nested sheets and dialogs live above the navigation host. Track only this
    // activity's windows, without retaining dismissed editors or widget views.
    internal val overlays = java.util.Collections.newSetFromMap(java.util.WeakHashMap<android.app.Dialog, Boolean>())
    private val settingsBack by lazy { MenuBack(this) { onBackPressedDispatcher.onBackPressed() } }
    private var menuSession = 0
    internal var menuParent: (() -> Unit)? = null
        private set

    internal fun openMenuFrom(previous: () -> Unit, action: () -> Unit) {
        val session = menuSession
        val parent = menuParent
        menuParent = {
            if (session == menuSession && !isFinishing && !isDestroyed && !isChangingConfigurations)
                previous()
        }
        try {
            action()
        } finally {
            menuParent = parent
        }
    }

    private fun closeMenus(destroying: Boolean = false) {
        // Dialog cancellation is asynchronous. Home, profile loss and activity
        // teardown must invalidate pending returns before any listeners run.
        menuSession++
        overlays.filter { it.isShowing }.forEach { if (destroying) it.dismiss() else it.cancel() }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::navController.isInitialized) {
            when (navController.currentDestination?.id) {
                R.id.settingsFragment, R.id.clockFragment, R.id.wallpaperFragment, R.id.appearanceFragment ->
                    return settingsBack.dispatch(ev) { super.dispatchTouchEvent(it) }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private var resumedSinceStart = false
    internal var repeatingHome = false
        private set

    private lateinit var prefs: Prefs
    private lateinit var navController: NavController
    private lateinit var viewModel: MainViewModel
    private lateinit var binding: ActivityMainBinding
    private var timerJob: Job? = null
    private var profileReceiver: BroadcastReceiver? = null
    private var launcherAppsCallback: LauncherApps.Callback? = null

    override fun attachBaseContext(context: Context) {
        val newConfig = Configuration(context.resources.configuration)
        newConfig.fontScale *= Prefs(context).textSizeScale
        applyOverrideConfiguration(newConfig)
        super.attachBaseContext(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        if (isEinkDisplay()) prefs.appTheme = AppCompatDelegate.MODE_NIGHT_NO
        AppCompatDelegate.setDefaultNightMode(prefs.appTheme)
        super.onCreate(savedInstanceState)
        if (prefs.boldFont) theme.applyStyle(R.style.BoldFontOverlay, true)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.transparentNavigation()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        navController = this.findNavController(R.id.nav_host_fragment)
        viewModel = ViewModelProvider(this)[MainViewModel::class.java]

        val onBackPressedCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Back never leaves the home screen; elsewhere it pops the nav stack
                if (navController.currentDestination?.id != R.id.mainFragment)
                    navController.popBackStack()
                else viewModel.returnHome.call()
            }
        }
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)

        if (prefs.firstOpen) {
            viewModel.firstOpen(true)
            prefs.firstOpen = false
            viewModel.setDefaultClockApp()
        }

        viewModel.retireWallpaperFeed()
        registerShortcutCallback()

        observeProfiles()
    }

    private fun observeProfiles() {
        val lost = mutableSetOf(Intent.ACTION_MANAGED_PROFILE_REMOVED, Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
        val available = mutableSetOf(Intent.ACTION_MANAGED_PROFILE_ADDED, Intent.ACTION_MANAGED_PROFILE_AVAILABLE,
            Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
        if (Build.VERSION.SDK_INT >= 31) {
            lost.add(Intent.ACTION_PROFILE_INACCESSIBLE)
            available.add(Intent.ACTION_PROFILE_ACCESSIBLE)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            lost.add(Intent.ACTION_PROFILE_REMOVED)
            available.add(Intent.ACTION_PROFILE_ADDED)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            lost.add(Intent.ACTION_PROFILE_UNAVAILABLE)
            available.add(Intent.ACTION_PROFILE_AVAILABLE)
        }
        val filter = IntentFilter().apply { (lost + available).forEach { addAction(it) } }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action in lost) {
                    // Pickers and pop-ups may have copied profile labels into their rows.
                    closeMenus()
                    val user = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_USER, android.os.UserHandle::class.java)
                    viewModel.dropProfile(user)
                }
                viewModel.isPrivateSpaceToggling = false
                packagesChanged()
            }
        }
        profileReceiver = receiver
        // This filter accepts only Android's protected profile broadcasts.
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, filter)
    }

    override fun onStart() {
        super.onStart()
        checkTheme()
    }

    override fun onResume() {
        super.onResume()
        viewModel.isPrivateSpaceToggling = false
        if (!repeatingHome) viewModel.getAppList(onlyIfChanged = true)
    }

    override fun onPostResume() {
        super.onPostResume()
        resumedSinceStart = true
        repeatingHome = false
    }

    private fun packagesChanged() {
        app.olauncher.ui.invalidateIcons()
        viewModel.getAppList()
    }

    private fun registerShortcutCallback() {
        val launcherApps = getSystemService(LauncherApps::class.java)
        launcherAppsCallback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: android.os.UserHandle) {
                viewModel.suggestions.forget(packageName, user)
                packagesChanged()
            }
            override fun onPackageAdded(packageName: String, user: android.os.UserHandle) = packagesChanged()
            override fun onPackageChanged(packageName: String, user: android.os.UserHandle) = packagesChanged()
            override fun onPackagesAvailable(
                packageNames: Array<out String>,
                user: android.os.UserHandle,
                replacing: Boolean,
            ) = packagesChanged()

            override fun onPackagesUnavailable(
                packageNames: Array<out String>,
                user: android.os.UserHandle,
                replacing: Boolean,
            ) = packagesChanged()

            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: MutableList<ShortcutInfo>,
                user: android.os.UserHandle,
            ) {
                viewModel.getAppList()
            }
        }
        launcherApps.registerCallback(launcherAppsCallback!!)
    }

    override fun onStop() {
        undoBar?.dismiss()
        undoBar = null
        resumedSinceStart = false
        repeatingHome = false
        // A document picker, widget configuration or permission screen must be able to
        // deliver its result to the fragment that launched it.
        viewModel.clearPrivateSpace()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::prefs.isInitialized) {
            if (prefs.showStatusBar) window.showStatusBar() else window.hideStatusBar()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Android pauses and resumes the singleTask activity even when Home
        // was already in front. Leave the list, widget and scroll position alone.
        val surface = findViewById<HomeSurface>(R.id.mainLayout)
        val alreadyHome = resumedSinceStart && intent?.hasCategory(Intent.CATEGORY_HOME) == true &&
            navController.currentDestination?.id == R.id.mainFragment &&
            surface != null && surface.closeDrawer == null && overlays.none { it.isShowing }
        if (alreadyHome) {
            repeatingHome = lifecycle.currentState == androidx.lifecycle.Lifecycle.State.STARTED
            return
        }
        repeatingHome = false
        backToHomeScreen()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppCompatDelegate.setDefaultNightMode(prefs.appTheme)
    }

    private fun backToHomeScreen() {
        if (viewModel.isPrivateSpaceToggling) return
        closeMenus()
        viewModel.returnHome.call()
        if (navController.currentDestination?.id != R.id.mainFragment)
            navController.popBackStack(R.id.mainFragment, false)
    }

    private fun checkTheme() {
        timerJob?.cancel()
        timerJob = lifecycleScope.launch {
            delay(200)
            val themeMismatch =
                (prefs.appTheme == AppCompatDelegate.MODE_NIGHT_YES && getColorFromAttr(R.attr.primaryColor) != getColor(R.color.white))
                        || (prefs.appTheme == AppCompatDelegate.MODE_NIGHT_NO && getColorFromAttr(R.attr.primaryColor) != getColor(R.color.black))
            // If recreating doesn't fix the theme (e.g. an OEM ROM overriding it), don't recreate in an endless loop (#734)
            if (themeMismatch && prefs.launcherRestartTimestamp.hasBeenMinutes(1)) {
                prefs.launcherRestartTimestamp = System.currentTimeMillis()
                recreate()
            }
        }
    }

    override fun onDestroy() {
        closeMenus(destroying = true)
        launcherAppsCallback?.let {
            getSystemService(LauncherApps::class.java).unregisterCallback(it)
        }
        profileReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CONFIGURE_WIDGET) widgets.finish(resultCode == Activity.RESULT_OK)
    }
}
