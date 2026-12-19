package app.olauncher

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.UserHandle
import android.os.UserManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import app.olauncher.data.AppModel
import app.olauncher.data.AppSuggestions
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.SingleLiveEvent
import app.olauncher.helper.formattedTimeSpent
import app.olauncher.helper.getAppsList
import app.olauncher.helper.getPrivateSpaceApps
import app.olauncher.helper.getPrivateSpaceUserHandle
import app.olauncher.helper.hasBeenMinutes
import app.olauncher.helper.isOlauncherDefault
import app.olauncher.helper.isPackageInstalled
import app.olauncher.helper.isPrivateSpaceLocked
import app.olauncher.helper.showToast
import app.olauncher.helper.scheduleBreak
import app.olauncher.helper.usageStats.EventLogWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar


class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext by lazy { application.applicationContext }
    private val prefs = Prefs(appContext)
    internal val suggestions = AppSuggestions(appContext)

    val firstOpen = MutableLiveData<Boolean>()
    val refreshHome = MutableLiveData<Boolean>()
    val toggleDateTime = MutableLiveData<Unit>()
    val updateSwipeApps = MutableLiveData<Any>()
    val returnHome = SingleLiveEvent<Unit?>()
    val visibleApps = MutableLiveData<List<AppModel>>()
    private var appListJob: Job? = null
    val hiddenApps = MutableLiveData<List<AppModel>>()
    private var privateSpaceJob: Job? = null
    val isOlauncherDefault = MutableLiveData<Boolean>()
    val homeAppAlignment = MutableLiveData<Int>()
    val screenTimeValue = MutableLiveData<String>()
    private var screenTimeJob: Job? = null

    val privateSpaceApps = MutableLiveData<List<AppModel>?>()
    val privateSpaceLocked = MutableLiveData<Boolean>()
    val privateSpaceAvailable = MutableLiveData<Boolean>()

    // Suppress backToHomeScreen during Private Space lock/unlock auth
    var isPrivateSpaceToggling = false

    val resetLauncherLiveData = SingleLiveEvent<Unit?>()
    // Home button for recents feature disabled
    // val showRecentApps = SingleLiveEvent<Unit?>()

    fun selectedApp(appModel: AppModel, flag: Int) {
        if (appModel is AppModel.PrivateSpaceHeader || appModel is AppModel.Folder) return
        when (flag) {
            Constants.FLAG_LAUNCH_APP -> {
                when (appModel) {
                    is AppModel.PinnedShortcut -> launchShortcut(appModel)
                    is AppModel.App ->
                        launchApp(appModel)

                    else -> {}
                }
            }

            Constants.FLAG_HIDDEN_APPS -> {
                if (appModel is AppModel.App) {
                    launchApp(appModel)
                }
            }

            in Constants.FLAG_SET_HOME_APP_1..Constants.FLAG_SET_HOME_APP_8 -> {
                prefs.saveFavourite(flag, appModel)
                refreshHome(false)
            }

            Constants.FLAG_SET_SWIPE_LEFT_APP -> saveSwipeApp(appModel, isLeft = true)
            Constants.FLAG_SET_SWIPE_RIGHT_APP -> saveSwipeApp(appModel, isLeft = false)
            Constants.FLAG_SET_CLOCK_APP -> saveClockApp(appModel)
            Constants.FLAG_SET_CALENDAR_APP -> saveCalendarApp(appModel)
            Constants.FLAG_SET_SCREEN_TIME_APP -> saveScreenTimeApp(appModel)
        }
    }

    private fun launchShortcut(app: AppModel.PinnedShortcut) {
        if (Build.VERSION.SDK_INT < 25) return
        try {
            appContext.getSystemService(LauncherApps::class.java)
                .startShortcut(app.appPackage, app.shortcutId, null, null, app.user)
            appContext.scheduleBreak(app)
        } catch (_: Exception) {
            appContext.showToast(R.string.unable_to_open_shortcut)
            getAppList()
        }
    }

    private fun saveSwipeApp(appModel: AppModel, isLeft: Boolean) {
        when (appModel) {
            is AppModel.PrivateSpaceHeader, is AppModel.Folder -> return
            is AppModel.App -> {
                if (isLeft) {
                    prefs.appNameSwipeLeft = appModel.appLabel
                    prefs.appPackageSwipeLeft = appModel.appPackage
                    prefs.appUserSwipeLeft = appModel.profileKey
                    prefs.appActivityClassNameSwipeLeft = appModel.activityClassName
                    prefs.isShortcutSwipeLeft = false
                    prefs.shortcutIdSwipeLeft = ""
                } else {
                    prefs.appNameSwipeRight = appModel.appLabel
                    prefs.appPackageSwipeRight = appModel.appPackage
                    prefs.appUserSwipeRight = appModel.profileKey
                    prefs.appActivityClassNameRight = appModel.activityClassName
                    prefs.isShortcutSwipeRight = false
                    prefs.shortcutIdSwipeRight = ""
                }
            }

            is AppModel.PinnedShortcut -> {
                if (isLeft) {
                    prefs.appNameSwipeLeft = appModel.appLabel
                    prefs.appPackageSwipeLeft = appModel.appPackage
                    prefs.appUserSwipeLeft = appModel.profileKey
                    prefs.appActivityClassNameSwipeLeft = null
                    prefs.isShortcutSwipeLeft = true
                    prefs.shortcutIdSwipeLeft = appModel.shortcutId
                } else {
                    prefs.appNameSwipeRight = appModel.appLabel
                    prefs.appPackageSwipeRight = appModel.appPackage
                    prefs.appUserSwipeRight = appModel.profileKey
                    prefs.appActivityClassNameRight = null
                    prefs.isShortcutSwipeRight = true
                    prefs.shortcutIdSwipeRight = appModel.shortcutId
                }
            }
        }
        updateSwipeApps()
    }

    private fun saveClockApp(appModel: AppModel) {
        if (appModel is AppModel.App) {
            prefs.clockAppPackage = appModel.appPackage
            prefs.clockAppUser = appModel.profileKey
            prefs.clockAppClassName = appModel.activityClassName
        }
    }

    private fun saveCalendarApp(appModel: AppModel) {
        if (appModel is AppModel.App) {
            prefs.calendarAppPackage = appModel.appPackage
            prefs.calendarAppUser = appModel.profileKey
            prefs.calendarAppClassName = appModel.activityClassName
        }
    }

    private fun saveScreenTimeApp(appModel: AppModel) {
        if (appModel is AppModel.App) {
            prefs.screenTimeAppPackage = appModel.appPackage
            prefs.screenTimeAppUser = appModel.profileKey
            prefs.screenTimeAppClassName = appModel.activityClassName
        }
    }

    fun firstOpen(value: Boolean) {
        firstOpen.postValue(value)
    }

    fun refreshHome(appCountUpdated: Boolean) {
        refreshHome.value = appCountUpdated
    }

    fun toggleDateTime() {
        toggleDateTime.postValue(Unit)
    }

    private fun updateSwipeApps() {
        updateSwipeApps.postValue(Unit)
    }

    private fun launchApp(app: AppModel.App) {
        val packageName = app.appPackage
        val activityClassName = app.activityClassName
        val userHandle = app.user
        // Never retry a work/private launch in the personal profile.
        val launcher = appContext.getSystemService(LauncherApps::class.java)
        viewModelScope.launch {
            try {
                val component = if (activityClassName.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        launcher.getActivityList(packageName, userHandle).firstOrNull()?.componentName
                    } ?: return@launch appContext.showToast(R.string.app_not_found)
                } else ComponentName(packageName, activityClassName)
                launcher.startMainActivity(component, userHandle, null, null)
                if (app in visibleApps.value.orEmpty()) suggestions.opened(app)
                appContext.scheduleBreak(app)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                appContext.showToast(R.string.unable_to_open_app)
                getAppList()
            }
        }
    }

    fun getAppList(onlyIfChanged: Boolean = false) {
        appListJob?.cancel()
        appListJob = viewModelScope.launch {
            val all = getAppsList(appContext, prefs)
            val hidden = prefs.hiddenApps
            val (concealed, visible) = all.partition { "${it.appPackage}|${it.profileKey}" in hidden }
            // Returning Home after a launch should not rebuild every row or reset an active drag.
            if (!onlyIfChanged || visibleApps.value != visible) visibleApps.value = visible
            val hiddenActivities = concealed.filterIsInstance<AppModel.App>()
            if (!onlyIfChanged || hiddenApps.value != hiddenActivities) hiddenApps.value = hiddenActivities
        }
        getPrivateSpaceAppList()
    }

    fun changeHidden(app: AppModel.App, hide: Boolean) {
        val hidden = prefs.hiddenApps.toMutableSet()
        val key = "${app.appPackage}|${app.profileKey}"
        if (hide) hidden.add(key) else hidden.remove(key)
        prefs.hiddenApps = hidden
        if (hide) {
            suggestions.forget(app.appPackage, app.user)
            visibleApps.value = visibleApps.value.orEmpty().filterNot {
                it.user == app.user && it.appPackage == app.appPackage
            }
        }
        getAppList()
    }

    fun isOlauncherDefault() {
        isOlauncherDefault.value = isOlauncherDefault(appContext)
    }

    // Upgrades may still have a persisted periodic request from upstream.
    fun retireWallpaperFeed() {
        if (prefs.legacyWallpaperEnabled) {
            WorkManager.getInstance(appContext).cancelUniqueWork(Constants.WALLPAPER_WORKER_NAME)
        }
        prefs.forgetWallpaperFeed()
    }

    fun updateHomeAlignment(gravity: Int) {
        prefs.homeAlignment = gravity
        homeAppAlignment.value = prefs.homeAlignment
    }

    fun getTodaysScreenTime() {
        // Skip the once-a-minute limit when there's nothing to show yet, e.g. after a process restart
        if (screenTimeValue.value != null && prefs.screenTimeLastUpdated.hasBeenMinutes(1).not()) return
        if (screenTimeJob?.isActive == true) return

        screenTimeJob = viewModelScope.launch {
            // Start of today in millis
            val calendar = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startTime = calendar.timeInMillis
            val endTime = System.currentTimeMillis()

            // Querying a whole day of usage events is slow, so keep it off the main thread
            val timeSpent = withContext(Dispatchers.IO) {
                val eventLogWrapper = EventLogWrapper(appContext)
                eventLogWrapper.getTotalForegroundTime(
                    eventLogWrapper.getForegroundStatsByTimestamps(startTime, endTime)
                )
            }
            screenTimeValue.value = appContext.formattedTimeSpent(timeSpent)
            prefs.screenTimeLastUpdated = endTime
        }
    }

    /** Remove stopped profile data before the background rescan completes. */
    internal fun dropProfile(user: UserHandle?) {
        appListJob?.cancel()
        fun keep(app: AppModel) = app.user == android.os.Process.myUserHandle() ||
            (user != null && app.user != user)
        visibleApps.value = visibleApps.value.orEmpty().filter(::keep)
        hiddenApps.value = hiddenApps.value.orEmpty().filter(::keep)
        clearPrivateSpace()
    }

    fun clearPrivateSpace() {
        privateSpaceJob?.cancel()
        privateSpaceLocked.value = true
        privateSpaceApps.value = emptyList()
    }

    fun getPrivateSpaceAppList() {
        if (Build.VERSION.SDK_INT < 35) return
        privateSpaceJob?.cancel()
        privateSpaceJob = viewModelScope.launch {
            val profile = withContext(Dispatchers.IO) { getPrivateSpaceUserHandle(appContext) }
            privateSpaceAvailable.value = profile != null
            if (profile == null || !prefs.showPrivateSpace || isPrivateSpaceLocked(appContext, profile)) {
                privateSpaceLocked.value = true
                privateSpaceApps.value = emptyList()
                return@launch
            }
            val apps = getPrivateSpaceApps(appContext, prefs)
            val locked = isPrivateSpaceLocked(appContext, profile)
            privateSpaceApps.value = if (locked) emptyList() else apps
            privateSpaceLocked.value = locked
        }
    }

    fun openPrivateSpaceSettings() {
        try {
            val intent = Intent("android.settings.PRIVATE_SPACE_SETTINGS")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        } catch (_: Exception) {
            try {
                val intent = Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            } catch (_: Exception) {
                appContext.showToast(appContext.getString(R.string.unable_to_open_app))
            }
        }
    }

    fun togglePrivateSpaceLock() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val handle = getPrivateSpaceUserHandle(appContext) ?: return
        try {
            isPrivateSpaceToggling = true
            val userManager = appContext.getSystemService(Context.USER_SERVICE) as UserManager
            val currentlyLocked = userManager.isQuietModeEnabled(handle)
            if (!currentlyLocked) clearPrivateSpace()
            if (userManager.requestQuietModeEnabled(!currentlyLocked, handle)) {
                isPrivateSpaceToggling = false
                getPrivateSpaceAppList()
            }
        } catch (e: Exception) {
            isPrivateSpaceToggling = false
            getPrivateSpaceAppList()
            e.printStackTrace()
        }
    }

    fun setDefaultClockApp() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Constants.CLOCK_APP_PACKAGES.firstOrNull { appContext.isPackageInstalled(it) }?.let { packageName ->
                    appContext.packageManager.getLaunchIntentForPackage(packageName)?.component?.className?.let {
                        prefs.clockAppPackage = packageName
                        prefs.clockAppClassName = it
                        prefs.clockAppUser = android.os.Process.myUserHandle().toString()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
