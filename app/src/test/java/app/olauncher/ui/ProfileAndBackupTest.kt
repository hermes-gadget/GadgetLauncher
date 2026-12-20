package app.olauncher.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Process
import android.view.Gravity
import androidx.core.content.edit
import app.olauncher.data.AppModel
import app.olauncher.data.AppSuggestions
import app.olauncher.data.Constants.DateTime
import app.olauncher.data.Prefs
import app.olauncher.data.launcherPrefs
import java.util.Calendar
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileAndBackupTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Prefs(ctx)
    private val profiles get() = HomeProfiles(ctx)
    private val provider = "examples.clock/examples.clock.Time"
    private val swipe = QuickAction(ActionKind.VIDEO).encode()
    private fun app(name: String) = AppModel.App(name, null, "example.$name", "example.$name.Activity",
        user = Process.myUserHandle())
    private fun read(data: ByteArray, ids: Map<Int, String> = emptyMap()) =
        LauncherBackup.read(data.inputStream(), ids)

    @Test fun temporaryLimitsFollowLocalTimeAndNeverRemoveAReplacement() {
        val saturday = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            clear()
            set(2026, Calendar.MARCH, 7, 21, 45, 0)
        }
        fun date(day: Int) = (saturday.clone() as Calendar).apply { set(2026, Calendar.MARCH, day, 0, 0, 0) }
        assertEquals(date(8).timeInMillis, PinDuration.TODAY.end(saturday))
        assertEquals(date(9).timeInMillis, PinDuration.WEEK.end(saturday))
        assertEquals(date(16).timeInMillis, PinDuration.WEEK.end(date(9)))
        assertEquals(3_600_000, PinDuration.HOUR.end(saturday) - saturday.timeInMillis)
        prefs.saveFavourite(8, app("Maps"), 100L)
        prefs.setRightAction(8, swipe)
        prefs.saveFavourite(8, app("Wallet"))
        assertFalse(prefs.expireFavourites(150L))
        assertEquals("Wallet", prefs.getAppName(8))
        assertNull(prefs.rightAction(8))
        prefs.setFavouriteUntil(8, 200L)
        prefs.setFavouriteUntil(8, 0L)
        assertFalse(prefs.expireFavourites(220L))
    }

    @Test fun reorderedRowsCarryTheirShortcutsExpiryAndGesturesEvenAcrossEmptySlots() {
        val mail = AppModel.PinnedShortcut("Mail", null, "inbox", "compose|urgent", user = Process.myUserHandle())
        prefs.saveFavourite(2, mail, 501L)
        prefs.renameFavourite(2, "New email")
        prefs.setRightAction(2, swipe)
        prefs.saveFavourite(7, app("Music"))
        prefs.saveFavourite(12, AppModel.Folder("travel", "Travel"))
        prefs.reorderFavourite(2, 12)
        assertEquals("Music", prefs.getAppName(2))
        assertEquals("travel", prefs.folderId(7))
        assertEquals("New email", prefs.getAppName(12))
        assertEquals("compose|urgent", prefs.getShortcutId(12))
        assertEquals(swipe, prefs.rightAction(12))
        assertEquals(501L, prefs.favouriteUntil(12))
        prefs.saveFavourites(listOf(Prefs.Favourite(12, null), Prefs.Favourite(7, null)))
        assertFalse(prefs.expireFavourites(500))
        assertTrue(prefs.expireFavourites(501))
        assertFalse(prefs.hasFavourite(1))
        assertNull(prefs.rightAction(1))
        assertEquals("travel", prefs.folderId(2))
    }

    @Test fun undoIsSingleUseAndCannotUndoAnotherHomeOrOverwriteANewerEdit() {
        prefs.saveFavourite(1, app("Music"))
        val first = FavouriteChange(ctx)
        prefs.moveFavourite(1, null)
        assertTrue(first.record())
        assertTrue(first.undo(ctx))
        assertEquals("Music", prefs.getAppName(1))
        assertFalse(first.undo(ctx))
        val second = FavouriteChange(ctx)
        prefs.renameFavourite(1, "Player")
        assertTrue(second.record())
        assertTrue(profiles.create("Work", true))
        assertFalse(second.undo(ctx))
        assertTrue(profiles.activate(DEFAULT_HOME))
        prefs.renameFavourite(1, "Vinyl")
        assertFalse(second.undo(ctx))
        assertEquals("Vinyl", prefs.getAppName(1))
    }

    @Test fun restoringAnAppearancePresetOnlyChangesTheOriginalHomeLayout() {
        prefs.homeAlignment = Gravity.END
        prefs.dateTimeVisibility = DateTime.ON
        ctx.personal.edit { putInt("widgetHeight", 220) }
        ctx.saveStack(HOME_STACK, listOf(47), 47)
        val style = Monochrome(ctx)
        style.apply()
        assertTrue(profiles.create("Study", false))
        prefs.homeAlignment = Gravity.CENTER
        prefs.dateTimeVisibility = DateTime.OFF
        ctx.personal.edit { putInt("widgetHeight", 350) }
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL), DAY_PANEL)
        style.restore()
        assertEquals(Gravity.CENTER, prefs.homeAlignment)
        assertEquals(DateTime.OFF, prefs.dateTimeVisibility)
        assertEquals(350, ctx.personal.getInt("widgetHeight", 0))
        assertEquals(listOf(DAY_PANEL), ctx.stackIds(HOME_STACK))
        assertTrue(profiles.activate(DEFAULT_HOME))
        assertEquals(Gravity.END, prefs.homeAlignment)
        assertEquals(DateTime.ON, prefs.dateTimeVisibility)
        assertEquals(220, ctx.personal.getInt("widgetHeight", 0))
        assertEquals(listOf(47), ctx.stackIds(HOME_STACK))
    }

    @Test fun profilesKeepIndependentLayoutsAndReleaseOnlyUnreferencedWidgets() {
        prefs.saveFavourite(1, app("Camera"))
        prefs.setRightAction(1, swipe)
        prefs.homeBottomAlignment = true
        prefs.dateTimeVisibility = DateTime.OFF
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL, 99), 99)
        Placement(220, 75, 20, 12).save(ctx, HOME_STACK)
        ctx.personal.edit { putString("tap", "drawer") }
        assertTrue(profiles.create("Work", true))
        val work = profiles.active
        assertFalse(profiles.create("work", false))
        assertEquals(swipe, prefs.rightAction(1))
        assertEquals(listOf(DAY_PANEL, 99), ctx.stackIds(HOME_STACK))
        ctx.saveStack(HOME_STACK, listOf(99, 200), 200)
        Placement(180).save(ctx, HOME_STACK)
        prefs.saveFavourite(1, app("Mail"))
        prefs.dateTimeVisibility = DateTime.ON
        assertTrue(profiles.create("Gym", false))
        assertFalse(prefs.hasFavourite(1))
        assertFalse(prefs.homeBottomAlignment)
        assertTrue(ctx.stackIds(HOME_STACK).isEmpty())
        assertEquals("drawer", ctx.personal.getString("tap", ""))
        assertEquals(DateTime.AUTO, prefs.dateTimeVisibility)
        assertTrue(profiles.activate(DEFAULT_HOME))
        assertEquals(220, Placement.read(ctx, HOME_STACK).height)
        assertEquals(DateTime.OFF, prefs.dateTimeVisibility)
        assertTrue(prefs.homeBottomAlignment)
        assertEquals("Camera", prefs.getAppName(1))
        assertEquals(swipe, prefs.rightAction(1))
        assertTrue(profiles.activate(work))
        assertEquals(180, Placement.read(ctx, HOME_STACK).height)
        assertEquals("Mail", prefs.getAppName(1))
        assertNull(prefs.rightAction(1))
        assertTrue(profiles.activate(DEFAULT_HOME))
        assertEquals(setOf(200), profiles.delete(work))
        assertFalse(profiles.activate(work))
        assertEquals(setOf(99), ctx.personal.hostedWidgetIds())
    }

    @Test fun inactiveHomesFollowFolderEditsExpirationAndAndroidWidgetRemapping() {
        prefs.saveFavourite(4, AppModel.Folder("f", "Trips"))
        prefs.saveFavourite(5, app("Temporary"), 1)
        ctx.saveStack(BOTTOM_STACK, listOf(21, WEATHER_PANEL), 21)
        profiles.create("Out", false)
        prefs.updateFolderSlots("f", "Travel")
        WidgetRestoreReceiver().onReceive(ctx, Intent(AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED)
            .putExtra(AppWidgetManager.EXTRA_HOST_ID, WIDGET_HOST_ID)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS, intArrayOf(21))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(37)))
        assertTrue(profiles.activate(DEFAULT_HOME))
        assertEquals("Travel", prefs.getAppName(4))
        assertFalse(prefs.hasFavourite(5))
        assertEquals(listOf(37, WEATHER_PANEL), ctx.stackIds(BOTTOM_STACK))
        assertEquals(37, ctx.personal.getInt("currentWidget:below", 0))
        ctx.personal.edit { putInt("pendingWidget", 42) }
        assertFalse(profiles.create("Driving", false))
    }

    @Test fun backupRestoresProfilesFoldersCommandsAppearanceAndGesturesWithoutDeviceState() {
        val shortcut = AppModel.PinnedShortcut("Scanner", null, "scan", "id:f", user = Process.myUserHandle())
        val action = QuickAction(ActionKind.SHORTCUT, app("Docs").ref, "scan", "Scan")
        prefs.saveFavourite(1, shortcut)
        prefs.saveFavourite(12, AppModel.Folder("f", "Work"))
        prefs.setRightAction(12, action.encode())
        prefs.homeAlignment = Gravity.END
        prefs.saveSwipeApp(true, app("Files"))
        prefs.textSizeScale = 1.3f
        prefs.hiddenApps = mutableSetOf("secret")
        prefs.lockModeOn = true
        AppSuggestions(ctx).choose(setOf(app("Test").ref))
        ctx.personal.edit {
            putStringSet("folderIds", setOf("f"))
            putString("name:f", "Work")
            putStringSet("folder|f", setOf(shortcut.ref))
            putString("command:scan", action.encode())
            putString("tap", "folder|f")
            putInt("customAccent", 0xff6bbbf3.toInt())
            putString("galleryUrl", "not-in-a-backup")
            putString("forecast", "cache-only")
            putString("iconStyle", "NONE")
            putString("clockLayout", "COMPACT")
        }
        ctx.saveStack(BOTTOM_STACK, listOf(147831, DAY_PANEL), DAY_PANEL)
        assertTrue(profiles.create("Work", false))
        prefs.saveFavourite(2, app("Calendar"))
        val saved = LauncherBackup.export(ctx, mapOf(147831 to provider))
        val text = saved.decodeToString()
        for (value in listOf("147831", "not-in-a-backup", "cache-only", "LOCK_MODE")) assertFalse(text.contains(value))
        ctx.launcherPrefs.edit { clear() }
        ctx.personal.edit { clear(); putString("command:old", swipe) }
        ctx.saveStack(HOME_STACK, listOf(92), 92)
        prefs.hiddenApps = mutableSetOf("local")
        AppSuggestions(ctx).choose(emptySet())
        val backup = read(saved, mapOf(92 to provider))
        assertEquals(0, backup.reconnect)
        assertTrue(backup.restore(ctx).isEmpty())
        assertEquals("Work", profiles.names[profiles.active])
        assertEquals("Calendar", prefs.getAppName(2))
        assertTrue(profiles.activate(DEFAULT_HOME))
        assertEquals(listOf(92, DAY_PANEL), ctx.stackIds(BOTTOM_STACK))
        assertEquals(DAY_PANEL, ctx.personal.getInt("currentWidget:below", 0))
        assertEquals(action, QuickAction.decode(prefs.rightAction(12)))
        assertEquals("id:f", prefs.getShortcutId(1))
        assertEquals("f", prefs.folderId(12))
        assertEquals(Gravity.END, prefs.homeAlignment)
        assertEquals("Files", prefs.appNameSwipeLeft)
        assertEquals(1.3f, prefs.textSizeScale, 0.001f)
        assertEquals(setOf("local", "secret"), prefs.hiddenApps)
        assertFalse(prefs.lockModeOn)
        assertEquals(0xff6bbbf3.toInt(), ctx.personal.customAccent)
        assertEquals(ClockLayout.COMPACT, ctx.personal.clockLayout)
        assertEquals(setOf(shortcut.ref), ctx.personal.getStringSet("folder|f", null))
        assertEquals(mapOf("scan" to action), ctx.commands())
        assertEquals(setOf(app("Test").ref), AppSuggestions(ctx).selected)
    }

    @Test fun missingWidgetsCanBeReconnectedOutOfOrderAfterASecondBackup() {
        ctx.saveStack(HOME_STACK, listOf(88, DAY_PANEL, 89, 90), 89)
        val file = LauncherBackup.export(ctx, mapOf(88 to provider, 89 to provider, 90 to provider))
        assertEquals(setOf(88, 89, 90), read(file).restore(ctx))
        assertEquals(listOf(DAY_PANEL), ctx.stackIds(HOME_STACK))
        val copy = read(LauncherBackup.export(ctx, emptyMap()))
        assertEquals(3, copy.reconnect)
        copy.restore(ctx)
        val requests = missingWidgets(ctx.personal.getString("reconnect", null))
        ctx.completeReconnect(HOME_STACK, requests[2], 300)
        ctx.completeReconnect(HOME_STACK, requests[1], 200)
        ctx.completeReconnect(HOME_STACK, requests[0], 100)
        assertEquals(listOf(100, DAY_PANEL, 200, 300), ctx.stackIds(HOME_STACK))
        assertEquals(200, ctx.personal.getInt("currentWidget", -1))
        assertFalse(ctx.personal.contains("reconnect"))
    }

    @Test fun invalidImportsNeverTouchLivePreferences() {
        prefs.saveFavourite(1, app("Mail"))
        val old = ctx.launcherPrefs.all
        val bytes = LauncherBackup.export(ctx, emptyMap())
        fun invalid(mutate: (JSONObject) -> Unit) {
            val copy = JSONObject(bytes.decodeToString()).apply(mutate).toString()
            assertTrue(runCatching { read(copy.toByteArray()) }.isFailure)
        }
        invalid { it.put("version", 2) }
        invalid { it.getJSONObject("settings").put("LOCK_MODE", true) }
        invalid { it.getJSONObject("settings").put("APP_NAME_13", "Extra") }
        invalid { it.getJSONObject("settings").put("APP_NAME_1", 34) }
        invalid { it.getJSONObject("settings").put("TEXT_SIZE_SCALE", 0) }
        invalid { it.getJSONObject("settings").put("activeHome", "unknown") }
        invalid { it.getJSONObject("personal").put("widgets", "216") }
        invalid { it.getJSONObject("personal").put("size", 1000) }
        invalid { it.getJSONObject("personal").put("command:evil", "{\"kind\":\"intent\"}") }
        invalid { it.getJSONObject("stacks").put("widgets", JSONObject()
            .put("items", JSONArray(listOf("92882"))).put("selected", 0)) }
        assertTrue(runCatching { read(bytes + "{}".toByteArray()) }.isFailure)
        assertTrue(runCatching { read(ByteArray(2 * 1024 * 1024 + 1)) }.isFailure)
        assertEquals(old, ctx.launcherPrefs.all)
    }
}
