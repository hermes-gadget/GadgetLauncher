package app.olauncher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Looper
import android.os.Process
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
        surface.draw(canvas)
        File(path, "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    @Test fun railReleaseKeepsRowsInPlaceAndSearchFollowsTheKeyboard() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val names = listOf("Calendar", "Camera", "Chrome", "Clock", "Contacts", "Drive", "Files", "Gmail",
            "Google", "Maps", "Messages", "Phone", "Photos", "Settings", "Tips", "Translate", "Videos", "YouTube")
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = names.map {
            AppModel.App(it, null, "test.$it", "test.$it.Main", user = Process.myUserHandle())
        }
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
        for (keyboard in listOf(584, 760, 0)) {
            drawer.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .setVisible(WindowInsets.Type.ime(), keyboard > 0).build())
            layout(surface)
            assertTrue(bar.top > 0)
            assertEquals(height - maxOf(keyboard, activity.px(32)) - activity.px(8), bar.bottom)
            assertTrue((list.parent as View).bottom <= bar.top)
        }
        controller.pause().stop().destroy()
    }
}
