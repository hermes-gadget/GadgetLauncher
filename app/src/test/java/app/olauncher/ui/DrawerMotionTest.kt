package app.olauncher.ui

import android.content.Intent
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Rect
import android.os.Build
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h820dp-port")
class DrawerMotionTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var surface: HomeSurface
    private val home get() = surface.findViewById<View>(R.id.homeContent)
    private val drawer get() = surface.findViewById<ViewGroup>(R.id.liveDrawer)
    private val list get() = drawer.findViewById<RecyclerView>(R.id.recyclerView)
    private val homeIntent get() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    private var start = 0L

    private fun launch() {
        val apps = ('A'..'Z').flatMap { letter -> (1..3).map { index ->
            val name = "$letter$index"
            AppModel.App(name, null, "test.$name", "test.$name.Main", user = Process.myUserHandle())
        } }
        Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            saveFavourites(apps.take(8).map { Prefs.Favourite(null, it) })
        }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        surface = activity.findViewById(R.id.mainLayout)
        settle()
    }

    @After fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
    }

    private fun advanceFrames(count: Int) = repeat(count) { main.idleFor(16, TimeUnit.MILLISECONDS) }
    private fun settle() = advanceFrames(20)

    private fun touch(action: Int, y: Int, ms: Long = 0, x: Int = 136) {
        if (action == MotionEvent.ACTION_DOWN) start = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(start, start + ms, action, ctx.px(x).toFloat(), ctx.px(y).toFloat(), 0)
        assertTrue(surface.dispatchTouchEvent(e))
        e.recycle()
    }

    private fun swipe(from: Int, to: Int, ms: Long = 260) {
        touch(MotionEvent.ACTION_DOWN, from)
        touch(MotionEvent.ACTION_MOVE, (from + to) / 2, ms / 2)
        touch(MotionEvent.ACTION_MOVE, to, ms)
        touch(MotionEvent.ACTION_UP, to, ms + 4)
    }

    private fun assertHome() {
        assertTrue(home.isVisible && !drawer.isVisible)
        assertEquals(0, drawer.childCount)
        assertEquals(0f, home.translationY, 0f)
        assertNull(surface.closeDrawer)
    }

    @Suppress("DEPRECATION")
    @Test @Config(sdk = [24, 34, 36])
    fun navigationBackgroundIsTransparentWithoutAContrastStrip() {
        launch()
        val window = controller.get().window
        val flags = window.attributes.flags
        assertEquals(0, flags and WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS != 0)
        assertEquals(Color.TRANSPARENT, window.navigationBarColor)
        if (Build.VERSION.SDK_INT >= 29) {
            assertFalse(window.isNavigationBarContrastEnforced)
            assertEquals(Color.TRANSPARENT, window.navigationBarDividerColor)
        }
    }

    @Test @Config(sdk = [34, 36])
    fun systemHomeStripDoesNotOpenTheDrawerEvenIfCancelIsLate() {
        launch()
        val bottom = (surface.height / ctx.resources.displayMetrics.density).toInt()
        surface.dispatchApplyWindowInsets(WindowInsets.Builder()
            .setInsets(WindowInsets.Type.mandatorySystemGestures(), Insets.of(0, 0, 0, ctx.px(32)))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, ctx.px(20))).build())
        touch(MotionEvent.ACTION_DOWN, bottom - 25)
        touch(MotionEvent.ACTION_MOVE, bottom - 245, 50)
        assertHome()
        touch(MotionEvent.ACTION_CANCEL, bottom - 360, 68)
        swipe(bottom - 8, bottom - 280)
        assertHome()
        swipe(bottom - 45, bottom - 240)
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
    }

    @Test @Config(sdk = [34, 36])
    fun shortSlowPullCancelsButQuickFlickWorksBothWays() {
        launch()
        swipe(540, 492)
        settle()
        assertHome()
        swipe(540, 492, 42)
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        swipe(300, 348)
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        swipe(300, 348, 42)
        settle()
        assertHome()
    }

    @Test fun cancelledDragsAndReversingASettlingSlideLeaveNoStaleChild() {
        launch()
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        touch(MotionEvent.ACTION_DOWN, 560)
        touch(MotionEvent.ACTION_MOVE, 320, 140)
        assertTrue(home.translationY < 0 && drawer.isVisible)
        touch(MotionEvent.ACTION_CANCEL, 320, 150)
        settle()
        assertHome()
        swipe(580, 360)
        advanceFrames(3)
        val before = drawer.translationY
        assertTrue(before > 0 && before < surface.height - ctx.px(220))
        touch(MotionEvent.ACTION_DOWN, 300)
        assertEquals(before, drawer.translationY, .1f)
        touch(MotionEvent.ACTION_MOVE, 500, 130)
        assertTrue(drawer.translationY > before)
        touch(MotionEvent.ACTION_UP, 500, 135)
        settle()
        assertHome()
    }

    @Test @Config(sdk = [34, 36])
    fun predictiveBackCanBeCancelledThenCommitted() {
        launch()
        swipe(540, 335)
        settle()
        val motion = requireNotNull(surface.motion)
        motion.startBack()
        motion.progressBack(.45f)
        assertEquals(surface.height * .45f, drawer.translationY, .1f)
        motion.cancelBack()
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        assertEquals(0f, drawer.translationY, 0f)
        motion.startBack()
        motion.progressBack(.65f)
        surface.closeDrawer!!.invoke()
        settle()
        assertHome()
    }

    @Test fun widgetHoldAndResizeOwnTheWholeTouchStream() {
        ctx.addDayPanels()
        Placement(height = 190).save(ctx, HOME_STACK)
        launch()
        val widget = surface.findViewById<ViewGroup>(R.id.glance).getChildAt(0)
        val rect = Rect(0, 0, widget.width, widget.height)
        surface.offsetDescendantRectToMyCoords(widget, rect)
        val y = (rect.centerY() / ctx.resources.displayMetrics.density).toInt()
        val wait = ViewConfiguration.getLongPressTimeout().toLong() + 20
        touch(MotionEvent.ACTION_DOWN, y)
        main.idleFor(wait, TimeUnit.MILLISECONDS)
        touch(MotionEvent.ACTION_MOVE, y - 45, wait + 50)
        touch(MotionEvent.ACTION_UP, y - 45, wait + 64)
        settle()
        assertHome()
        assertEquals(145, Placement.read(ctx, HOME_STACK).height)
        assertTrue(home.findViewById<View>(R.id.homeApp8).isVisible)
    }

    @Test fun customisedSwipeOnTheButtonStillOpensSearch() {
        ctx.personal.edit { putString("up", "search") }
        launch()
        val button = surface.findViewById<View>(R.id.quick)
        val rect = Rect(0, 0, button.width, button.height)
        surface.offsetDescendantRectToMyCoords(button, rect)
        val density = ctx.resources.displayMetrics.density
        val x = (rect.centerX() / density).toInt()
        val y = (rect.centerY() / density).toInt()
        touch(MotionEvent.ACTION_DOWN, y, x = x)
        touch(MotionEvent.ACTION_MOVE, y - 125, 86, x)
        assertHome()
        touch(MotionEvent.ACTION_UP, y - 145, 104, x)
        settle()
        assertTrue(drawer.findViewById<EditText>(R.id.search_src_text).hasFocus())
    }

    @Test fun aSwipeThroughTheTopOfTheListContinuesIntoHome() {
        launch()
        swipe(556, 321)
        settle()
        list.scrollBy(0, ctx.px(185))
        assertTrue(list.canScrollVertically(-1))
        val before = list.computeVerticalScrollOffset()
        touch(MotionEvent.ACTION_DOWN, 160)
        for (step in 1..6) touch(MotionEvent.ACTION_MOVE, 160 + 12 * step, 16L * step)
        assertTrue(list.canScrollVertically(-1))
        val after = list.computeVerticalScrollOffset()
        assertTrue("List did not scroll from $before to $after, state ${list.scrollState}", after < before)
        assertFalse(home.isVisible)
        touch(MotionEvent.ACTION_MOVE, 425, 212)
        assertFalse("List offset ${list.computeVerticalScrollOffset()}", list.canScrollVertically(-1))
        assertTrue("No handoff, offset ${drawer.translationY}", home.isVisible && drawer.translationY > 0)
        touch(MotionEvent.ACTION_MOVE, 580, 318)
        assertTrue(home.isVisible && drawer.translationY > ctx.px(150))
        touch(MotionEvent.ACTION_UP, 584, 330)
        settle()
        assertHome()
    }

    @Test fun keyboardWaitsForCommittedSwipeAndSearchCanBePulledBack() {
        Prefs(ctx).autoShowKeyboard = true
        launch()
        swipe(540, 494)
        assertFalse(drawer.findViewById<View>(R.id.searchBar).isVisible)
        settle()
        assertHome()
        swipe(540, 355)
        assertFalse(drawer.findViewById<View>(R.id.searchBar).isVisible)
        settle()
        val field = drawer.findViewById<EditText>(R.id.search_src_text)
        assertTrue(field.hasFocus())
        field.setText("A")
        list.awaitAppCount(3)
        swipe(160, 390)
        assertEquals("A", field.text.toString())
        settle()
        assertHome()
    }

    @Test fun profileChangesDuringADragNeverLeavePrivateAppsInTheDrawer() {
        launch()
        val model = ViewModelProvider(controller.get())[MainViewModel::class.java]
        val count = model.visibleApps.value!!.size
        val other = UserHandle.getUserHandleForUid(1_010_000)
        val privateApp = AppModel.App("Example", null, "test.private", "test.private.Main", user = other)
        model.privateSpaceAvailable.value = true
        model.privateSpaceApps.value = listOf(privateApp)
        model.privateSpaceLocked.value = false
        touch(MotionEvent.ACTION_DOWN, 500)
        touch(MotionEvent.ACTION_MOVE, 280, 150)
        val adapter = list.adapter as AppDrawerAdapter
        assertEquals(count + 2, adapter.itemCount)
        assertTrue(adapter.currentList.last().privateSpace)
        model.clearPrivateSpace()
        list.awaitAppCount(count + 1)
        assertEquals(AppModel.PrivateSpaceHeader(true), adapter.currentList.last().app)
        assertFalse(adapter.currentList.any { it.privateSpace || it.app == privateApp })
        touch(MotionEvent.ACTION_UP, 280, 172)
        settle()
        model.privateSpaceAvailable.value = false
        list.awaitAppCount(count)
        assertFalse(adapter.currentList.any { it.app is AppModel.PrivateSpaceHeader })
    }

    @Test fun pausingMidGestureSettlesOnceAndNextSwipeStillWorks() {
        launch()
        touch(MotionEvent.ACTION_DOWN, 540)
        touch(MotionEvent.ACTION_MOVE, 330, 140)
        controller.pause().resume()
        settle()
        assertHome()
        swipe(540, 355)
        controller.pause().resume()
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        assertEquals(1, drawer.childCount)
        swipe(160, 355)
        controller.pause().resume()
        settle()
        assertHome()
    }

    @Test @Config(sdk = [24, 34])
    fun disabledAnimationsKeepGesturesAndSkipMotion() {
        launch()
        controller.pause()
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        controller.resume()
        swipe(540, 355)
        assertTrue(drawer.isVisible && !home.isVisible)
        assertEquals(0f, drawer.translationY, 0f)
        swipe(160, 350)
        assertHome()
    }

    @Test @Config(sdk = [34, 36], qualifiers = "w360dp-h422dp-port")
    fun repeatedHomePreservesScrollAndRealHomeClosesTheDrawer() {
        launch()
        val scroll = surface.findViewById<HomeViewport>(R.id.homeScroll)
        scroll.scrollBy(0, ctx.px(40))
        val previous = scroll.scrollY
        assertTrue(previous > 0)
        controller.pause().newIntent(homeIntent).resume()
        settle()
        assertHome()
        assertEquals(previous, scroll.scrollY)
        assertFalse(controller.get().repeatingHome)
        surface.findViewById<AlphabetRail>(R.id.rail).jump("A", true)
        assertTrue(drawer.isVisible)
        controller.pause().newIntent(homeIntent).resume()
        settle()
        assertHome()
    }
}
