package app.olauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Rect
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants.DateTime
import app.olauncher.data.Prefs
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

// ListAdapter calculates its diff off the main thread. Drain the UI queue
// until the filtered snapshot is actually in use before measuring or drawing.
internal fun RecyclerView.awaitAppCount(expected: Int) {
    val main = shadowOf(Looper.getMainLooper())
    repeat(200) {
        main.idle()
        if (adapter!!.itemCount == expected) return
        Thread.sleep(5)
    }
    assertEquals(expected, adapter!!.itemCount)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-night-280dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawerLayoutTest {
    private val width = 720
    private val height = 1600
    private val names = listOf("Calendar", "Camera", "Chrome", "Clock", "Contacts", "Drive", "Files", "Gmail",
        "Google", "Maps", "Messages", "Phone", "Photos", "Settings", "Tips", "Translate", "Videos", "YouTube")
    private val apps get() = names.map {
        AppModel.App(it, null, "test.$it", "test.$it.Main", user = Process.myUserHandle())
    }

    private fun layout(surface: View) {
        surface.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        surface.layout(0, 0, width, height)
    }

    // Optional native Android view renders for the guide, with a solid wallpaper.
    private fun capture(surface: View, name: String) {
        val path = System.getenv("GADGET_CAPTURE_DIR") ?: return
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xff1f2937.toInt())
        canvas.translate(-surface.scrollX.toFloat(), -surface.scrollY.toFloat())
        surface.draw(canvas)
        File(path, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    @Test fun settingsShowsHomeControlsOnceAndKeepsTheLastGroupReachable() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idleFor(500, TimeUnit.MILLISECONDS)
        val screen = activity.findViewById<ScrollView>(R.id.scrollView)
        layout(screen)
        val labels = screen.descendants.filterIsInstance<TextView>().map { it.text.toString() }.toList()
        for (id in listOf(R.string.edit_favourites, R.string.home_widgets, R.string.home_layout,
            R.string.at_a_glance, R.string.folders, R.string.headphones_and_speakers,
            R.string.button_tap, R.string.button_swipe, R.string.time_reminders, R.string.pause_before_opening)) {
            val text = activity.getString(id)
            assertEquals(text, 1, labels.count { it == text })
        }
        assertFalse("More home options" in labels)
        assertFalse("Personalise" in labels)
        screen.descendants.filterIsInstance<MaterialSwitch>().filter { it.isVisible }.forEach { toggle ->
            assertTrue(toggle.text.isNotBlank())
            assertEquals((toggle.parent as View).width, toggle.width)
            assertTrue(toggle.isClickable && toggle.height >= activity.px(48))
        }
        capture(screen, "settings")
        screen.scrollTo(0, (screen.getChildAt(0).height - screen.height) / 2)
        capture(screen, "settings-search")
        screen.scrollTo(0, screen.getChildAt(0).height)
        assertTrue(screen.canScrollVertically(-1))
        assertFalse(screen.canScrollVertically(1))
        capture(screen, "settings-gestures")
        controller.pause().stop().destroy()
    }

    @Test fun wallpaperPreviewUsesHomePositionsWithAndWithoutTheClock() {
        val catalogue = apps.take(5)
        val main = shadowOf(Looper.getMainLooper())
        val bars = WindowInsets.Builder().setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 84)).build()
        fun bounds(surface: ViewGroup, child: View) = Rect().also {
            child.getDrawingRect(it)
            surface.offsetDescendantRectToMyCoords(child, it)
        }
        for (clock in listOf(true, false)) {
            Prefs(RuntimeEnvironment.getApplication()).apply {
                hideSetDefaultLauncher = true
                dateTimeVisibility = if (clock) DateTime.ON else DateTime.OFF
                homeAlignment = if (clock) Gravity.START else Gravity.END
                homeBottomAlignment = !clock
                saveFavourites(catalogue.map { Prefs.Favourite(null, it) })
            }
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
            try {
                val activity = controller.get()
                val model = ViewModelProvider(activity)[MainViewModel::class.java]
                main.idle()
                model.visibleApps.value = catalogue
                val home = activity.findViewById<ViewGroup>(R.id.mainLayout)
                home.dispatchApplyWindowInsets(bars)
                layout(home)
                val first = bounds(home, home.findViewById(R.id.homeApp1))
                val time = bounds(home, home.findViewById(R.id.clock))
                for (id in listOf(R.id.homeSettings, R.id.chooseWallpaper, R.id.previewWallpaper)) {
                    activity.findViewById<View>(id).performClick()
                    main.idleFor(500, TimeUnit.MILLISECONDS)
                }
                model.visibleApps.value = catalogue
                val preview = activity.findViewById<View>(R.id.wallpaperHome).parent as ViewGroup
                preview.dispatchApplyWindowInsets(bars)
                layout(preview)
                val rows = preview.findViewById<ViewGroup>(R.id.wallpaperLabels)
                assertEquals(5, rows.childCount)
                assertEquals(first, bounds(preview, rows.getChildAt(0)))
                assertEquals(clock, preview.findViewById<View>(R.id.wallpaperDateTime).isVisible)
                if (clock) assertEquals(time, bounds(preview, preview.findViewById(R.id.wallpaperClock)))
            } finally {
                controller.pause().stop().destroy()
            }
        }
    }

    @Test fun upAndDownFollowTheFingerAndSettleWithoutCrossfading() {
        val catalogue = apps
        Prefs(RuntimeEnvironment.getApplication()).apply {
            hideSetDefaultLauncher = true
            saveFavourites(listOf(11, 10, 1, 12, 2, 9, 0, 7).map { Prefs.Favourite(null, catalogue[it]) })
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        // Advance one vsync at a time, including while the pages settle.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = catalogue
        val surface = activity.findViewById<HomeSurface>(R.id.mainLayout)
        val home = surface.findViewById<View>(R.id.homeContent)
        val drawer = surface.findViewById<ViewGroup>(R.id.liveDrawer)
        val rail = surface.findViewById<View>(R.id.rail)
        val last = home.findViewById<View>(R.id.homeApp8)
        val button = surface.findViewById<View>(R.id.quick)
        var start = 0L
        var frame = 0
        fun tick(action: Int? = null, y: Int = 0) {
            if (action != null) {
                val time = SystemClock.uptimeMillis()
                if (action == MotionEvent.ACTION_DOWN) start = time
                val e = MotionEvent.obtain(start, time, action, 305f, y.toFloat(), 0)
                assertTrue(surface.dispatchTouchEvent(e))
                e.recycle()
            }
            main.idleFor(16, TimeUnit.MILLISECONDS)
            layout(surface)
            capture(surface, "swipe-" + frame++.toString().padStart(3, '0'))
        }
        fun checkDrag(offset: Int) {
            assertTrue(home.isVisible && drawer.isVisible)
            assertTrue(home.translationY in -offset.toFloat()..0f)
            assertEquals(height - offset.toFloat(), drawer.translationY, .1f)
            val bottom = IntArray(2)
            last.getLocationInWindow(bottom)
            assertTrue(bottom[1] + last.height <= drawer.translationY)
            assertEquals(0f, rail.translationY, 0f)
            assertEquals(0f, button.translationY, 0f)
            for (page in listOf(home, drawer, rail)) assertEquals(1f, page.alpha, 0f)
        }
        layout(surface)
        tick(MotionEvent.ACTION_DOWN, 1340)
        for (step in 1..16) {
            tick(MotionEvent.ACTION_MOVE, 1340 - step * 50)
            checkDrag(step * 50)
        }
        tick(MotionEvent.ACTION_UP, 540)
        assertTrue(drawer.translationY in 1f..800f)
        repeat(18) { tick() }
        assertTrue(drawer.isVisible && !home.isVisible)
        assertEquals(0f, drawer.translationY, 0f)
        assertEquals(1, drawer.childCount)
        tick(MotionEvent.ACTION_DOWN, 240)
        for (step in 1..16) {
            tick(MotionEvent.ACTION_MOVE, 240 + step * 50)
            checkDrag(height - step * 50)
            if (step == 2) assertTrue(last.getGlobalVisibleRect(android.graphics.Rect()))
        }
        tick(MotionEvent.ACTION_UP, 1040)
        assertTrue(home.translationY in -800f..-1f)
        repeat(18) { tick() }
        assertTrue(home.isVisible && !drawer.isVisible)
        assertEquals(0f, home.translationY, 0f)
        assertEquals(0, drawer.childCount)
        controller.pause().stop().destroy()
    }

    @Test fun railReleaseKeepsRowsInPlaceAndSearchFollowsTheKeyboard() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        val surface = activity.findViewById<HomeSurface>(R.id.mainLayout)
        val rail = surface.findViewById<AlphabetRail>(R.id.rail)
        layout(surface)
        rail.jump("C", true)
        layout(surface)
        val drawer = surface.findViewById<ViewGroup>(R.id.liveDrawer).getChildAt(0)
        val list = drawer.findViewById<RecyclerView>(R.id.recyclerView)
        val bar = drawer.findViewById<View>(R.id.searchBar)
        val button = drawer.findViewById<View>(R.id.drawerButton)
        assertFalse(bar.isVisible)
        assertTrue(button.isVisible)
        assertTrue(rail.isVisible)
        capture(surface, "drawer")
        fun touch(action: Int, letter: String) {
            val i = rail.letters.indexOf(letter)
            assertTrue(i >= 0)
            val step = minOf(27 * activity.resources.displayMetrics.density, rail.height.toFloat() / rail.letters.size)
            val y = rail.height / 2f + (i + .5f - rail.letters.size / 2f) * step
            val e = MotionEvent.obtain(0, 100, action, rail.width - 30f, y, 0)
            assertTrue(rail.dispatchTouchEvent(e))
            e.recycle()
        }
        fun positions() = listOf("Maps", "Messages").map {
            requireNotNull(list.findViewHolderForAdapterPosition(names.indexOf(it))).itemView.top
        }
        touch(MotionEvent.ACTION_DOWN, "D")
        touch(MotionEvent.ACTION_MOVE, "M")
        layout(surface)
        val during = positions()
        assertTrue(during.first() > 0)
        capture(surface, "wave")
        touch(MotionEvent.ACTION_UP, "M")
        list.requestLayout()
        layout(surface)
        assertEquals(during, positions())
        assertFalse(bar.isVisible)
        capture(surface, "released")
        button.performClick()
        main.idle()
        val field = drawer.findViewById<EditText>(R.id.search_src_text)
        assertTrue(field.hasFocus())
        field.setText("m")
        list.awaitAppCount(5)
        layout(surface)
        val matches = (list.adapter as AppDrawerAdapter).currentList.map { it.app.appLabel }
        assertEquals(listOf("Camera", "Chrome", "Gmail", "Maps", "Messages"), matches)
        assertTrue(bar.isVisible)
        assertFalse(rail.isVisible)
        assertFalse(button.isVisible)
        assertTrue(bar.top > height / 2)
        capture(surface, "search")
        var previous = 0
        for (keyboard in listOf(584, 760, 0)) {
            val ime = WindowInsets.Type.ime()
            val animation = WindowInsetsAnimation(ime, null, 250)
            drawer.dispatchWindowInsetsAnimationPrepare(animation)
            drawer.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(ime, Insets.of(0, 0, 0, keyboard))
                .setVisible(ime, keyboard > 0).build())
            layout(surface)
            assertTrue(bar.top > 0)
            assertEquals(height - maxOf(keyboard, activity.px(32)) - activity.px(8), bar.bottom)
            assertTrue((list.parent as View).bottom <= bar.top)
            val halfway = (previous + keyboard) / 2
            drawer.dispatchWindowInsetsAnimationProgress(WindowInsets.Builder()
                .setInsets(ime, Insets.of(0, 0, 0, halfway)).setVisible(ime, true).build(), listOf(animation))
            assertEquals(height - halfway - activity.px(8), bar.bottom + bar.translationY.toInt())
            drawer.dispatchWindowInsetsAnimationEnd(animation)
            assertEquals(0f, bar.translationY, 0f)
            previous = keyboard
        }
        controller.pause().stop().destroy()
    }
}
