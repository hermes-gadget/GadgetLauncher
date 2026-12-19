package app.olauncher.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Process
import android.os.UserHandle
import android.view.Gravity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit

class Prefs(context: Context) {
    private val PREFS_FILENAME = "app.olauncher"

    private val FIRST_OPEN = "FIRST_OPEN"
    private val FIRST_SETTINGS_OPEN = "FIRST_SETTINGS_OPEN"
    private val LOCK_MODE = "LOCK_MODE"
    private val HOME_APPS_NUM = "HOME_APPS_NUM"
    private val AUTO_SHOW_KEYBOARD = "AUTO_SHOW_KEYBOARD"
    private val DAILY_WALLPAPER = "DAILY_WALLPAPER"
    private val HOME_ALIGNMENT = "HOME_ALIGNMENT"
    private val HOME_BOTTOM_ALIGNMENT = "HOME_BOTTOM_ALIGNMENT"
    private val APP_LABEL_ALIGNMENT = "APP_LABEL_ALIGNMENT"
    private val STATUS_BAR = "STATUS_BAR"
    private val DATE_TIME_VISIBILITY = "DATE_TIME_VISIBILITY"
    private val SWIPE_LEFT_ENABLED = "SWIPE_LEFT_ENABLED"
    private val SWIPE_RIGHT_ENABLED = "SWIPE_RIGHT_ENABLED"
    private val HIDDEN_APPS = "HIDDEN_APPS"
    private val HIDDEN_APPS_UPDATED = "HIDDEN_APPS_UPDATED"
    private val APP_THEME = "APP_THEME"
    private val TEXT_SIZE_SCALE = "TEXT_SIZE_SCALE"
    private val BOLD_FONT = "BOLD_FONT"
    private val HIDE_SET_DEFAULT_LAUNCHER = "HIDE_SET_DEFAULT_LAUNCHER"
    private val SCREEN_TIME_LAST_UPDATED = "SCREEN_TIME_LAST_UPDATED"
    private val LAUNCHER_RESTART_TIMESTAMP = "LAUNCHER_RECREATE_TIMESTAMP"
    // Home button for recents feature disabled
    // private val HOME_BUTTON_SHOW_RECENTS = "HOME_BUTTON_SHOW_RECENTS"


    private val APP_NAME_SWIPE_LEFT = "APP_NAME_SWIPE_LEFT"
    private val APP_NAME_SWIPE_RIGHT = "APP_NAME_SWIPE_RIGHT"
    private val APP_PACKAGE_SWIPE_LEFT = "APP_PACKAGE_SWIPE_LEFT"
    private val APP_PACKAGE_SWIPE_RIGHT = "APP_PACKAGE_SWIPE_RIGHT"
    private val APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT = "APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT"
    private val APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT = "APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT"
    private val APP_USER_SWIPE_LEFT = "APP_USER_SWIPE_LEFT"
    private val APP_USER_SWIPE_RIGHT = "APP_USER_SWIPE_RIGHT"
    private val CLOCK_APP_PACKAGE = "CLOCK_APP_PACKAGE"
    private val CLOCK_APP_USER = "CLOCK_APP_USER"
    private val CLOCK_APP_CLASS_NAME = "CLOCK_APP_CLASS_NAME"
    private val CALENDAR_APP_PACKAGE = "CALENDAR_APP_PACKAGE"
    private val CALENDAR_APP_USER = "CALENDAR_APP_USER"
    private val CALENDAR_APP_CLASS_NAME = "CALENDAR_APP_CLASS_NAME"
    private val SCREEN_TIME_APP_PACKAGE = "SCREEN_TIME_APP_PACKAGE"
    private val SCREEN_TIME_APP_USER = "SCREEN_TIME_APP_USER"
    private val SCREEN_TIME_APP_CLASS_NAME = "SCREEN_TIME_APP_CLASS_NAME"


