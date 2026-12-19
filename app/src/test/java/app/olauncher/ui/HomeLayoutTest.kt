package app.olauncher.ui

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Looper
import android.os.Process
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.content.edit
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.olauncher.helper.BreakWorker
import java.util.concurrent.TimeUnit
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeLayoutTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val prefs get() = ctx.personal

    @Test fun fiveAppsFitShortScreensAndManualSizingStillWins() {
        for (height in 568..960) {
            val room = HomeSpace(height)
            val fixedSpace = 42 + 16 + 48 + 6 + room.bottom
            assertTrue(room.spacing >= 48)
            assertTrue(room.panelHeight >= 172)
            assertTrue(room.panelHeight + 5 * room.spacing + fixedSpace <= height)
        }
        assertEquals(56, HomeSpace(850).spacing)
        assertEquals(236, HomeSpace(850).panelHeight)
        assertEquals(106, HomeSpace(850).bottom)
        assertEquals(54, ctx.favouriteSpacing)
        val preset = Monochrome(ctx)
        preset.apply()
        assertEquals(ctx.homeSpace.spacing, ctx.favouriteSpacing)
        assertEquals(ctx.homeSpace.panelHeight, Placement.read(ctx, HOME_STACK).height)
        prefs.edit { putInt("spacing", 62) }
        Placement(height = 285).save(ctx, HOME_STACK)
        assertEquals(62, ctx.favouriteSpacing)
        assertEquals(285, Placement.read(ctx, HOME_STACK).height)
        preset.restore()
        assertEquals(54, ctx.favouriteSpacing)
        assertEquals(0, Placement.read(ctx, HOME_STACK).height)
    }

    @Test fun applyingAndUndoingKeepsFavouritesContentAndNewWidgetSelections() {
        val saved = Prefs(ctx)
        saved.showStatusBar = true
        saved.homeAlignment = Gravity.END
        saved.homeBottomAlignment = true
        saved.saveFavourite(1, AppModel.App("Read", null, "com.reader", "Activity", user = Process.myUserHandle()))
        ctx.saveStack(HOME_STACK, listOf(7, 8), 8)
        ctx.saveStack(BOTTOM_STACK, listOf(15), 15)
        prefs.edit {
            putString("font", "custom")
            putString("iconPack", "test.icons")
            putString("icon|profile|pkg", "dot")
            putInt("panelInk", 42)
            putInt("tintAmount", 32)
            putInt("size", 25)
            putString("wallpaper", "my-own.jpg")
        }
        val original = Placement(193, 77, 36, 12)
        original.save(ctx, HOME_STACK)
        val preset = Monochrome(ctx)
        preset.apply()
        preset.apply()
        assertTrue(preset.active)
        assertEquals(listOf(DAY_PANEL, WEATHER_PANEL, 7, 8), ctx.stackIds(HOME_STACK))
        assertEquals(IconStyle.OUTLINE, prefs.iconStyle)
        assertTrue(prefs.getBoolean("hideRail", false))
        assertTrue(prefs.getBoolean("hideAdd", false))
        assertFalse(prefs.contains("iconPack"))
        assertEquals(Constants.DateTime.OFF, saved.dateTimeVisibility)
        assertFalse(saved.showStatusBar)
        assertEquals("Read", saved.getAppName(1))
        saved.renameFavourite(1, "Books")
        prefs.edit { putString("city", "Example"); putBoolean("mediaControls", false) }
        // Remove widget 7 and install 9 before reverting. Restoring must never re-bind ID 7.
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL, WEATHER_PANEL, 8, 9), 9)
        Monochrome(ctx).restore()
        assertFalse(preset.active)
        assertEquals(listOf(8, 9), ctx.stackIds(HOME_STACK))
        assertEquals(8, prefs.getInt("currentWidget", -1))
        assertEquals(listOf(15), ctx.stackIds(BOTTOM_STACK))
        assertEquals(original, Placement.read(ctx, HOME_STACK))
        assertEquals(Gravity.END, saved.homeAlignment)
        assertTrue(saved.homeBottomAlignment)
        assertTrue(saved.showStatusBar)
        assertEquals("Books", saved.getAppName(1))
        assertEquals("custom", prefs.getString("font", null))
        assertEquals("test.icons", prefs.getString("iconPack", null))
        assertEquals("dot", prefs.getString("icon|profile|pkg", null))
        assertEquals("my-own.jpg", prefs.getString("wallpaper", null))
        assertEquals("Example", prefs.getString("city", null))
        assertFalse(prefs.getBoolean("mediaControls", true))
        assertFalse(prefs.contains("hideRail"))
        assertEquals(42, prefs.getInt("panelInk", 0))
        assertEquals(32, prefs.wallpaperTint)
    }

    @Test fun widgetRestoreWorksForBothHomePositionsAndPopUps() {
        val full = widgetIds("$DAY_PANEL,3,3,not-an-id,7,8,-7,0,11,13,$WEATHER_PANEL")
        assertEquals(listOf(DAY_PANEL, 3, 7, 8, 11, WEATHER_PANEL), full)
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL, 7), DAY_PANEL)
        ctx.saveStack(BOTTOM_STACK, listOf(3), 3)
        ctx.saveStack("button:tap", listOf(8), 8)
        ctx.saveStack("folder|example", listOf(11), 11)
        val event = Intent(AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED)
            .putExtra(AppWidgetManager.EXTRA_HOST_ID, WIDGET_HOST_ID + 1)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS, intArrayOf(3, 7, 8, 11))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(103, 107, 108, 111))
        WidgetRestoreReceiver().onReceive(ctx, event)
        assertEquals(listOf(3), ctx.stackIds(BOTTOM_STACK))
        event.putExtra(AppWidgetManager.EXTRA_HOST_ID, WIDGET_HOST_ID)
        WidgetRestoreReceiver().onReceive(ctx, event)
        assertEquals(listOf(DAY_PANEL, 107), ctx.stackIds(HOME_STACK))
        assertEquals(DAY_PANEL, prefs.getInt("currentWidget", -1))
        assertEquals(listOf(103), ctx.stackIds(BOTTOM_STACK))
        assertEquals(listOf(108), ctx.stackIds("button:tap"))
        assertEquals(listOf(111), ctx.stackIds("folder|example"))
        assertEquals(111, prefs.getInt(stackKey("currentWidget", "folder|example"), -1))
    }

    @Test fun swipeCyclesTheStackAndLongHoldResizesWithoutOpeningIt() {
        Monochrome(ctx).apply()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val box = activity.findViewById<LinearLayout>(R.id.glance)
        fun frame() = box.getChildAt(0) as WidgetFrame
        fun activeId() = (frame().getChildAt(0) as DayPanel).idInStack
        fun event(action: Int, x: Float, y: Float) {
            val m = MotionEvent.obtain(0L, 500L, action, x, y, 0)
            frame().dispatchTouchEvent(m)
            m.recycle()
        }
        assertEquals(DAY_PANEL, activeId())
        val startingHeight = Placement.read(ctx, HOME_STACK).height
        assertEquals(ctx.homeSpace.panelHeight, startingHeight)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.homeApp1).visibility)
        event(MotionEvent.ACTION_DOWN, 350f, 40f)
        event(MotionEvent.ACTION_MOVE, 170f, 40f)
        event(MotionEvent.ACTION_UP, 80f, 42f)
        assertEquals(WEATHER_PANEL, activeId())
        event(MotionEvent.ACTION_DOWN, 150f, 40f)
        main.idleFor(Duration.ofSeconds(1))
        event(MotionEvent.ACTION_MOVE, 150f, 104f)
        event(MotionEvent.ACTION_UP, 150f, 104f)
        val resized = Placement.read(ctx, HOME_STACK)
        assertTrue(resized.height > startingHeight)
        assertEquals(WEATHER_PANEL, activeId())
        activity.widgets.refresh()
        assertEquals(ctx.px(resized.height), frame().layoutParams.height)
        box.getChildAt(1).performClick()
        assertEquals(DAY_PANEL, activeId())
        controller.pause().stop().destroy()
    }

    @Test fun oldWallpaperFlagIsRetiredOnUpgrade() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx)
        val work = WorkManager.getInstance(ctx)
        // Stand in for the retired class with a delayed periodic request under the original name.
        val job = PeriodicWorkRequestBuilder<BreakWorker>(4, TimeUnit.HOURS)
            .setInitialDelay(4, TimeUnit.HOURS).build()
        work.enqueueUniquePeriodicWork(Constants.WALLPAPER_WORKER_NAME,
            ExistingPeriodicWorkPolicy.KEEP, job).result.get()
        assertEquals(WorkInfo.State.ENQUEUED, work.getWorkInfoById(job.id).get()?.state)
        val original = ctx.getSharedPreferences("app.olauncher", 0)
        original.edit(commit = true) {
            putBoolean("DAILY_WALLPAPER", true)
            putString("DAILY_WALLPAPER_URL", "former-catalogue")
            putString("USER_STATE", "WALLPAPER")
        }
        assertTrue(Prefs(ctx).legacyWallpaperEnabled)
        prefs.edit { putString("wallpaper", "chosen.jpg") }
        // Exercise the migration against this test's Application. AndroidViewModelFactory
        // can retain the Application from a previous Robolectric activity in the same JVM.
        val model = MainViewModel(ctx)
        model.retireWallpaperFeed()
        assertFalse(original.contains("DAILY_WALLPAPER"))
        assertFalse(original.contains("DAILY_WALLPAPER_URL"))
        assertFalse(original.contains("USER_STATE"))
        model.retireWallpaperFeed()
        assertFalse(Prefs(ctx).legacyWallpaperEnabled)
        assertEquals(WorkInfo.State.CANCELLED, work.getWorkInfoById(job.id).get()?.state)
        assertEquals("chosen.jpg", prefs.getString("wallpaper", null))
    }
}
