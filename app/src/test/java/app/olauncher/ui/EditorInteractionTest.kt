package app.olauncher.ui

import android.graphics.Color
import android.os.Build
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.findNavController
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants.DateTime
import app.olauncher.data.Prefs
import com.google.android.material.slider.Slider
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditorInteractionTest {
    private val main get() = shadowOf(Looper.getMainLooper())
    private fun settle() = main.idleFor(450, TimeUnit.MILLISECONDS)

    private fun settings(block: MainActivity.() -> Unit) {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        try {
            settle()
            val activity = controller.get()
            activity.tap(R.id.homeSettings)
            block(activity)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun MainActivity.tap(id: Int) {
        assertTrue(resources.getResourceEntryName(id), findViewById<View>(id).performClick())
        settle()
    }
    private fun MainActivity.back() {
        onBackPressedDispatcher.onBackPressed()
        settle()
    }
    private fun MainActivity.sheet() = overlays.single { it.isShowing }
    private fun MainActivity.option(position: Int) {
        (sheet() as AlertDialog).listView.performItemClick(null, position, position.toLong())
        settle()
    }
    private fun MainActivity.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun MainActivity.plus(group: Int) {
        val slider = findViewById<ViewGroup>(group).findViewById<Slider>(R.id.slider)
        slider.requestFocus()
        slider.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        slider.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
        settle()
    }

    @Test @Config(sdk = [24, 34])
    fun clockPreviewIsADraftUntilSaveAndUsesHomeFormat() = settings {
        val prefs = Prefs(this)
        tap(R.id.dateTime)
        tap(R.id.clockMode)
        option(2)
        val layouts = findViewById<ViewGroup>(R.id.clockLayouts)
        layouts.getChildAt(ClockLayout.SECONDS.ordinal).performClick()
        tap(R.id.clockFont)
        option(2)
        assertFalse(findViewById<View>(R.id.previewDate).isVisible)
        assertEquals("HH:mm:ss", findViewById<TextClock>(R.id.previewTime).format24Hour)
        assertEquals("Serif", text(R.id.clockFont))
        assertEquals(DateTime.AUTO, prefs.dateTimeVisibility)
        assertFalse(personal.contains("clock"))
        back()
        assertEquals(ClockLayout.LARGE, personal.clockLayout)
        tap(R.id.dateTime)
        tap(R.id.clockMode)
        option(2)
        findViewById<ViewGroup>(R.id.clockLayouts).getChildAt(ClockLayout.SECONDS.ordinal).performClick()
        tap(R.id.clockFont)
        option(2)
        tap(R.id.saveClock)
        assertEquals(DateTime.TIME_ONLY, prefs.dateTimeVisibility)
        assertEquals("serif", personal.getString("clock", null))
        assertFalse(personal.contains("font"))
        assertEquals(getString(R.string.time_only), text(R.id.dateTime))
        back()
        assertEquals("HH:mm:ss", findViewById<TextClock>(R.id.clock).format24Hour)
        assertFalse(findViewById<View>(R.id.date).isVisible)
    }

    @Test fun automaticClockHidesWithWidgetsAndDateOnlyKeepsBatteryChoice() = settings {
        addDayPanels()
        tap(R.id.dateTime)
        assertTrue(findViewById<View>(R.id.clockHidden).isVisible)
        assertFalse(findViewById<View>(R.id.clockOptions).isVisible)
        tap(R.id.clockMode)
        option(3)
        assertTrue(findViewById<View>(R.id.previewDate).isVisible)
        assertFalse(findViewById<View>(R.id.previewTime).isVisible)
        val previous = findViewById<android.widget.CompoundButton>(R.id.batteryPercentage).isChecked
        findViewById<android.widget.CompoundButton>(R.id.batteryPercentage).performClick()
        settle()
        tap(R.id.saveClock)
        assertEquals(DateTime.DATE_ONLY, Prefs(this).dateTimeVisibility)
        assertEquals(!previous, personal.getBoolean("battery", previous))
    }

    @Test fun swipeNoneWorksBothWaysAndChoosingAnAppEnablesOnlyThatSide() = settings {
        val prefs = Prefs(this)
        val example = AppModel.App("Studio", null, "test.studio", "test.studio.First", user = Process.myUserHandle())
        ViewModelProvider(this)[MainViewModel::class.java].visibleApps.value = listOf(example)
        for (id in listOf(R.id.swipeLeftApp, R.id.swipeRightApp, R.id.buttonSwipe)) {
            tap(id)
            val sheet = sheet().window!!.decorView as ViewGroup
            sheet.descendants.filterIsInstance<TextView>().single { it.text.toString() == "None" }.performClick()
            settle()
            assertEquals("None", text(id))
        }
        assertFalse(prefs.swipeLeftEnabled || prefs.swipeRightEnabled)
        assertEquals("none", personal.getString("up", null))
        tap(R.id.swipeLeftApp)
        val list = (sheet().window!!.decorView as ViewGroup).descendants.filterIsInstance<RecyclerView>().single()
        list.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 640, 900)
        val row = requireNotNull(list.findViewHolderForAdapterPosition(0)).itemView
        assertTrue(row.performClick())
        settle()
        assertTrue("Picker stayed open", overlays.none { it.isShowing })
        assertEquals(example.appPackage, prefs.appPackageSwipeLeft)
        assertTrue(prefs.swipeLeftEnabled)
        assertFalse(prefs.swipeRightEnabled)
        assertEquals("Studio", text(R.id.swipeLeftApp))
        assertEquals(example.profileKey, prefs.appUserSwipeLeft)
    }

    @Test fun replacingASwipeShortcutClearsItsOldIdentityAndPreservesTheOtherSide() = settings {
        val prefs = Prefs(this)
        val personalApp = AppModel.App("Camera", null, "test.camera", "test.camera.Launch", user = Process.myUserHandle())
        val shortcut = AppModel.PinnedShortcut("Work chat", null, "test.chat", "team", user = Process.myUserHandle(),
            profileKey = "profile-work")
        prefs.saveSwipeApp(true, personalApp)
        prefs.saveSwipeApp(false, shortcut)
        assertTrue(prefs.isShortcutSwipeRight)
        assertEquals("team", prefs.shortcutIdSwipeRight)
        assertEquals("profile-work", prefs.appUserSwipeRight)
        assertTrue(prefs.appActivityClassNameRight.isNullOrBlank())
        prefs.saveSwipeApp(false, null)
        assertTrue(prefs.swipeLeftEnabled)
        assertFalse(prefs.swipeRightEnabled)
        assertEquals(personalApp.activityClassName, prefs.appActivityClassNameSwipeLeft)
        prefs.saveSwipeApp(false, personalApp)
        assertTrue(prefs.swipeRightEnabled)
        assertFalse(prefs.isShortcutSwipeRight)
        assertEquals("", prefs.shortcutIdSwipeRight)
        assertEquals(personalApp.profileKey, prefs.appUserSwipeRight)
        assertEquals(personalApp.activityClassName, prefs.appActivityClassNameRight)
    }

    @Test fun homeAlignmentCanBeChangedBeforeSettingTheDefaultLauncher() = settings {
        val prefs = Prefs(this)
        fun alignRightAndBottom() {
            tap(R.id.alignment)
            val dialog = sheet() as AlertDialog
            dialog.listView.performItemClick(null, 2, 2L)
            val content = dialog.window!!.decorView as ViewGroup
            content.descendants.filterIsInstance<android.widget.CompoundButton>().single { it.text == "Align to bottom" }
                .performClick()
        }
        alignRightAndBottom()
        sheet().cancel()
        settle()
        assertEquals(android.view.Gravity.START, prefs.homeAlignment)
        assertFalse(prefs.homeBottomAlignment)
        alignRightAndBottom()
        (sheet() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        settle()
        assertEquals(android.view.Gravity.END, prefs.homeAlignment)
        assertTrue(prefs.homeBottomAlignment)
        assertEquals("Right, bottom", text(R.id.alignment))
        assertEquals(android.view.Gravity.START, prefs.appLabelAlignment)
        back()
        val column = findViewById<android.widget.LinearLayout>(R.id.column)
        assertEquals(android.view.Gravity.END or android.view.Gravity.BOTTOM, column.gravity)
    }

    @Test @Config(qualifiers = "w320dp-h568dp-320dpi")
    fun smallScreenKeepsClockPreviewAboveTheScrollingControls() = settings {
        tap(R.id.dateTime)
        val preview = findViewById<View>(R.id.clockPreview)
        val scroller = findViewById<android.widget.ScrollView>(R.id.clockScroll)
        val parent = scroller.parent as ViewGroup
        parent.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1136, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, 640, 1136)
        val before = preview.bottom
        scroller.scrollTo(0, scroller.getChildAt(0).height)
        assertTrue(scroller.scrollY > 0)
        assertEquals(before, preview.bottom)
        assertTrue(preview.bottom <= scroller.top)
        assertTrue(scroller.height >= px(180))
        findViewById<ViewGroup>(R.id.clockLayouts).getChildAt(ClockLayout.STACK.ordinal).performClick()
        settle()
        assertEquals(2, findViewById<TextClock>(R.id.previewTime).maxLines)
    }

    @Test fun listAlignmentAndLabelStylesAreIndependentOfHomeAndClock() = settings {
        val prefs = Prefs(this)
        val previous = prefs.homeAlignment
        tap(R.id.listAlignment)
        option(2)
        assertEquals(android.view.Gravity.END, prefs.appLabelAlignment)
        assertEquals(previous, prefs.homeAlignment)
        tap(R.id.fonts)
        tap(R.id.labelFont)
        option(3)
        assertEquals("Mono", text(R.id.labelFont))
        assertEquals("monospace", personal.getString("font", null))
        assertFalse(personal.contains("clock"))
        assertFalse(findViewById<View>(R.id.iconSize).isVisible)
        tap(R.id.iconStyle)
        option(1)
        assertEquals(IconStyle.OUTLINE, personal.iconStyle)
        assertTrue(findViewById<View>(R.id.iconSize).isVisible)
        plus(R.id.rowSpacing)
        assertEquals(55, favouriteSpacing)
        plus(R.id.labelSize)
        assertEquals(LABEL_SIZE + 1, personal.getInt("size", 0))
        plus(R.id.iconSize)
        assertEquals(33, personal.getInt("iconSize", 0))
        tap(R.id.textSizeValue)
        (sheet() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        settle()
        assertEquals(1f, prefs.textSizeScale)
        back()
        assertNotNull(findViewById<View>(R.id.settingsToolbar))
    }

    @Test fun wallpaperPreviewAndBackLeaveTheOriginalTintAlone() = settings {
        personal.edit { putInt("tintAmount", 67) }
        tap(R.id.chooseWallpaper)
        plus(R.id.wallpaperTint)
        val nav = supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val editor = nav.childFragmentManager.fragments.filterIsInstance<WallpaperFragment>().single()
        val draft = ViewModelProvider(editor)[WallpaperDraft::class.java]
        assertSame(application, draft.getApplication<android.app.Application>())
        assertEquals(68, draft.tint)
        assertEquals(67, personal.wallpaperTint)
        draft.select(createBitmap(300, 210).apply { eraseColor(Color.RED) })
        settle()
        assertTrue(findViewById<View>(R.id.wallpaperZoom).isVisible)
        plus(R.id.wallpaperZoom)
        assertTrue(draft.crop.zoom > 1f)
        tap(R.id.previewWallpaper)
        assertTrue(findViewById<View>(R.id.wallpaperHome).isVisible)
        back()
        assertTrue(findViewById<View>(R.id.wallpaperControls).isVisible)
        tap(R.id.resetWallpaper)
        assertEquals(1f, draft.crop.zoom)
        assertEquals(DEFAULT_TINT, draft.tint)
        back()
        assertEquals(67, personal.wallpaperTint)
        assertEquals(R.id.settingsFragment, findNavController(R.id.nav_host_fragment).currentDestination?.id)
        tap(R.id.chooseWallpaper)
        plus(R.id.wallpaperTint)
        tap(R.id.saveWallpaper)
        for (i in 0..50) {
            if (findNavController(R.id.nav_host_fragment).currentDestination?.id == R.id.settingsFragment) break
            Thread.sleep(10)
            main.idle()
        }
        settle()
        assertEquals(68, personal.wallpaperTint)
        assertEquals("68% tint", text(R.id.chooseWallpaper))
    }

    @Test @Config(sdk = [24, 34])
    fun wallpaperPreviewAccountsForAndroidZoomOnlyOnANewPhoto() = settings {
        tap(R.id.chooseWallpaper)
        val image = findViewById<WallpaperPhotoView>(R.id.wallpaperImage)
        val editor = supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
            .childFragmentManager.fragments.filterIsInstance<WallpaperFragment>().single()
        val draft = ViewModelProvider(editor)[WallpaperDraft::class.java]
        assertEquals(1f, image.scaleX)
        draft.select(createBitmap(200, 400))
        settle()
        // Only the Android 14 test image applies an extra 10% zoom to Home.
        val expected = if (Build.VERSION.SDK_INT == 34) 1.1f else 1f
        assertEquals(expected, image.scaleX, .001f)
        assertEquals(image.scaleX, image.scaleY)
        assertEquals(1f, draft.crop.zoom)
        tap(R.id.previewWallpaper)
        assertEquals(expected, image.scaleX, .001f)
        back()
        tap(R.id.currentWallpaper)
        assertEquals(1f, image.scaleX)
        assertEquals(1f, image.scaleY)
        assertNull(image.drawable)
    }

    @Test fun photoDragDoesNotTogglePreviewAndCancellingPositionRestoresCrop() = settings {
        tap(R.id.chooseWallpaper)
        val image = findViewById<WallpaperPhotoView>(R.id.wallpaperImage)
        val editor = supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
            .childFragmentManager.fragments.filterIsInstance<WallpaperFragment>().single()
        val draft = ViewModelProvider(editor)[WallpaperDraft::class.java]
        draft.select(createBitmap(400, 200))
        settle()
        image.layout(0, 0, 360, 720)
        val time = SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, 240f, 0)
            image.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, 180f)
        touch(MotionEvent.ACTION_MOVE, 80f)
        touch(MotionEvent.ACTION_UP, 80f)
        assertTrue(draft.crop.x > .5f)
        assertTrue(findViewById<View>(R.id.wallpaperControls).isVisible)
        val dragged = draft.crop.x
        tap(R.id.wallpaperPosition)
        val slider = (sheet().window!!.decorView as ViewGroup).descendants.filterIsInstance<Slider>().first()
        slider.requestFocus()
        slider.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        slider.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(draft.crop.x > dragged)
        sheet().cancel()
        settle()
        assertEquals(dragged, draft.crop.x)
        touch(MotionEvent.ACTION_DOWN, 180f)
        touch(MotionEvent.ACTION_UP, 180f)
        assertTrue(findViewById<View>(R.id.wallpaperHome).isVisible)
        back()
        assertEquals(dragged, draft.crop.x)
        assertTrue(findViewById<View>(R.id.wallpaperControls).isVisible)
    }

    @Test fun lockPermissionRequiresExplicitConsent() = settings {
        tap(R.id.toggleLock)
        val dialog = sheet() as AlertDialog
        assertTrue(dialog.window!!.attributes.isFitInsetsIgnoringVisibility)
        assertTrue(dialog.findViewById<TextView>(android.R.id.message)!!.text.toString().contains("accessibility", true))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        settle()
        assertFalse(Prefs(this).lockModeOn)
        assertNull(shadowOf(this).nextStartedActivity)
        tap(R.id.toggleLock)
        (sheet() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        settle()
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(this).nextStartedActivity?.action)
    }
}
