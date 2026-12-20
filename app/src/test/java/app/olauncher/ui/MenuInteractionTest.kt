package app.olauncher.ui

import android.app.Dialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Looper
import android.os.Process
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.Transformation
import android.widget.EditText
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.findNavController
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MenuInteractionTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private fun app(label: String) = AppModel.App(label, null, "test.$label", "test.$label.Main",
        user = Process.myUserHandle())

    private fun MainActivity.menu(): Dialog = overlays.single { it.isShowing }
    private fun Dialog.labels() = (window!!.decorView as ViewGroup).descendants.filterIsInstance<TextView>()
    private fun MainActivity.tap(label: String) {
        menu().labels().first { it.text.toString().substringBefore('\n') == label }.performClick()
        main.idle()
    }

    private fun hold(frame: WidgetFrame) {
        fun send(action: Int) {
            val event = MotionEvent.obtain(0, 500, action, 120f, 60f, 0)
            frame.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        main.idleFor(ViewConfiguration.getLongPressTimeout().toLong() + 10, TimeUnit.MILLISECONDS)
        send(MotionEvent.ACTION_UP)
        main.idle()
    }

    @Test fun replacingMovingAndRemovingTheTwelfthFavouriteLeavesTheClockAlone() {
        val apps = ('A'..'N').map { app(it.toString()) }
        val prefs = Prefs(ctx)
        prefs.saveFavourites(apps.take(12).map { Prefs.Favourite(null, it) })
        // Bind the picker to this test's preferences. Robolectric's default
        // AndroidViewModelFactory can retain a previous test's Application.
        val picker = MainViewModel(ctx)
        picker.selectedApp(apps[13], Constants.FLAG_SET_CLOCK_APP)
        picker.selectedApp(apps[12], 12)
        assertEquals("M", prefs.getAppName(12))
        assertEquals(apps[13].appPackage, prefs.clockAppPackage)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        model.visibleApps.value = apps
        val last = activity.findViewById<TextView>(R.id.homeApp12)
        assertEquals("M", last.text.toString())
        assertTrue(last.performLongClick())
        activity.tap("Move up")
        assertEquals("M", prefs.getAppName(11))
        assertEquals("K", last.text.toString())
        assertTrue(last.performLongClick())
        activity.tap("Remove from favourites")
        assertFalse(prefs.hasFavourite(12))
        assertFalse(last.isVisible)
        assertEquals("M", prefs.getAppName(11))
        assertEquals(apps[13].appPackage, prefs.clockAppPackage)
        controller.pause().stop().destroy()
    }

    @Test fun holdRemovesOnlyTheVisibleWidgetAndKeepsAllEightApps() {
        val apps = ('A'..'H').map { app(it.toString()) }
        Prefs(ctx).saveFavourites(apps.map { Prefs.Favourite(null, it) })
        ctx.addDayPanels()
        Placement(height = 210).save(ctx, HOME_STACK)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        val box = activity.findViewById<ViewGroup>(R.id.glance)
        val lastApp = activity.findViewById<View>(R.id.homeApp8)
        assertTrue(lastApp.isVisible)
        box.getChildAt(1).performClick()
        hold(box.getChildAt(0) as WidgetFrame)
        val menu = activity.menu()
        assertTrue(menu.labels().any { it.text.toString() == "Outlook" })
        assertEquals("Remove widget", menu.labels().first { it.isClickable }.text.toString())
        activity.tap("Remove widget")
        assertEquals(listOf(DAY_PANEL), ctx.stackIds(HOME_STACK))
        assertEquals(DAY_PANEL, ctx.personal.getInt("currentWidget", -1))
        assertEquals(210, Placement.read(ctx, HOME_STACK).height)
        assertTrue(lastApp.isVisible)
        hold(box.getChildAt(0) as WidgetFrame)
        activity.tap("Remove widget")
        assertEquals(0, box.childCount)
        assertFalse(ctx.personal.contains("widgetHeight"))
        assertFalse(ctx.personal.contains("currentWidget"))
        assertTrue(activity.findViewById<View>(R.id.homeApp8).isVisible)
        assertTrue(activity.findViewById<View>(R.id.dateTimeLayout).isVisible)
        controller.pause().stop().destroy()
    }

    @Test fun removingTheLastVisiblePanelKeepsPendingWidgetsAndTheirPlacement() {
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL, 777), DAY_PANEL)
        Placement(height = 210).save(ctx, HOME_STACK)
        val data = LauncherBackup.export(ctx, mapOf(777 to "examples.clock/examples.clock.Time"))
        LauncherBackup.read(data.inputStream(), emptyMap()).restore(ctx)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        hold(activity.findViewById<ViewGroup>(R.id.glance).getChildAt(0) as WidgetFrame)
        activity.tap("Remove widget")
        assertTrue(ctx.stackIds(HOME_STACK).isEmpty())
        val request = missingWidgets(ctx.personal.getString("reconnect", null)).single()
        ctx.completeReconnect(HOME_STACK, request, 123)
        assertEquals(listOf(123), ctx.stackIds(HOME_STACK))
        assertEquals(210, Placement.read(ctx, HOME_STACK).height)
        controller.pause().stop().destroy()
    }

    @Implements(AppWidgetHost::class)
    class RecordingHost : ShadowAppWidgetHost() {
        companion object { val released = mutableListOf<Int>() }

        @Implementation
        fun deleteAppWidgetId(id: Int) { released.add(id) }
    }

    @Test @Config(shadows = [RecordingHost::class])
    fun holdingAHostedWidgetReleasesOnlyItsOwnIdEvenWithASkippedProvider() {
        RecordingHost.released.clear()
        val manager = shadowOf(AppWidgetManager.getInstance(ctx))
        fun bind(id: Int, name: String) {
            val info = AppWidgetProviderInfo().apply {
                provider = ComponentName(ctx.packageName, name)
                initialLayout = android.R.layout.simple_list_item_1
                minHeight = ctx.px(96)
            }
            // Android populates this hidden field when it unparcels the provider.
            ReflectionHelpers.setField(info, "providerInfo", ActivityInfo().apply {
                applicationInfo = ctx.applicationInfo
                packageName = ctx.packageName
                nonLocalizedLabel = name
            })
            manager.addBoundWidget(id, info)
        }
        bind(51, "Calendar")
        bind(72, "Music")
        // 99 is unavailable and has no host view. Position-based removal would
        // delete the wrong binding.
        ctx.saveStack(HOME_STACK, listOf(99, 51, 72), 51)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val box = activity.findViewById<ViewGroup>(R.id.glance)
        val frame = box.getChildAt(0) as WidgetFrame
        assertTrue(frame.getChildAt(0) is AppWidgetHostView)
        hold(frame)
        assertTrue(activity.menu().labels().any { it.text.toString() == "Calendar" })
        activity.tap("Remove widget")
        assertEquals(listOf(51), RecordingHost.released)
        assertEquals(listOf(99, 72), ctx.stackIds(HOME_STACK))
        assertEquals(72, ctx.personal.getInt("currentWidget", -1))
        assertTrue((box.getChildAt(0) as WidgetFrame).getChildAt(0) is AppWidgetHostView)
        controller.pause().stop().destroy()
    }

    @Test fun lowerStackRemovalLeavesTheUpperStackAlone() {
        ctx.saveStack(HOME_STACK, listOf(DAY_PANEL), DAY_PANEL)
        ctx.saveStack(BOTTOM_STACK, listOf(WEATHER_PANEL), WEATHER_PANEL)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val box = activity.findViewById<ViewGroup>(R.id.glanceBottom)
        hold(box.getChildAt(0) as WidgetFrame)
        activity.tap("Remove widget")
        assertTrue(ctx.stackIds(BOTTOM_STACK).isEmpty())
        assertEquals(listOf(DAY_PANEL), ctx.stackIds(HOME_STACK))
        assertEquals(0, box.childCount)
        controller.pause().stop().destroy()
    }

    @Test fun allAppsHasNoHeaderAndSearchOnlyAppearsAtTheBottomWhenRequested() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value =
            listOf(app("Calendar"), app("Maps"), app("Messages"))
        val rail = activity.findViewById<AlphabetRail>(R.id.rail)
        rail.jump("M", false)
        rail.jump("M", true)
        main.idle()
        val drawer = activity.findViewById<ViewGroup>(R.id.liveDrawer).getChildAt(0) as ViewGroup
        val bar = drawer.findViewById<View>(R.id.searchBar)
        val button = drawer.findViewById<View>(R.id.drawerButton)
        assertFalse(bar.isVisible)
        assertTrue(button.isVisible)
        assertTrue(drawer.descendants.none { it.contentDescription == "Folders" })
        button.performClick()
        main.idle()
        assertTrue(bar.isVisible)
        assertSame(bar, drawer.getChildAt(drawer.childCount - 1))
        assertFalse(button.isVisible)
        val field = drawer.findViewById<EditText>(R.id.search_src_text)
        assertTrue(field.hasFocus())
        field.setText("m")
        drawer.findViewById<RecyclerView>(R.id.recyclerView).awaitAppCount(2)
        assertFalse(rail.isVisible)
        field.text.clear()
        field.clearFocus()
        main.idle()
        assertFalse(bar.isVisible)
        assertTrue(button.isVisible)
        assertTrue(rail.isVisible)
        controller.pause().stop().destroy()
    }

    private fun swipe(left: Boolean, send: (MotionEvent) -> Boolean) {
        fun event(action: Int, distance: Int) {
            val x = if (left) ctx.px(distance) else ctx.resources.displayMetrics.widthPixels - ctx.px(distance)
            val value = MotionEvent.obtain(0, 200, action, x.toFloat(), ctx.px(380).toFloat(), 0)
            send(value)
            value.recycle()
        }
        event(MotionEvent.ACTION_DOWN, 2)
        event(MotionEvent.ACTION_MOVE, 36)
        event(MotionEvent.ACTION_UP, 112)
        main.idle()
    }

    @Test @Config(sdk = [24, 34])
    fun eitherEdgeReturnsOneMenuAtATimeEvenWithoutSystemGestures() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idle()
        activity.findViewById<View>(R.id.homeWidgets).performClick()
        main.idle()
        val homeWidgets = activity.menu()
        activity.tap("Above favourites")
        assertNotSame(homeWidgets, activity.menu())
        swipe(false, activity.menu().window!!.callback::dispatchTouchEvent)
        assertSame(homeWidgets, activity.menu())
        swipe(true, activity.menu().window!!.callback::dispatchTouchEvent)
        assertTrue(activity.overlays.none { it.isShowing })
        assertNotNull(activity.findViewById<View>(R.id.settingsToolbar))
        swipe(false, activity::dispatchTouchEvent)
        assertNotNull(activity.findViewById<View>(R.id.homeSettings))
        controller.pause().stop().destroy()
    }

    @Test fun holdingTheQuickButtonOpensSettingsAndEditsBothActionsInPlace() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val folder = AppModel.Folder("work", "Work")
        ctx.personal.edit().putStringSet("folderIds", setOf(folder.id))
            .putString("name:${folder.id}", folder.appLabel).putString("up", folder.ref).apply()
        activity.findViewById<View>(R.id.quick).performLongClick()
        main.idle()
        val settings = activity.findViewById<ViewGroup>(R.id.scrollView)
        assertNotNull(settings)
        assertTrue(activity.overlays.none { it.isShowing })
        val tap = settings.findViewById<TextView>(R.id.buttonTap)
        val swipe = settings.findViewById<TextView>(R.id.buttonSwipe)
        assertEquals("Search apps", tap.text.toString())
        assertEquals("Work", swipe.text.toString())
        settings.scrollTo(0, settings.height)
        val y = settings.scrollY
        assertTrue(y > 0)
        (tap.parent as View).performClick()
        activity.tap("All apps")
        assertEquals("drawer", ctx.personal.getString("tap", null))
        assertEquals("All apps", tap.text.toString())
        swipe.performClick()
        activity.tap("Search apps")
        assertEquals("search", ctx.personal.getString("up", null))
        assertEquals("Search apps", swipe.text.toString())
        assertSame(settings, activity.findViewById<View>(R.id.scrollView))
        assertEquals(y, settings.scrollY)
        activity.onBackPressedDispatcher.onBackPressed()
        main.idle()
        val button = activity.findViewById<View>(R.id.quick)
        assertEquals("All apps. Hold for launcher settings", button.contentDescription.toString())
        button.performClick()
        main.idle()
        assertTrue(activity.findViewById<View>(R.id.liveDrawer).isVisible)
        controller.pause().stop().destroy()
    }

    @Test fun homeEditorsReturnDirectlyToTheSamePositionInSettings() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idle()
        val scroll = activity.findViewById<ViewGroup>(R.id.scrollView)
        scroll.scrollTo(0, ctx.px(172))
        val y = scroll.scrollY
        assertTrue(y > 0)
        for ((id, title) in listOf(
            R.id.homeLayout to "Home layout", R.id.folders to "Folders",
            R.id.atAGlance to "At a glance",
            R.id.homeWidgets to "Home widgets", R.id.audioApps to "With headphones or a speaker",
            R.id.timeReminders to "Time reminders", R.id.pauseApps to "Pause for three seconds"
        )) {
            activity.findViewById<View>(id).performClick()
            main.idle()
            val menu = activity.menu()
            assertTrue(title, menu.labels().any { it.text.toString() == title })
            menu.cancel()
            main.idle()
            assertTrue(title, activity.overlays.none { it.isShowing })
            assertEquals(title, y, activity.findViewById<View>(R.id.scrollView).scrollY)
        }
        controller.pause().stop().destroy()
    }

    @Test fun aHomePreviewWaitsForTheSlideToFinishAndCanBeCancelledBeforeResume() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val nav = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val manager = nav.childFragmentManager
        val home = manager.fragments.filterIsInstance<HomeFragment>().single()
        fun queuePreview() {
            // During a pop animation the incoming fragment has started but cannot show a sheet yet.
            manager.beginTransaction().setMaxLifecycle(home, Lifecycle.State.STARTED).commitNow()
            manager.setFragmentResult(HOME_EDITOR, bundleOf("target" to R.id.homeLayout))
            main.idle()
            assertTrue(activity.overlays.none { it.isShowing })
        }
        fun finishSlide() {
            manager.beginTransaction().setMaxLifecycle(home, Lifecycle.State.RESUMED).commitNow()
            main.idle()
        }
        queuePreview()
        finishSlide()
        assertTrue(activity.menu().labels().any { it.text.toString() == "Home layout" })
        activity.menu().dismiss()
        main.idle()
        queuePreview()
        activity.onBackPressedDispatcher.onBackPressed()
        finishSlide()
        assertTrue(activity.overlays.none { it.isShowing })
        controller.pause().stop().destroy()
    }

    @Test fun settingsAndAppPickersSlideTogetherAndReverseOnBack() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val graph = controller.get().findNavController(R.id.nav_host_fragment).graph
        fun midSlide(animation: Int): Float {
            val slide = AnimationUtils.loadAnimation(ctx, animation)
            slide.initialize(400, 800, 400, 800)
            slide.startTime = 0
            val frame = Transformation()
            assertTrue(slide.getTransformation(slide.duration / 2, frame))
            assertEquals(1f, frame.alpha, 0f)
            val point = floatArrayOf(0f, 0f)
            frame.matrix.mapPoints(point)
            assertEquals(0f, point[1], 0f)
            return point[0]
        }
        for ((screen, action) in listOf(
            R.id.mainFragment to R.id.action_mainFragment_to_settingsFragment,
            R.id.mainFragment to R.id.action_mainFragment_to_appListFragment,
            R.id.appListFragment to R.id.action_appListFragment_to_settingsFragment2,
            R.id.settingsFragment to R.id.action_settingsFragment_to_appListFragment
        )) {
            val nav = requireNotNull(graph.findNode(screen)?.getAction(action)?.navOptions)
            val next = midSlide(nav.enterAnim)
            val old = midSlide(nav.exitAnim)
            assertTrue(next > 0 && old < 0)
            assertEquals(400f, next - old, .1f)
            assertEquals(-next, midSlide(nav.popEnterAnim), .1f)
            assertEquals(-old, midSlide(nav.popExitAnim), .1f)
        }
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "ar-ldrtl-w390dp-h820dp-port")
    fun rightToLeftMenusMirrorTheTransitionButKeepTheControlsOnTheRight() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        val nav = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val fragment = nav.childFragmentManager.fragments.filterIsInstance<HomeFragment>().single()
        val entering = requireNotNull(fragment.onCreateAnimation(0, true, R.anim.enter_right))
        entering.initialize(400, 800, 400, 800)
        entering.startTime = 0
        val frame = Transformation()
        entering.getTransformation(0, frame)
        val point = floatArrayOf(0f, 0f)
        frame.matrix.mapPoints(point)
        assertEquals(-400f, point[0], .1f)
        val controls = activity.findViewById<ViewGroup>(R.id.homeActions)
        val gear = controls.findViewById<View>(R.id.homeSettings)
        val search = controls.findViewById<View>(R.id.quick)
        assertTrue(gear.left > controls.width / 2 && gear.right <= search.left)
        controller.pause().stop().destroy()
    }

    @Test fun systemCancellationDoesNotPopTwiceAndHomeNeverReopensAnAncestor() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        main.idle()
        activity.findViewById<View>(R.id.quick).performLongClick()
        main.idle()
        activity.findViewById<View>(R.id.homeWidgets).performClick()
        main.idle()
        activity.tap("Above favourites")
        val current = activity.menu()
        current.cancel()
        main.idle()
        assertTrue(activity.menu().labels().any { it.text.toString() == "Home widgets" })
        controller.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        main.idle()
        assertTrue(activity.overlays.none { it.isShowing })
        controller.pause().stop().destroy()
    }

    @Test fun scrollingShortDragsAndCancelledSystemBackDoNotTriggerFallback() {
        var calls = 0
        val gesture = MenuBack(ctx) { calls++ }
        fun send(action: Int, x: Int, y: Int) {
            val event = MotionEvent.obtain(0, 180, action, ctx.px(x).toFloat(), ctx.px(y).toFloat(), 0)
            gesture.dispatch(event) { true }
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 2, 140)
        send(MotionEvent.ACTION_MOVE, 8, 220)
        send(MotionEvent.ACTION_UP, 90, 230)
        send(MotionEvent.ACTION_DOWN, 2, 140)
        send(MotionEvent.ACTION_MOVE, 30, 140)
        send(MotionEvent.ACTION_UP, 22, 140)
        send(MotionEvent.ACTION_DOWN, 2, 140)
        send(MotionEvent.ACTION_MOVE, 90, 140)
        send(MotionEvent.ACTION_CANCEL, 105, 140)
        send(MotionEvent.ACTION_DOWN, 80, 140)
        send(MotionEvent.ACTION_MOVE, 185, 140)
        send(MotionEvent.ACTION_UP, 198, 140)
        assertEquals(0, calls)
    }
}
