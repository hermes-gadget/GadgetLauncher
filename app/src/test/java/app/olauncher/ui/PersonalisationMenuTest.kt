package app.olauncher.ui

import android.content.Intent
import android.os.Looper
import android.os.Process
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-port")
class PersonalisationMenuTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val prefs get() = Prefs(ctx)
    private val main get() = shadowOf(Looper.getMainLooper())
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()
    private val dialog get() = activity.overlays.single { it.isShowing }
    private val fields get() = (dialog.window!!.decorView as ViewGroup).descendants.filterIsInstance<TextView>()
    private val apps = listOf("Camera", "Music", "Wallet").map {
        AppModel.App(it, null, "test.$it", "test.$it.Main", user = Process.myUserHandle())
    }

    @Before fun setUp() {
        prefs.hideSetDefaultLauncher = true
        prefs.saveFavourite(1, apps.first())
        prefs.saveFavourite(2, apps[1])
        controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        main.idle()
        ViewModelProvider(activity)[MainViewModel::class.java].visibleApps.value = apps
        settle()
    }

    @After fun tearDown() { controller.pause().stop().destroy() }

    private fun settle() = main.idleFor(330, TimeUnit.MILLISECONDS)

    private fun tap(id: Int) {
        assertTrue(activity.findViewById<View>(id).performClick())
        settle()
    }

    private fun tap(label: String) {
        val row = fields.first { it.isClickable && it.text.toString().substringBefore('\n') == label }
        assertTrue(row.performClick())
        settle()
    }

    private fun submit(text: String) {
        fields.filterIsInstance<EditText>().single().setText(text)
        (dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        settle()
    }

    @Test fun settingsCreatesAnEmptyProfileAndSwitchesBackViaTheWholeRow() {
        tap(R.id.homeSettings)
        val value = activity.findViewById<TextView>(R.id.homeProfiles)
        assertEquals("Home", value.text.toString())
        (value.parent as View).performClick()
        settle()
        tap("New profile")
        submit("Work")
        tap("Start empty")
        assertFalse(prefs.hasFavourite(1))
        assertEquals("Work", value.text.toString())
        prefs.saveFavourite(1, apps.last())
        tap(R.id.homeProfiles)
        tap("Home")
        assertEquals("Camera", prefs.getAppName(1))
        assertEquals("Home", value.text.toString())
        tap(R.id.homeProfiles)
        tap("Work")
        assertEquals("Wallet", prefs.getAppName(1))
    }

    @Test fun ownPhraseCanBeCreatedRenamedAndRemoved() {
        tap(R.id.homeSettings)
        tap(R.id.searchCommands)
        tap("Add command")
        submit("!web")
        assertTrue(fields.filterIsInstance<EditText>().single().error != null)
        submit("  WiFi ")
        tap("Android actions")
        tap("Wi-Fi")
        assertEquals(QuickAction(ActionKind.WIFI), ctx.commands()["wifi"])
        tap("wifi")
        tap("Rename command")
        submit("Network")
        assertEquals(setOf("network"), ctx.commands().keys)
        tap("network")
        tap("Remove command")
        assertTrue(ctx.commands().isEmpty())
    }

    @Test fun favouriteMenuSetsAndResetsItsSwipeActionAndExpiry() {
        fun menu() {
            activity.findViewById<View>(R.id.homeApp1).performLongClick()
            settle()
        }
        menu()
        tap("Swipe right")
        tap("Android actions")
        tap("Video camera")
        assertEquals(ActionKind.VIDEO, QuickAction.decode(prefs.rightAction(1))?.kind)
        assertNull(prefs.rightAction(2))
        menu()
        tap("Swipe right")
        tap("Pop-up and shortcuts")
        assertNull(prefs.rightAction(1))
        menu()
        tap("Make temporary")
        tap("For one hour")
        assertTrue(prefs.favouriteUntil(1) > System.currentTimeMillis())
        menu()
        tap("Temporary favourite")
        tap("Keep permanently")
        assertEquals(0L, prefs.favouriteUntil(1))
        menu()
        tap("Remove from favourites")
        assertFalse(prefs.hasFavourite(1))
        activity.undoBar!!.view.findViewById<View>(com.google.android.material.R.id.snackbar_action).performClick()
        settle()
        assertEquals("Camera", prefs.getAppName(1))
        assertTrue(activity.findViewById<View>(R.id.homeApp1).isVisible)
    }

    @Test fun expiredFavouriteIsRemovedOnReturningToTheLauncher() {
        controller.pause().stop()
        prefs.setFavouriteUntil(2, 1L)
        controller.start().resume().visible()
        settle()
        assertFalse(prefs.hasFavourite(2))
        assertFalse(activity.findViewById<View>(R.id.homeApp2).isVisible)
        assertEquals("Camera", prefs.getAppName(1))
    }

    @Test fun backupUsesTheSystemDocumentPicker() {
        tap(R.id.homeSettings)
        tap(R.id.backupRestore)
        tap("Save backup")
        val save = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, save.action)
        assertEquals("application/json", save.type)
        assertTrue(save.getStringExtra(Intent.EXTRA_TITLE)!!.endsWith(".json"))
        tap(R.id.backupRestore)
        tap("Restore from file")
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, shadowOf(activity).nextStartedActivityForResult.intent.action)
    }
}
