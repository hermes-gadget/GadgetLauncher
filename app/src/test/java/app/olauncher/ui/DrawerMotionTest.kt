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

    private fun launch(favourites: Int = 8) {
        val apps = ('A'..'Z').flatMap { letter -> (1..3).map { index ->
            val name = "$letter$index"
            AppModel.App(name, null, "test.$name", "test.$name.Main", user = Process.myUserHandle())
        } }
        Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            saveFavourites(apps.take(favourites).map { Prefs.Favourite(null, it) })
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

    @Test @Config(sdk = [24, 34, 36], qualifiers = "w360dp-h700dp-port")
    fun scrollingToTheLastFavouriteNeedsANewSwipeToOpenAllApps() {
        launch(12)
        val scroll = home.findViewById<HomeViewport>(R.id.homeScroll)
        val last = home.findViewById<View>(R.id.homeApp12)
        val gear = surface.findViewById<View>(R.id.homeSettings)
        val before = IntArray(2).also(gear::getLocationInWindow)
        assertTrue(scroll.canScrollVertically(1))
        touch(MotionEvent.ACTION_DOWN, 555)
        for (step in 1..15) {
            touch(MotionEvent.ACTION_MOVE, 555 - step * 30, step * 24L)
            assertHome()
        }
        touch(MotionEvent.ACTION_UP, 105, 365)
        settle()
        assertHome()
        assertTrue(scroll.scrollY > 0)
        assertFalse(scroll.canScrollVertically(1))
        val rect = Rect()
        assertTrue(last.getGlobalVisibleRect(rect))
        assertEquals(last.height, rect.height())
        assertArrayEquals(before, IntArray(2).also(gear::getLocationInWindow))
        val bottom = scroll.scrollY
        swipe(515, 275)
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        swipe(170, 390)
        settle()
        assertHome()
        assertEquals(bottom, scroll.scrollY)
        swipe(100, 570)
        settle()
        assertHome()
        assertEquals(0, scroll.scrollY)
    }

    @Test @Config(qualifiers = "w360dp-h700dp-port")
    fun reversingAScrollFromTheLastFavouriteStaysOnHomeUntilLift() {
        launch(12)
        val scroll = home.findViewById<HomeViewport>(R.id.homeScroll)
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        val bottom = scroll.scrollY
        assertTrue(bottom > 0)
        touch(MotionEvent.ACTION_DOWN, 235)
        touch(MotionEvent.ACTION_MOVE, 280, 40)
        touch(MotionEvent.ACTION_MOVE, 365, 100)
        assertTrue(scroll.scrollY < bottom)
        touch(MotionEvent.ACTION_MOVE, 310, 155)
        assertHome()
        touch(MotionEvent.ACTION_MOVE, 140, 230)
        touch(MotionEvent.ACTION_UP, 140, 248)
        settle()
        assertHome()
        assertEquals(bottom, scroll.scrollY)
    }

    private fun centerOf(id: Int): Int {
        val row = home.findViewById<View>(id)
        val rect = Rect(0, 0, row.width, row.height)
        surface.offsetDescendantRectToMyCoords(row, rect)
        return (rect.centerY() / ctx.resources.displayMetrics.density).toInt()
    }

    private fun holdRow(id: Int): Int {
        val y = centerOf(id)
        touch(MotionEvent.ACTION_DOWN, y)
        // Android 7 adds the tap timeout before starting the long-press countdown.
        val wait = ViewConfiguration.getTapTimeout() + ViewConfiguration.getLongPressTimeout()
        main.idleFor(wait.toLong() + 20, TimeUnit.MILLISECONDS)
        assertTrue(surface.favouriteDrag!!.active)
        assertTrue(controller.get().overlays.none { it.isShowing })
        return y
    }

    @Test @Config(sdk = [24, 34, 36])
    fun draggingInsertsBetweenRowsAndOneTapUndoesTheMove() {
        launch()
        val prefs = Prefs(ctx)
        val original = (1..8).map(prefs::getAppName)
        val target = centerOf(R.id.homeApp4)
        holdRow(R.id.homeApp1)
        touch(MotionEvent.ACTION_MOVE, target, 660)
        assertEquals(original, (1..8).map(prefs::getAppName))
        touch(MotionEvent.ACTION_UP, target, 701)
        settle()
        assertHome()
        assertFalse(surface.favouriteDrag!!.active)
        assertEquals(listOf("A2", "A3", "B1", "A1"), (1..4).map(prefs::getAppName))
        val bar = controller.get().undoBar!!.view
        val undo = bar.findViewById<android.widget.TextView>(com.google.android.material.R.id.snackbar_action)
        assertEquals(controller.get().highlight, undo.currentTextColor)
        assertEquals(controller.get().getColor(R.color.settings_ink),
            bar.findViewById<android.widget.TextView>(com.google.android.material.R.id.snackbar_text).currentTextColor)
        assertTrue(undo.performClick())
        settle()
        assertEquals(original, (1..8).map(prefs::getAppName))
    }

    @Test @Config(qualifiers = "w360dp-h700dp-port")
    fun draggingAtTheEdgeScrollsAllTheWayToSlotTwelve() {
        launch(12)
        val scroll = home.findViewById<HomeViewport>(R.id.homeScroll)
        val edge = ((scroll.bottom - 2) / ctx.resources.displayMetrics.density).toInt()
        holdRow(R.id.homeApp2)
        touch(MotionEvent.ACTION_MOVE, edge, 710)
        advanceFrames(70)
        assertFalse(scroll.canScrollVertically(1))
        assertTrue(scroll.scrollY > 0)
        touch(MotionEvent.ACTION_UP, edge, 1920)
        settle()
        assertEquals("A2", Prefs(ctx).getAppName(12))
        assertHome()
    }

    @Test fun cancelledDragDoesNotReorderAndAStationaryHoldOpensTheMenuOnRelease() {
        launch()
        val at = holdRow(R.id.homeApp4)
        touch(MotionEvent.ACTION_MOVE, at - 136, 650)
        touch(MotionEvent.ACTION_CANCEL, at - 138, 660)
        settle()
        assertEquals("B1", Prefs(ctx).getAppName(4))
        assertEquals(0f, home.findViewById<View>(R.id.homeApp4).translationY, 0f)
        assertFalse(surface.favouriteDrag!!.active)
        val y = holdRow(R.id.homeApp4)
        touch(MotionEvent.ACTION_UP, y, 655)
        settle()
        assertTrue(controller.get().overlays.any { it.isShowing })
        assertNull(controller.get().undoBar)
        assertHome()
    }

    @Test fun customSwipeOpensAndroidSettingsAndFollowsTheFavourite() {
        launch()
        val prefs = Prefs(ctx)
        prefs.setRightAction(2, QuickAction(ActionKind.BLUETOOTH).encode())
        prefs.reorderFavourite(2, 4)
        ViewModelProvider(controller.get())[MainViewModel::class.java].refreshHome(true)
        settle()
        val y = centerOf(R.id.homeApp4)
        touch(MotionEvent.ACTION_DOWN, y, x = 82)
        touch(MotionEvent.ACTION_MOVE, y + 2, 80, 160)
        touch(MotionEvent.ACTION_UP, y + 2, 155, 242)
        settle()
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(controller.get()).nextStartedActivity.action)
        assertHome()
    }

    @Test @Config(sdk = [24, 34])
    fun searchWaitsForExplicitCommandsAndReturnsHomeWhenSubmitted() {
        ctx.personal.edit { putString("command:a1wifi", QuickAction(ActionKind.WIFI).encode()) }
        launch()
        surface.findViewById<View>(R.id.quick).performClick()
        settle()
        val search = drawer.findViewById<androidx.appcompat.widget.SearchView>(R.id.search)
        search.setQuery("A1", false)
        advanceFrames(36)
        assertTrue(drawer.isVisible)
        val command = drawer.findViewById<android.widget.TextView>(R.id.commandRow)
        assertTrue(command.isVisible && command.text.toString().contains("Wi-Fi"))
        assertNull(shadowOf(controller.get()).nextStartedActivity)
        search.setQuery("A1WIFI", true)
        settle()
        assertEquals(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS,
            shadowOf(controller.get()).nextStartedActivity.action)
        assertHome()
    }

    @Test fun directionsUseTheSavedDestinationOnlyAfterAnExplicitTap() {
        val place = "Corner of West & East #2"
        ctx.personal.edit { putString("command:ride", QuickAction(ActionKind.NAVIGATE, place).encode()) }
        launch()
        surface.findViewById<View>(R.id.quick).performClick()
        settle()
        drawer.findViewById<androidx.appcompat.widget.SearchView>(R.id.search).setQuery("ride", false)
        settle()
        val host = shadowOf(controller.get())
        assertNull(host.nextStartedActivity)
        assertTrue(drawer.findViewById<View>(R.id.commandRow).performClick())
        settle()
        val intent = host.nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("google.navigation:q=Corner%20of%20West%20%26%20East%20%232", intent.dataString)
        assertHome()
    }

    @Test fun tappingAProfileCommandRefreshesTheLiveHomeAndItsWidgets() {
        val profiles = HomeProfiles(ctx)
        assertTrue(profiles.create("Study", false))
        val study = profiles.active
        ctx.addDayPanels()
        Prefs(ctx).saveFavourite(1, AppModel.App("Z3", null, "test.Z3", "test.Z3.Main", user = Process.myUserHandle()))
        assertTrue(profiles.activate(DEFAULT_HOME))
        ctx.personal.edit { putString("command:study", QuickAction(ActionKind.PROFILE, study).encode()) }
        launch(12)
        val stack = home.findViewById<ViewGroup>(R.id.glance)
        assertEquals(0, stack.childCount)
        surface.findViewById<View>(R.id.quick).performClick()
        settle()
        drawer.findViewById<androidx.appcompat.widget.SearchView>(R.id.search).setQuery("stud", false)
        settle()
        assertTrue(drawer.findViewById<View>(R.id.commandRow).performClick())
        settle()
        assertHome()
        assertEquals(study, profiles.active)
        assertEquals("Z3", home.findViewById<android.widget.TextView>(R.id.homeApp1).text.toString())
        assertTrue(stack.getChildAt(0) is WidgetFrame)
        assertFalse(home.findViewById<View>(R.id.homeApp2).isVisible)
        assertFalse(home.findViewById<View>(R.id.dateTimeLayout).isVisible)
    }

    @Test fun enterOnAnUnfinishedCommandNeverSearchesTheWeb() {
        ctx.personal.edit {
            putString("command:network", QuickAction(ActionKind.WIFI).encode())
            putString("command:nearby", QuickAction(ActionKind.BLUETOOTH).encode())
        }
        launch()
        surface.findViewById<View>(R.id.quick).performClick()
        settle()
        val search = drawer.findViewById<androidx.appcompat.widget.SearchView>(R.id.search)
        search.setQuery("ne", true)
        settle()
        assertEquals(ctx.getString(R.string.several_commands),
            drawer.findViewById<android.widget.TextView>(R.id.noResults).text.toString())
        assertNull(shadowOf(controller.get()).nextStartedActivity)
        search.setQuery("near", true)
        settle()
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, shadowOf(controller.get()).nextStartedActivity.action)
        assertHome()
    }

    @Test @Config(qualifiers = "w360dp-h700dp-port")
    fun swipeOnSearchButtonStillBypassesAnOverflowingList() {
        launch(12)
        val scroll = home.findViewById<HomeViewport>(R.id.homeScroll)
        assertTrue(scroll.canScrollVertically(1))
        val button = surface.findViewById<View>(R.id.quick)
        val bounds = Rect()
        assertTrue(button.getGlobalVisibleRect(bounds))
        val density = ctx.resources.displayMetrics.density
        val x = (bounds.centerX() / density).toInt()
        val y = (bounds.centerY() / density).toInt()
        touch(MotionEvent.ACTION_DOWN, y, x = x)
        touch(MotionEvent.ACTION_MOVE, y - 110, 70, x)
        touch(MotionEvent.ACTION_UP, y - 150, 105, x)
        settle()
        assertTrue(drawer.isVisible && !home.isVisible)
        assertEquals(0, scroll.scrollY)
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