    private val SHORTCUT_ID_SWIPE_LEFT = "SHORTCUT_ID_SWIPE_LEFT"
    private val IS_SHORTCUT_SWIPE_LEFT = "IS_SHORTCUT_SWIPE_LEFT"
    private val SHORTCUT_ID_SWIPE_RIGHT = "SHORTCUT_ID_SWIPE_RIGHT"
    private val IS_SHORTCUT_SWIPE_RIGHT = "IS_SHORTCUT_SWIPE_RIGHT"

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_FILENAME, 0)

    var firstOpen: Boolean
        get() = prefs.getBoolean(FIRST_OPEN, true)
        set(value) = prefs.edit { putBoolean(FIRST_OPEN, value) }

    var firstSettingsOpen: Boolean
        get() = prefs.getBoolean(FIRST_SETTINGS_OPEN, true)
        set(value) = prefs.edit { putBoolean(FIRST_SETTINGS_OPEN, value) }

    var lockModeOn: Boolean
        get() = prefs.getBoolean(LOCK_MODE, false)
        set(value) = prefs.edit { putBoolean(LOCK_MODE, value) }

    var autoShowKeyboard: Boolean
        get() = prefs.getBoolean(AUTO_SHOW_KEYBOARD, false)
        set(value) = prefs.edit { putBoolean(AUTO_SHOW_KEYBOARD, value) }

    var openSingleMatch: Boolean
        get() = prefs.getBoolean("OPEN_SINGLE_MATCH", true)
        set(value) = prefs.edit { putBoolean("OPEN_SINGLE_MATCH", value) }

    val legacyWallpaperEnabled get() = prefs.getBoolean(DAILY_WALLPAPER, false)

    fun forgetWallpaperFeed() {
        val retired = listOf(DAILY_WALLPAPER, "DAILY_WALLPAPER_URL", "WALLPAPER_MSG_SHOWN",
            "PRO_MESSAGE_SHOWN", "SHOWN_ON_DAY_OF_YEAR", "SHARE_SHOWN_TIME", "RATE_CLICKED", "USER_STATE")
        if (retired.any(prefs::contains)) prefs.edit { retired.forEach { remove(it) } }
    }

    var showPrivateSpace: Boolean
        get() = prefs.getBoolean("SHOW_PRIVATE_SPACE", true)
        set(value) = prefs.edit { putBoolean("SHOW_PRIVATE_SPACE", value) }

    var homeAppsNum: Int
        get() = prefs.getInt(HOME_APPS_NUM, 8)
        set(value) = prefs.edit { putInt(HOME_APPS_NUM, value) }

    var homeAlignment: Int
        get() = prefs.getInt(HOME_ALIGNMENT, Gravity.START)
        set(value) = prefs.edit { putInt(HOME_ALIGNMENT, value) }

    var homeBottomAlignment: Boolean
        get() = prefs.getBoolean(HOME_BOTTOM_ALIGNMENT, false)
        set(value) = prefs.edit { putBoolean(HOME_BOTTOM_ALIGNMENT, value) }

    var appLabelAlignment: Int
        get() = prefs.getInt(APP_LABEL_ALIGNMENT, Gravity.START)
        set(value) = prefs.edit { putInt(APP_LABEL_ALIGNMENT, value) }

    var showStatusBar: Boolean
        get() = prefs.getBoolean(STATUS_BAR, false)
        set(value) = prefs.edit { putBoolean(STATUS_BAR, value) }

    var dateTimeVisibility: Int
        get() = prefs.getInt(DATE_TIME_VISIBILITY, Constants.DateTime.ON)
        set(value) = prefs.edit { putInt(DATE_TIME_VISIBILITY, value) }

    var swipeLeftEnabled: Boolean
        get() = prefs.getBoolean(SWIPE_LEFT_ENABLED, true)
        set(value) = prefs.edit { putBoolean(SWIPE_LEFT_ENABLED, value) }

    var swipeRightEnabled: Boolean
        get() = prefs.getBoolean(SWIPE_RIGHT_ENABLED, true)
        set(value) = prefs.edit { putBoolean(SWIPE_RIGHT_ENABLED, value) }

    var appTheme: Int
        get() = prefs.getInt(APP_THEME, AppCompatDelegate.MODE_NIGHT_YES)
        set(value) = prefs.edit { putInt(APP_THEME, value) }

    var textSizeScale: Float
        get() = prefs.getFloat(TEXT_SIZE_SCALE, 1.0f)
        set(value) = prefs.edit { putFloat(TEXT_SIZE_SCALE, value) }

    var boldFont: Boolean
        get() = prefs.getBoolean(BOLD_FONT, false)
        set(value) = prefs.edit { putBoolean(BOLD_FONT, value) }

    var hideSetDefaultLauncher: Boolean
        get() = prefs.getBoolean(HIDE_SET_DEFAULT_LAUNCHER, false)
        set(value) = prefs.edit { putBoolean(HIDE_SET_DEFAULT_LAUNCHER, value) }

    var screenTimeLastUpdated: Long
        get() = prefs.getLong(SCREEN_TIME_LAST_UPDATED, 0L)
        set(value) = prefs.edit { putLong(SCREEN_TIME_LAST_UPDATED, value) }

    var launcherRestartTimestamp: Long
        get() = prefs.getLong(LAUNCHER_RESTART_TIMESTAMP, 0L)
        set(value) = prefs.edit { putLong(LAUNCHER_RESTART_TIMESTAMP, value) }

    // Home button for recents feature disabled
    // var homeButtonShowRecents: Boolean
    //     get() = prefs.getBoolean(HOME_BUTTON_SHOW_RECENTS, false)
    //     set(value) = prefs.edit { putBoolean(HOME_BUTTON_SHOW_RECENTS, value) }

    var hiddenApps: MutableSet<String>
        get() = prefs.getStringSet(HIDDEN_APPS, mutableSetOf()) as MutableSet<String>
        set(value) = prefs.edit { putStringSet(HIDDEN_APPS, value) }

    var hiddenAppsUpdated: Boolean
        get() = prefs.getBoolean(HIDDEN_APPS_UPDATED, false)
        set(value) = prefs.edit { putBoolean(HIDDEN_APPS_UPDATED, value) }

    var appNameSwipeLeft: String
        get() = prefs.getString(APP_NAME_SWIPE_LEFT, "Camera").toString()
        set(value) = prefs.edit { putString(APP_NAME_SWIPE_LEFT, value) }

    var appNameSwipeRight: String
        get() = prefs.getString(APP_NAME_SWIPE_RIGHT, "Phone").toString()
        set(value) = prefs.edit { putString(APP_NAME_SWIPE_RIGHT, value) }

    var appPackageSwipeLeft: String
        get() = prefs.getString(APP_PACKAGE_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_SWIPE_LEFT, value) }

    var appActivityClassNameSwipeLeft: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_SWIPE_LEFT, value) }

    var appPackageSwipeRight: String
        get() = prefs.getString(APP_PACKAGE_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_PACKAGE_SWIPE_RIGHT, value) }

    var appActivityClassNameRight: String?
        get() = prefs.getString(APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_ACTIVITY_CLASS_NAME_SWIPE_RIGHT, value) }

    var appUserSwipeLeft: String
        get() = prefs.getString(APP_USER_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(APP_USER_SWIPE_LEFT, value) }

    var appUserSwipeRight: String
        get() = prefs.getString(APP_USER_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(APP_USER_SWIPE_RIGHT, value) }

    var clockAppPackage: String
        get() = prefs.getString(CLOCK_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_PACKAGE, value) }

    var clockAppUser: String
        get() = prefs.getString(CLOCK_APP_USER, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_USER, value) }

    var clockAppClassName: String?
        get() = prefs.getString(CLOCK_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(CLOCK_APP_CLASS_NAME, value) }

    var calendarAppPackage: String
        get() = prefs.getString(CALENDAR_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_PACKAGE, value) }

    var calendarAppUser: String
        get() = prefs.getString(CALENDAR_APP_USER, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_USER, value) }

    var calendarAppClassName: String?
        get() = prefs.getString(CALENDAR_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(CALENDAR_APP_CLASS_NAME, value) }

    var screenTimeAppPackage: String
        get() = prefs.getString(SCREEN_TIME_APP_PACKAGE, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_PACKAGE, value) }

    var screenTimeAppUser: String
        get() = prefs.getString(SCREEN_TIME_APP_USER, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_USER, value) }

    var screenTimeAppClassName: String?
        get() = prefs.getString(SCREEN_TIME_APP_CLASS_NAME, "").toString()
        set(value) = prefs.edit { putString(SCREEN_TIME_APP_CLASS_NAME, value) }

    var shortcutIdSwipeLeft: String
        get() = prefs.getString(SHORTCUT_ID_SWIPE_LEFT, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_SWIPE_LEFT, value) }

    var isShortcutSwipeLeft: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_SWIPE_LEFT, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_SWIPE_LEFT, value) }

    var shortcutIdSwipeRight: String
        get() = prefs.getString(SHORTCUT_ID_SWIPE_RIGHT, "").toString()
        set(value) = prefs.edit { putString(SHORTCUT_ID_SWIPE_RIGHT, value) }

    var isShortcutSwipeRight: Boolean
        get() = prefs.getBoolean(IS_SHORTCUT_SWIPE_RIGHT, false)
        set(value) = prefs.edit { putBoolean(IS_SHORTCUT_SWIPE_RIGHT, value) }

    // An existing slot is copied verbatim, even when its work profile is temporarily locked.
    data class Favourite(val previous: Int?, val app: AppModel?)

    private fun SharedPreferences.Editor.copyFavourite(snapshot: Map<String, *>, from: Int?, to: Int) {
        for (prefix in listOf("APP_NAME", "APP_PACKAGE", "APP_ACTIVITY_CLASS_NAME", "APP_USER", "IS_SHORTCUT", "SHORTCUT_ID", "FOLDER_ID")) {
            val key = "${prefix}_$to"
            when (val value = from?.let { snapshot["${prefix}_$it"] }) {
                is Boolean -> putBoolean(key, value)
                is String -> putString(key, value)
                else -> remove(key)
            }
        }
    }

    private fun SharedPreferences.Editor.writeFavourite(slot: Int, app: AppModel) {
        require(slot in 1..8 && app !is AppModel.PrivateSpaceHeader)
        putString("FOLDER_ID_$slot", (app as? AppModel.Folder)?.id)
        putString("APP_NAME_$slot", app.appLabel)
        putString("APP_PACKAGE_$slot", app.appPackage)
        putString("APP_ACTIVITY_CLASS_NAME_$slot", (app as? AppModel.App)?.activityClassName)
        putString("APP_USER_$slot", app.profileKey)
        putBoolean("IS_SHORTCUT_$slot", app is AppModel.PinnedShortcut)
        putString("SHORTCUT_ID_$slot", (app as? AppModel.PinnedShortcut)?.shortcutId)
    }

    fun moveFavourite(from: Int, to: Int?) {
        require(from in 1..8 && (to == null || to in 1..8))
        val snapshot = prefs.all
        prefs.edit {
            copyFavourite(snapshot, to, from)
            if (to != null) copyFavourite(snapshot, from, to)
        }
    }

    fun saveFavourite(slot: Int, app: AppModel) = prefs.edit { writeFavourite(slot, app) }

    fun saveFavourites(order: List<Favourite>) {
        require(order.size <= 8)
        val snapshot = prefs.all
        prefs.edit {
            for (slot in 1..8) {
                val item = order.getOrNull(slot - 1)
                if (item != null && item.previous == null) writeFavourite(slot, requireNotNull(item.app))
                else copyFavourite(snapshot, item?.previous, slot)
            }
            if (order.size > homeAppsNum) putInt(HOME_APPS_NUM, order.size)
        }
    }

    fun renameFavourite(slot: Int, label: String) {
        require(slot in 1..8)
        prefs.edit { putString("APP_NAME_$slot", label) }
    }

    fun folderId(slot: Int) = prefs.getString("FOLDER_ID_$slot", null)
    fun hasFavourite(slot: Int) = folderId(slot) != null || getAppPackage(slot).isNotBlank()

    fun updateFolderSlots(id: String, name: String?) {
        val snapshot = prefs.all
        prefs.edit {
            for (slot in 1..8) {
                if (snapshot["FOLDER_ID_$slot"] != id) continue
                if (name == null) copyFavourite(snapshot, null, slot)
                else putString("APP_NAME_$slot", name)
            }
        }
    }

    fun getAppName(slot: Int) = prefs.getString("APP_NAME_$slot", "").orEmpty()
    fun getAppPackage(slot: Int) = prefs.getString("APP_PACKAGE_$slot", "").orEmpty()
    fun getAppActivityClassName(slot: Int) = prefs.getString("APP_ACTIVITY_CLASS_NAME_$slot", "").orEmpty()
    fun getAppUser(slot: Int) = prefs.getString("APP_USER_$slot", "").orEmpty()
    fun getShortcutId(slot: Int) = prefs.getString("SHORTCUT_ID_$slot", "").orEmpty()
    fun getIsShortcut(slot: Int) = prefs.getBoolean("IS_SHORTCUT_$slot", false)

    fun getAppRenameLabel(key: String): String = try {
        prefs.getString(key, "").orEmpty()
    } catch (_: ClassCastException) {
        // A legacy shortcut ID may collide with an unrelated preference name.
        ""
    }

    // Android can reuse a deleted profile's UserHandle. Keep pre-upgrade references
    // for the first observed serial only, and scope replacements to their own serial.
    internal fun profileKey(user: UserHandle, serial: Long): String? {
        if (user == Process.myUserHandle()) return user.toString()
        if (serial < 0) return null
        val key = "profileSerial|$user"
        val first = synchronized(prefs) {
            if (!prefs.contains(key)) prefs.edit { putLong(key, serial) }
            prefs.getLong(key, -1)
        }
        return if (first == serial) user.toString() else "$user@$serial"
    }

    fun activityLabel(pkg: String, profileKey: String): String {
        val key = "label|$profileKey|$pkg"
        return if (prefs.contains(key)) getAppRenameLabel(key)
            else if (profileKey == Process.myUserHandle().toString()) getAppRenameLabel(pkg) else ""
    }

    fun setAppRenameLabel(appPackage: String, renameLabel: String) = prefs.edit { putString(appPackage, renameLabel) }
}