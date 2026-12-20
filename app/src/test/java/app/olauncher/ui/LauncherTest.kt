package app.olauncher.ui

import android.content.pm.ActivityInfo
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.ViewModelProvider
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.AppSuggestions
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
import org.robolectric.shadows.ShadowDialog
import android.widget.TextView
import android.widget.EditText
import androidx.recyclerview.widget.RecyclerView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.descendants

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LauncherTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private fun app(label: String, user: UserHandle = Process.myUserHandle()) =
        AppModel.App(label, null, "test.$label", "test.$label.Main", user = user)

    @Test @Config(sdk = [24, 34])
    fun freshHomeShowsOnlyOneAddRowAndNoUnsolicitedDialog() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("GadgetLauncher", activity.getString(R.string.app_name))
        assertNotNull(activity.getDrawable(R.mipmap.ic_launcher))
        assertNotNull(activity.getDrawable(R.mipmap.ic_launcher_round))
        val group = activity.findViewById<android.view.ViewGroup>(R.id.homeAppsLayout)
        val rows = group.descendants.filterIsInstance<TextView>().filter { it.visibility == View.VISIBLE }.toList()
        assertEquals(1, rows.size)
        assertEquals(activity.getString(R.string.add_favourite), rows.single().text.toString())
        assertTrue(activity.overlays.none { it.isShowing })
        assertEquals(55, activity.personal.wallpaperTint)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.quick).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.rail).visibility)
        controller.pause().stop().destroy()
    }

    @Test @Config(qualifiers = "w320dp-h569dp-port-hdpi")
    fun compactMonochromeKeepsFiveMeasuredRowsBesideTheButton() {
        val apps = listOf("Camera", "Phone", "Files", "Messaging", "Calendar").map { app(it) }
        Prefs(ctx).apply {
            hideSetDefaultLauncher = true
            saveFavourites(apps.map { Prefs.Favourite(null, it) })
        }
        Monochrome(ctx).apply()
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        val root = activity.findViewById<android.view.ViewGroup>(R.id.mainLayout)
        root.setPadding(0, 0, 0, ctx.px(16))
        root.measure(View.MeasureSpec.makeMeasureSpec(ctx.px(320), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(ctx.px(569), View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val row = root.findViewById<TextView>(R.id.homeApp5)
        val bounds = android.graphics.Rect(0, 0, row.width, row.height)
        root.offsetDescendantRectToMyCoords(row, bounds)
        assertEquals(View.VISIBLE, row.visibility)
        assertEquals("Calendar", row.text.toString())
        assertEquals(ctx.px(48), row.height)
        assertTrue(bounds.bottom <= root.findViewById<View>(R.id.homeScroll).bottom)
        val button = root.findViewById<View>(R.id.quick)
        val hitArea = android.graphics.Rect(0, 0, button.width, button.height)
        root.offsetDescendantRectToMyCoords(button, hitArea)
        assertTrue(bounds.right < hitArea.left)
        controller.pause().stop().destroy()
    }

    @Test fun upgradingAndMovingKeepsTheProfileAndShortcut() {
        val prefs = Prefs(ctx)
        ctx.getSharedPreferences("app.olauncher", 0).edit()
            .putString("APP_NAME_1", "My mail").putString("APP_USER_1", "UserHandle{10}")
            .putString("APP_PACKAGE_1", "mail").putString("APP_ACTIVITY_CLASS_NAME_1", "mail.Main").commit()
        prefs.saveFavourite(2, AppModel.PinnedShortcut("Call", null, "phone", "person:1", user = Process.myUserHandle()))
        prefs.moveFavourite(1, 2)
        assertEquals("My mail", prefs.getAppName(2))
        assertEquals("UserHandle{10}", prefs.getAppUser(2))
        assertEquals("mail.Main", prefs.getAppActivityClassName(2))
        assertEquals("person:1", prefs.getShortcutId(1))
        assertTrue(prefs.getIsShortcut(1))
        prefs.saveFavourite(1, app("Camera"))
        assertFalse(prefs.getIsShortcut(1))
        assertTrue(prefs.getShortcutId(1).isEmpty())
        prefs.moveFavourite(1, null)
        assertTrue(prefs.getAppPackage(1).isEmpty())
    }

    @Test fun folderSlotsSurviveReorderingAndNeverMasqueradeAsAnAndroidPackage() {
        val prefs = Prefs(ctx)
        val folder = AppModel.Folder("a42", "Studio")
        prefs.saveFavourite(1, folder)
        prefs.saveFavourite(2, app("Notes"))
        assertTrue(prefs.hasFavourite(1))
        assertEquals("", prefs.getAppPackage(1))
        assertEquals("a42", prefs.folderId(1))
        prefs.moveFavourite(1, 2)
        assertNull(prefs.folderId(1))
        assertEquals("test.Notes", prefs.getAppPackage(1))
        prefs.updateFolderSlots("a42", "Media")
        assertEquals("Media", prefs.getAppName(2))
        prefs.saveFavourites(listOf(Prefs.Favourite(2, folder), Prefs.Favourite(1, null)))
        assertEquals("a42", prefs.folderId(1))
        assertEquals("Media", prefs.getAppName(1))
        prefs.updateFolderSlots("a42", null)
        assertFalse(prefs.hasFavourite(1))
        assertEquals("test.Notes", prefs.getAppPackage(2))
        prefs.saveFavourite(1, folder)
        prefs.saveFavourite(1, app("Camera"))
        assertNull(prefs.folderId(1))
        assertTrue(prefs.hasFavourite(1))
    }

    @Test fun pressingHomeClosesNestedEditorsWithoutSavingHalfFinishedFolders() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        activity.findViewById<View>(R.id.quick).performLongClick()
        fun click(label: String) {
            main.idle()
            val view = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
            view.descendants.filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()
            main.idle()
        }
        main.idle()
        activity.findViewById<View>(R.id.editFavourites).performClick()
        main.idle()
        val editor = ShadowDialog.getLatestDialog()
        click(activity.getString(R.string.new_folder))
        val prompt = ShadowDialog.getLatestDialog() as AlertDialog
        val decor = prompt.window!!.decorView as android.view.ViewGroup
        decor.descendants.filterIsInstance<EditText>().first().setText("Studio")
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        main.idle()
        click(activity.getString(R.string.finish_choosing))
        assertTrue(editor.isShowing)
        assertTrue(activity.overlays.any { it === editor })
        controller.newIntent(android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_HOME))
        main.idle()
        assertFalse(editor.isShowing)
        assertTrue(activity.overlays.none { it.isShowing })
        assertTrue(ctx.personal.getStringSet("folderIds", emptySet()).orEmpty().isEmpty())
        assertFalse(Prefs(ctx).hasFavourite(1))
        controller.pause().stop().destroy()
    }

    @Test fun droppingAProfileRemovesItsLabelsWithoutOpeningThePersonalCopy() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        shadowOf(Looper.getMainLooper()).idle()
        val personal = app("Mail")
        val work = app("Mail", UserHandle.getUserHandleForUid(1_010_000))
        val other = app("Mail", UserHandle.getUserHandleForUid(1_110_000))
        val prefs = Prefs(activity)
        prefs.saveFavourite(1, work)
        model.visibleApps.value = listOf(personal, work, other)
        model.hiddenApps.value = listOf(work)
        val row = activity.findViewById<TextView>(R.id.homeApp1)
        assertEquals(work.choiceLabel(), row.text.toString())
        model.dropProfile(work.user)
        assertEquals(listOf(personal, other), model.visibleApps.value)
        assertTrue(model.hiddenApps.value.orEmpty().isEmpty())
        assertEquals(activity.getString(R.string.unavailable_favourite), row.text.toString())
        assertNull(row.compoundDrawablesRelative[0])
        assertEquals(work.user.toString(), prefs.getAppUser(1))
        model.dropProfile(null)
        assertEquals(listOf(personal), model.visibleApps.value)
        controller.pause().stop().destroy()
    }

    @Test fun androidReusingAUserHandleCannotRestoreAnotherProfilesApps() {
        val prefs = Prefs(ctx)
        val owner = Process.myUserHandle()
        val handle = UserHandle.getUserHandleForUid(1_010_000)
        assertEquals(owner.toString(), prefs.profileKey(owner, 0))
        assertNull(prefs.profileKey(handle, -1))
        val first = requireNotNull(prefs.profileKey(handle, 17))
        assertEquals(handle.toString(), first)
        val old = app("Mail", handle).copy(profileKey = first)
        prefs.saveFavourite(1, old)
        prefs.setAppRenameLabel("label|$first|${old.appPackage}", "Old label")
        val reopened = Prefs(ctx)
        val second = requireNotNull(reopened.profileKey(handle, 25))
        assertNotEquals(first, second)
        assertEquals(second, Prefs(ctx).profileKey(handle, 25))
        val new = old.copy(profileKey = second)
        assertNotEquals(old.ref, new.ref)
        val pin = AppModel.PinnedShortcut("Mail", null, old.appPackage, "inbox", user = handle)
        assertNotEquals(pin.identity, pin.copy(profileKey = second).identity)
        assertEquals("", reopened.activityLabel(old.appPackage, second))
        assertEquals("Old label", reopened.activityLabel(old.appPackage, first))
        val visible = listOf(new, app("Mail"))
        fun saved() = visible.resolve(reopened.getAppPackage(1), reopened.getAppUser(1),
            reopened.getAppActivityClassName(1), null)
        assertNull(saved())
        reopened.saveFavourite(1, new)
        assertEquals(new, saved())
    }

    @Test fun suggestionsAreOptInAndNeverDisplacePinnedOrInaccessibleApps() {
        val choices = AppSuggestions(ctx)
        val a = app("Mail")
        val b = app("Camera")
        val c = app("Clock")
        val work = app("Mail", UserHandle.getUserHandleForUid(1_010_000))
        val apps = listOf(a, b, c, work)
        fun displayed(day: Long = 10, occupied: Set<String> = emptySet(), free: Int = 3) =
            choices.ranked(apps, occupied, free, day)
        repeat(4) { apps.forEach { choices.opened(it, 9) } }
        assertTrue(displayed().isEmpty())
        choices.choose(setOf(a.ref, b.ref, work.ref))
        apps.forEach { choices.opened(it, 9) }
        assertTrue(displayed().isEmpty())
        apps.forEach { choices.opened(it, 10) }
        assertEquals(listOf(a, b), displayed())
        choices.opened(b, 10)
        assertEquals(listOf(b, a), displayed())
        assertEquals(listOf(b), displayed(free = 1))
        assertTrue(displayed(free = 0).isEmpty())
        assertEquals(listOf(a), displayed(occupied = setOf(b.ref)))
        assertTrue(choices.ranked(listOf(c, work), emptySet(), 3, 10).isEmpty())
        choices.opened(a, 17)
        assertEquals(listOf(a, b), displayed(day = 17))
        assertTrue(displayed(day = 32).isEmpty())
        choices.forget(a.appPackage, work.user)
        assertTrue(a.ref in choices.selected)
        choices.forget(a.appPackage, a.user)
        assertFalse(a.ref in choices.selected)
        choices.choose(setOf(a.ref, b.ref))
        assertEquals(listOf(b), displayed(day = 17))
        choices.choose(emptySet())
        assertTrue(ctx.getSharedPreferences("suggestions", 0).all.isEmpty())
    }

    @Test fun holdingASuggestionCanStopItWithoutTouchingFavourites() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val mail = app("Mail")
        val fixed = app("Clock")
        val prefs = Prefs(activity)
        prefs.saveFavourite(1, fixed)
        model.suggestions.choose(setOf(mail.ref))
        repeat(2) { model.suggestions.opened(mail) }
        model.visibleApps.value = listOf(fixed, mail)
        val group = activity.findViewById<android.view.ViewGroup>(R.id.suggestions)
        assertEquals(View.VISIBLE, group.visibility)
        val row = group.descendants.filterIsInstance<TextView>().single { it.text == mail.appLabel }
        row.performLongClick()
        main.idle()
        val sheet = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
        sheet.descendants.filterIsInstance<TextView>().single { it.text == "Stop suggesting" }.performClick()
        assertTrue(model.suggestions.selected.isEmpty())
        assertEquals(View.GONE, group.visibility)
        assertEquals(fixed.appPackage, prefs.getAppPackage(1))
        controller.pause().stop().destroy()
    }

    @Test fun changingReminderDurationRebuildsTheSheetAndShowsTheNewValue() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        controller.get().findViewById<View>(R.id.quick).performLongClick()
        fun row(label: String): TextView {
            main.idle()
            val view = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
            return view.descendants.filterIsInstance<TextView>().first { it.text.startsWith(label) }
        }
        main.idle()
        controller.get().findViewById<View>(R.id.timeReminders).performClick()
        row("Remind after").performClick()
        main.idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.listView.performItemClick(null, 0, 0L)
        assertTrue(row("Remind after").text.endsWith("5 min"))
        assertEquals(5, ctx.personal.getInt("reminderMinutes", 0))
        ShadowDialog.getLatestDialog().dismiss()
        controller.pause().stop().destroy()
    }

    @Test fun homeDrawerDragAndBackKeepTheSameGestureTarget() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            activity.packageManager.getActivityInfo(activity.componentName, 0).screenOrientation)
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        shadowOf(Looper.getMainLooper()).idle()
        model.visibleApps.value = ('A'..'Z').map { app("$it calculator") }
        val rail = activity.findViewById<AlphabetRail>(R.id.rail)
        rail.layout(0, 0, 400, 700)
        val drawer = activity.findViewById<View>(R.id.liveDrawer)
        assertEquals(View.GONE, drawer.visibility)
        fun drag(action: Int, y: Float) {
            // Completing a slide causes a fresh layout of the entire window.
            val e = MotionEvent.obtain(0, 100L, action, rail.width - 20f, y * rail.height / 700f, 0)
            assertTrue(rail.onTouchEvent(e))
            e.recycle()
        }
        drag(MotionEvent.ACTION_DOWN, 300f)
        drag(MotionEvent.ACTION_MOVE, 438f)
        assertEquals(View.VISIBLE, drawer.visibility)
        drag(MotionEvent.ACTION_MOVE, 513f)
        drag(MotionEvent.ACTION_UP, 513f)
        assertEquals(View.VISIBLE, drawer.visibility)
        activity.onBackPressedDispatcher.onBackPressed()
        assertEquals(View.VISIBLE, drawer.visibility)
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        assertEquals(View.GONE, drawer.visibility)
        drag(MotionEvent.ACTION_DOWN, 202f)
        drag(MotionEvent.ACTION_MOVE, 302f)
        drag(MotionEvent.ACTION_CANCEL, 307f)
        assertEquals(View.GONE, drawer.visibility)
        repeat(5) {
            drag(MotionEvent.ACTION_DOWN, 542f)
            drag(MotionEvent.ACTION_MOVE, 175f)
            drag(MotionEvent.ACTION_UP, 180f)
            assertEquals(View.VISIBLE, drawer.visibility)
            drag(MotionEvent.ACTION_DOWN, 380f)
            drag(MotionEvent.ACTION_MOVE, 12f)
            drag(MotionEvent.ACTION_UP, 12f)
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            assertEquals(View.GONE, drawer.visibility)
        }
        controller.pause().stop().destroy()
    }

    @Test fun railIgnoresCancelledTapsAndHandlesDoubleTapAndALiveChange() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val rail = controller.get().findViewById<AlphabetRail>(R.id.rail)
        rail.layout(0, 0, 400, 700)
        val jumps = mutableListOf<String>()
        var locks = 0
        rail.doubleTap = { locks++ }
        rail.letters = listOf(HOME_MARK, "C", "E", "F")
        rail.jump = { s, released -> if (released) jumps += s }
        fun touch(action: Int, y: Float) {
            val event = MotionEvent.obtain(0L, 500L, action, 380f, y, 0)
            assertTrue(rail.onTouchEvent(event))
            event.recycle()
        }
        repeat(2) {
            touch(MotionEvent.ACTION_DOWN, 348f)
            touch(MotionEvent.ACTION_UP, 348f)
        }
        assertEquals(1, locks)
        assertTrue(jumps.isEmpty())
        touch(MotionEvent.ACTION_DOWN, 340f)
        touch(MotionEvent.ACTION_CANCEL, 340f)
        assertTrue(jumps.isEmpty())
        touch(MotionEvent.ACTION_DOWN, 340f)
        touch(MotionEvent.ACTION_MOVE, 475f)
        rail.letters = listOf(HOME_MARK, "C", "D", "E", "F")
        touch(MotionEvent.ACTION_UP, 535f)
        assertEquals(listOf("F"), jumps)
        controller.pause().stop().destroy()
    }

    private fun View.invokeAction(label: Int) {
        val text = context.getString(label)
        val action = createAccessibilityNodeInfo().actionList.single { it.label?.toString() == text }
        assertTrue(performAccessibilityAction(action.id, null))
    }

    @Test fun panelAndButtonOfferTheSecondaryActionsWithoutAGesture() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        shadowOf(Looper.getMainLooper()).idle()
        val actions = mutableListOf<PanelAction>()
        val panel = DayPanel(activity, WEATHER_PANEL, -1) { actions.add(it) }
        panel.invokeAction(R.string.panel_weather)
        panel.invokeAction(R.string.panel_clock)
        panel.invokeAction(R.string.panel_date)
        panel.invokeAction(R.string.panel_battery)
        panel.invokeAction(R.string.search_apps)
        assertEquals(listOf(PanelAction.WEATHER, PanelAction.CLOCK, PanelAction.DATE,
            PanelAction.BATTERY, PanelAction.SEARCH), actions)
        activity.findViewById<View>(R.id.quick).invokeAction(R.string.secondary_action)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.liveDrawer).visibility)
        controller.pause().stop().destroy()
    }

    @Test fun accessibleReorderingUsesTheSameStagedOrderAsDragging() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val activity = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val model = ViewModelProvider(activity)[MainViewModel::class.java]
        val prefs = Prefs(activity)
        val first = app("Mail")
        val second = app("Books")
        prefs.saveFavourite(1, first)
        prefs.saveFavourite(2, second)
        model.visibleApps.value = listOf(first, second)
        val nav = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val home = nav.childFragmentManager.fragments.filterIsInstance<HomeFragment>().single()
        FavouriteEditor(home) {}.show()
        main.idle()
        val root = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
        val list = root.descendants.filterIsInstance<RecyclerView>().single()
        list.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 400, 600)
        val firstRow = list.getChildAt(0) as android.view.ViewGroup
        firstRow.descendants.single { it.contentDescription == activity.getString(R.string.reorder_favourites) }
            .invokeAction(R.string.favourite_move_down)
        assertEquals(first.appPackage, prefs.getAppPackage(1))
        root.descendants.filterIsInstance<TextView>().single { it.text == activity.getString(R.string.finish_choosing) }.performClick()
        assertEquals(second.appPackage, prefs.getAppPackage(1))
        assertEquals(first.appPackage, prefs.getAppPackage(2))
        controller.pause().stop().destroy()
    }

    @Test fun selectionFollowsTheFilteredAppAndCommitsOnlyOnDone() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        val nav = controller.get().supportFragmentManager.findFragmentById(R.id.nav_host_fragment)!!
        val home = nav.childFragmentManager.fragments.filterIsInstance<HomeFragment>().single()
        val choices = listOf(app("Camera"), app("Mail"), app("Photos"))
        var selected = setOf("hidden", choices[0].ref)
        fun pickMail() {
            home.chooseApps("Pick an app", choices, selected) { selected = it }
            main.idle()
            val root = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
            root.descendants.filterIsInstance<EditText>().first().setText("mail")
            main.idle()
            val list = root.descendants.filterIsInstance<RecyclerView>().first()
            assertEquals(1, list.adapter!!.itemCount)
            list.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
            list.layout(0, 0, 480, 600)
            list.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
        }
        pickMail()
        ShadowDialog.getLatestDialog().cancel()
        main.idle()
        assertEquals(setOf("hidden", choices[0].ref), selected)
        pickMail()
        val root = ShadowDialog.getLatestDialog().window!!.decorView as android.view.ViewGroup
        root.descendants.filterIsInstance<TextView>().first { it.text == "Done" }.performClick()
        assertEquals(setOf("hidden", choices[0].ref, choices[1].ref), selected)
        controller.pause().stop().destroy()
    }
}
