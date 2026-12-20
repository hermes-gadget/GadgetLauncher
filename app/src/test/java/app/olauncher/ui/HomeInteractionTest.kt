package app.olauncher.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.data.Constants.DateTime
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeInteractionTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private fun app(name: String) = AppModel.App(name, null, "test.$name", "test.$name.Main",
        user = Process.myUserHandle())

    private fun measure(view: View, width: Int, height: Int) {
        view.measure(View.MeasureSpec.makeMeasureSpec(ctx.px(width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ctx.px(height), View.MeasureSpec.EXACTLY))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun swipe(surface: HomeSurface, start: Int, end: Int) {
        fun touch(action: Int, x: Int) {
            val event = MotionEvent.obtain(0, 100, action, ctx.px(x).toFloat(), ctx.px(310).toFloat(), 0)
            surface.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, start)
        touch(MotionEvent.ACTION_MOVE, (start + end) / 2)
        touch(MotionEvent.ACTION_UP, end)
    }

    @Test @Config(sdk = [24, 34])
    fun homeAndSettingsBothOpenAndroidsHomePicker() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        // Robolectric has no other Home app installed. Simulate opening from the stock launcher.
        ViewModelProvider(activity)[MainViewModel::class.java].isOlauncherDefault.value = false
        val button = activity.findViewById<View>(R.id.setDefaultLauncher)
        assertTrue(button.isVisible)
        button.performClick()
        assertEquals(Settings.ACTION_HOME_SETTINGS, shadowOf(activity).nextStartedActivity.action)
        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idle()
        activity.findViewById<View>(R.id.setLauncher).performClick()
        assertEquals(Settings.ACTION_HOME_SETTINGS, shadowOf(activity).nextStartedActivity.action)
        activity.findViewById<View>(R.id.dimSearch).performClick()
        assertTrue(ctx.personal.getBoolean("dimSearch", false))
        activity.onBackPressedDispatcher.onBackPressed()
        main.idle()
        activity.findViewById<View>(R.id.quick).performClick()
        val drawer = activity.findViewById<ViewGroup>(R.id.liveDrawer).getChildAt(0)
        assertTrue((drawer.background as ColorDrawable).alpha > 0)
        controller.pause().stop().destroy()
    }

    @Test fun defaultsAreLightTextOnlyAndCustomColourSurvivesThemeExport() {
        val prefs = ctx.personal
        val fresh = Theme.capture(prefs, "GadgetLauncher")
        assertEquals(IconStyle.NONE, fresh.icons)
        assertEquals("sans-serif-light", fresh.font)
        assertEquals(Palette.CHALK, fresh.palette)
        assertEquals(fresh, Theme.builtIns.first())
        val row = TextView(ctx)
        row.styleRow(app("Music"), 32)
        assertNull(row.compoundDrawablesRelative[0])
        val colour = parseAccent(" #d34ef2 ")
        assertEquals("#D34EF2", requireNotNull(colour).hexColour())
        listOf("#FF", "#00FFFFFF", "invalid", "+12345", "FFFFFZ").forEach { assertNull(parseAccent(it)) }
        prefs.edit { putInt("customAccent", colour); putString("iconStyle", IconStyle.ORIGINAL.name) }
        val custom = Theme.capture(prefs, "Custom")
        assertEquals(IconStyle.ORIGINAL, custom.icons)
        assertEquals(custom, Theme.decode(custom.encode()))
        for (rgb in listOf(Color.BLACK, Color.WHITE, colour)) {
            assertTrue(ColorUtils.calculateContrast(rgb.readableAccent(true), 0xff222327.toInt()) >= 4.5)
            assertTrue(ColorUtils.calculateContrast(rgb.readableAccent(false), 0xfffafafa.toInt()) >= 4.5)
        }
        fresh.applyTo(prefs)
        assertNull(prefs.customAccent)
    }

    @Test fun firstOpenPickerRefreshesInPlaceWhenAppsArrive() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        val saved = app("Calendar")
        Prefs(ctx).saveFavourite(1, saved)
        model.visibleApps.value = emptyList()
        val nav = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val home = nav.childFragmentManager.fragments.filterIsInstance<HomeFragment>().single()
        FavouriteEditor(home) {}.show()
        main.idle()
        val dialog = ShadowDialog.getLatestDialog()
        val panel = dialog.window!!.decorView as ViewGroup
        val search = panel.descendants.filterIsInstance<android.widget.EditText>().single()
        val list = panel.descendants.filterIsInstance<RecyclerView>().single()
        search.setText("map")
        assertEquals(0, list.adapter!!.itemCount)
        model.visibleApps.value = listOf(saved, app("Maps"), app("Phone"))
        assertEquals("map", search.text.toString())
        assertEquals(1, list.adapter!!.itemCount)
        assertFalse(panel.descendants.filterIsInstance<TextView>().any {
            it.isVisible && it.text == ctx.getString(R.string.no_matching_apps)
        })
        search.text.clear()
        assertEquals(3, list.adapter!!.itemCount)
        dialog.dismiss()
        controller.pause().stop().destroy()
    }

    @Test fun swipingFromTheRightKeepsSearchFocused() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val surface = activity.findViewById<HomeSurface>(R.id.mainLayout)
        measure(surface, 390, 820)
        val rail = surface.findViewById<AlphabetRail>(R.id.rail)
        activity.findViewById<View>(R.id.quick).performClick()
        main.idle()
        measure(surface, 390, 820)
        val drawer = activity.findViewById<ViewGroup>(R.id.liveDrawer)
        val field = drawer.findViewById<android.widget.EditText>(R.id.search_src_text)
        assertTrue(field.hasFocus())
        swipe(surface, 389, 223)
        assertTrue(drawer.isVisible)
        assertTrue(field.hasFocus())
        assertFalse(rail.isVisible)
        controller.pause().stop().destroy()
    }

    @Test fun allEightRemainReachableWithAnExplicitClockAndAStack() {
        // Also exercise a user who explicitly keeps the separate clock.
        Prefs(ctx).dateTimeVisibility = DateTime.ON
        val apps = ('A'..'H').map { app(it.toString()) }
        Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            saveFavourites(apps.map { Prefs.Favourite(null, it) })
        }
        ctx.addDayPanels()
        Placement(height = 400, space = 40).save(ctx, HOME_STACK)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        model.visibleApps.value = apps
        val root = activity.findViewById<ViewGroup>(R.id.homeContent)
        val viewport = root.findViewById<HomeViewport>(R.id.homeScroll)
        val box = root.findViewById<ViewGroup>(R.id.glance)
        val preferredClockSize = root.findViewById<TextView>(R.id.clock).textSize
        for (height in listOf(860, 720, 680, 940)) {
            measure(root, 380, height)
            assertTrue(root.findViewById<View>(R.id.dateTimeLayout).isVisible)
            val last = root.findViewById<View>(R.id.homeApp8)
            assertTrue(last.isVisible)
            assertTrue(last.height >= ctx.px(48))
            assertEquals(preferredClockSize, root.findViewById<TextView>(R.id.clock).textSize, 0f)
            if (height >= 720) assertFalse(viewport.canScrollVertically(1))
            // A user can opt into a layout taller than the screen. Leave every
            // app in the list and let the last one scroll fully into view.
            viewport.scrollTo(0, viewport.getChildAt(0).height)
            val bounds = android.graphics.Rect(0, 0, last.width, last.height)
            viewport.offsetDescendantRectToMyCoords(last, bounds)
            assertTrue(bounds.bottom - viewport.scrollY <= viewport.height)
            viewport.scrollTo(0, 0)
            assertTrue(box.height >= ctx.px(72))
            assertEquals(400, Placement.read(ctx, HOME_STACK).height)
        }
        activity.widgets.clear(HOME_STACK)
        activity.widgets.refresh()
        model.refreshHome(true)
        measure(root, 380, 780)
        assertTrue(root.findViewById<View>(R.id.homeApp8).isVisible)
        assertEquals("H", Prefs(ctx).getAppName(8))
        assertFalse(viewport.canScrollVertically(1))
        controller.pause().stop().destroy()
    }

    @Test fun automaticClockAvoidsDuplicatesOnlyForHomeStacks() {
        val prefs = Prefs(ctx)
        assertEquals(DateTime.ON, ctx.effectiveDateTime(prefs))
        ctx.saveStack("button:tap", listOf(DAY_PANEL), DAY_PANEL)
        assertEquals(DateTime.ON, ctx.effectiveDateTime(prefs))
        ctx.saveStack(BOTTOM_STACK, listOf(WEATHER_PANEL), WEATHER_PANEL)
        assertEquals(DateTime.OFF, ctx.effectiveDateTime(prefs))
        prefs.dateTimeVisibility = DateTime.TIME_ONLY
        assertEquals(DateTime.TIME_ONLY, ctx.effectiveDateTime(prefs))
        ctx.saveStack(BOTTOM_STACK, emptyList(), -1)
        assertEquals(DateTime.TIME_ONLY, ctx.effectiveDateTime(prefs))
        prefs.dateTimeVisibility = DateTime.AUTO
        assertEquals(DateTime.ON, ctx.effectiveDateTime(prefs))
    }

    @Test fun oldRowCountCannotHideFavouritesOnAShortPhoneWithAWidget() {
        val apps = ('A'..'H').map { app(it.toString()) }
        val prefs = Prefs(ctx)
        prefs.hideSetDefaultLauncher = true
        ctx.getSharedPreferences("app.olauncher", 0).edit { putInt("HOME_APPS_NUM", 5) }
        prefs.saveFavourites(apps.map { Prefs.Favourite(null, it) })
        ctx.addDayPanels()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        model.visibleApps.value = apps
        val root = activity.findViewById<ViewGroup>(R.id.homeContent)
        measure(root, 360, 640)
        assertFalse(root.findViewById<View>(R.id.dateTimeLayout).isVisible)
        assertTrue(root.findViewById<View>(R.id.homeApp8).isVisible)
        assertFalse(root.findViewById<HomeViewport>(R.id.homeScroll).canScrollVertically(1))

        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idle()
        val settings = activity.findViewById<ViewGroup>(android.R.id.content)
        assertTrue(settings.descendants.filterIsInstance<TextView>().none {
            it.text == activity.getString(R.string.apps_on_home_screen)
        })
        activity.onBackPressedDispatcher.onBackPressed()
        main.idle()
        assertTrue(activity.findViewById<View>(R.id.homeApp8).isVisible)
        assertEquals("H", prefs.getAppName(8))
        controller.pause().stop().destroy()
    }

    @Test fun editorAllowsTwelveWithALowerWidgetAndRejectsAThirteenth() {
        val apps = ('A'..'M').map { app(it.toString()) }
        val prefs = Prefs(ctx)
        prefs.saveFavourites(apps.take(6).map { Prefs.Favourite(null, it) })
        ctx.saveStack(BOTTOM_STACK, listOf(WEATHER_PANEL), WEATHER_PANEL)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        val nav = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val home = nav.childFragmentManager.fragments.filterIsInstance<HomeFragment>().single()
        FavouriteEditor(home) { home.refreshHomeLayout() }.show()
        main.idle()
        val sheet = ShadowDialog.getLatestDialog().window!!.decorView as ViewGroup
        val list = sheet.descendants.filterIsInstance<RecyclerView>().single()
        for (name in 'G'..'M') {
            list.scrollToPosition(name - 'A')
            measure(list, 360, 580)
            val label = list.descendants.filterIsInstance<TextView>().single { it.text.toString() == name.toString() }
            (label.parent as View).performClick()
            main.idle()
        }
        assertTrue(sheet.descendants.filterIsInstance<TextView>().any { it.text.startsWith("12 of 12") })
        assertFalse(prefs.hasFavourite(7))
        sheet.descendants.filterIsInstance<TextView>().single { it.text == activity.getString(R.string.finish_choosing) }.performClick()
        main.idle()
        assertEquals(apps.take(12).map { it.appLabel }, (1..12).map(prefs::getAppName))
        assertFalse(prefs.hasFavourite(13))
        val rows = activity.findViewById<ViewGroup>(R.id.homeAppsLayout)
        assertEquals(apps.take(12).map { it.appLabel },
            rows.descendants.filterIsInstance<TextView>().filter { it.isVisible }.map { it.text.toString() }.toList())
        assertTrue(activity.findViewById<ViewGroup>(R.id.glanceBottom).childCount > 0)
        controller.pause().stop().destroy()
    }

    @Test fun oneNotificationPreviewDoesNotCauseAnUnnecessaryExtraSwipe() {
        val apps = ('A'..'L').map { app(it.toString()) }
        Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            dateTimeVisibility = DateTime.OFF
            saveFavourites(apps.map { Prefs.Favourite(null, it) })
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        val viewport = activity.findViewById<HomeViewport>(R.id.homeScroll)
        val preview = viewport.findViewById<TextView>(R.id.homeApp1).apply {
            maxLines = 2
            text = "A\nNew message"
        }
        measure(viewport, 360, 500)
        val preferred = viewport.getChildAt(0).height
        val previewHeight = preview.height
        // Eleven single-line rows can save 6dp each. Keep both preview lines intact.
        val available = preferred - ctx.px(60)
        viewport.measure(View.MeasureSpec.makeMeasureSpec(ctx.px(360), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.EXACTLY))
        viewport.layout(0, 0, viewport.measuredWidth, available)
        assertEquals(2, preview.lineCount)
        assertEquals(previewHeight, preview.height)
        assertFalse(viewport.canScrollVertically(1))
        controller.pause().stop().destroy()
    }

    @Test fun overflowKeepsPreferredWidgetHeightAndSpacingUntilTheListFitsAgain() {
        val apps = ('A'..'L').map { app(it.toString()) }
        val prefs = Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            dateTimeVisibility = DateTime.ON
            homeBottomAlignment = true
            saveFavourites(apps.map { Prefs.Favourite(null, it) })
        }
        ctx.personal.edit { putInt("spacing", 64) }
        ctx.addDayPanels()
        Placement(height = 202, space = 18).save(ctx, HOME_STACK)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        model.visibleApps.value = apps
        val root = activity.findViewById<ViewGroup>(R.id.homeContent)
        val viewport = root.findViewById<HomeViewport>(R.id.homeScroll)
        val frame = root.findViewById<ViewGroup>(R.id.glance).getChildAt(0)
        val last = root.findViewById<TextView>(R.id.homeApp12)
        measure(root, 360, 700)
        assertTrue(viewport.canScrollVertically(1))
        assertEquals(ctx.px(202), frame.height)
        assertEquals(ctx.px(64), last.height)
        viewport.scrollTo(0, viewport.getChildAt(0).height)
        val bounds = android.graphics.Rect(0, 0, last.width, last.height)
        viewport.offsetDescendantRectToMyCoords(last, bounds)
        assertTrue(bounds.bottom - viewport.scrollY <= viewport.height)
        assertEquals("L", last.text.toString())
        prefs.saveFavourites(apps.take(3).map { Prefs.Favourite(null, it) })
        model.refreshHome(true)
        measure(root, 360, 700)
        assertFalse(last.isVisible)
        assertEquals(0, viewport.scrollY)
        assertFalse(viewport.canScrollVertically(1))
        controller.pause().stop().destroy()
    }

    @Test fun appPickersSaveToTheirOwnSettingsWithoutLeavingThePage() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        activity.findViewById<View>(R.id.homeSettings).performClick()
        main.idle()
        val screen = activity.findViewById<View>(R.id.scrollView)
        val music = app("Music")
        val games = app("Games")
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = listOf(music, games)
        fun choose(id: Int, app: AppModel.App) {
            screen.findViewById<View>(id).performClick()
            main.idle()
            val sheet = activity.overlays.single { it.isShowing }.window!!.decorView as ViewGroup
            val list = sheet.descendants.filterIsInstance<RecyclerView>().single()
            measure(list, 360, 700)
            val label = list.descendants.filterIsInstance<TextView>().single { it.text.toString() == app.appLabel }
            (label.parent as View).performClick()
            main.idle()
            sheet.descendants.filterIsInstance<TextView>().single {
                it.text == activity.getString(R.string.finish_choosing)
            }.performClick()
            main.idle()
            assertTrue(activity.overlays.none { it.isShowing })
            assertSame(screen, activity.findViewById<View>(R.id.scrollView))
        }
        choose(R.id.audioApps, music)
        choose(R.id.pauseApps, games)
        choose(R.id.editFavourites, music)
        assertEquals(setOf(music.ref), ctx.personal.audioApps)
        assertEquals(setOf("${games.profileKey}|${games.appPackage}"), ctx.personal.getStringSet("pause", null))
        assertEquals("Music", Prefs(ctx).getAppName(1))
        activity.onBackPressedDispatcher.onBackPressed()
        main.idle()
        assertEquals("Music", activity.findViewById<TextView>(R.id.homeApp1).text.toString())
        controller.pause().stop().destroy()
    }

    @Test fun smallPhoneFitsSixWithBuiltInClockAndLargeStack() {
        val apps = ('A'..'F').map { app(it.toString()) }
        Prefs(ctx).saveFavourites(apps.map { Prefs.Favourite(null, it) })
        ctx.addDayPanels()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        model.visibleApps.value = apps
        model.isOlauncherDefault.value = false
        val root = activity.findViewById<ViewGroup>(R.id.homeContent)
        measure(root, 360, 640)
        assertFalse(root.findViewById<View>(R.id.dateTimeLayout).isVisible)
        assertTrue(root.findViewById<View>(R.id.homeApp6).isVisible)
        assertFalse(root.findViewById<HomeViewport>(R.id.homeScroll).canScrollVertically(1))
        controller.pause().stop().destroy()
    }

    @Test fun onlyLeftBackInDrawerAndNoRepositionWhenReleasingM() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = ('A'..'Z').map { app("$it mail") }
        val surface = activity.findViewById<HomeSurface>(R.id.mainLayout)
        measure(surface, 390, 820)
        assertEquals(2, surface.systemGestureExclusionRects.size)
        val rail = activity.findViewById<AlphabetRail>(R.id.rail)
        rail.jump("M", false)
        measure(surface, 390, 820)
        val drawer = activity.findViewById<ViewGroup>(R.id.liveDrawer)
        assertTrue(drawer.getChildAt(0).background == null)
        assertEquals(surface.width, surface.systemGestureExclusionRects.single().right)
        val list = drawer.findViewById<RecyclerView>(R.id.recyclerView)
        fun top() = requireNotNull(list.findViewHolderForAdapterPosition(12)).itemView.top
        val during = top()
        // The very first frame must already show the section. A second layout
        // would mask positioning deferred until a finger is lifted.
        assertEquals(list.height / 5, during)
        rail.jump("M", true)
        list.requestLayout()
        measure(surface, 390, 820)
        assertEquals(during, top())
        // Rapid changes before the next frame should use the last requested
        // section. At the bottom it must keep the clamped position on release.
        rail.jump("P", false)
        rail.jump("Z", false)
        measure(surface, 390, 820)
        fun lastTop() = requireNotNull(list.findViewHolderForAdapterPosition(25)).itemView.top
        val last = lastTop()
        assertTrue(last > during)
        rail.jump("Z", true)
        list.requestLayout()
        measure(surface, 390, 820)
        assertEquals(last, lastTop())
        // No system gesture recogniser (e.g. three-button navigation). The parent
        // intercepts a left-edge swipe after slop and receives the rest of it.
        swipe(surface, 3, 108)
        assertTrue(drawer.isVisible)
        main.idleFor(300, TimeUnit.MILLISECONDS)
        assertEquals(2, surface.systemGestureExclusionRects.size)
        assertFalse(drawer.isVisible)
        controller.pause().stop().destroy()
    }
}
