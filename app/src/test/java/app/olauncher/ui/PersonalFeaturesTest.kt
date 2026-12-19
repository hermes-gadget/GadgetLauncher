package app.olauncher.ui

import android.app.Notification
import android.media.AudioDeviceInfo
import android.os.Process
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import android.widget.TextView
import app.olauncher.data.AppModel
import androidx.core.content.edit
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PersonalFeaturesTest {
    private val ctx get() = RuntimeEnvironment.getApplication()

    @Test fun filesRoundTripWithoutDisclosingOtherSettingsOrReplacingTheWallpaper() {
        val prefs = ctx.personal
        prefs.edit {
            putString("font", "custom")
            putString("city", "My Town")
            putString("music", "private.app")
            putString("icon|profile|pkg", "initial")
            putString("wallpaper", "myphoto.jpg")
            putBoolean("previews", false)
            putBoolean("dots", true)
            putInt("tintAmount", 72)
        }
        val personal = Theme.capture(prefs, "Test")
        assertEquals(IconStyle.DOTS, personal.icons)
        assertEquals(72, personal.tintAmount)
        assertEquals("sans-serif", personal.font)
        val file = ThemeFile.encode(Theme.builtIns + personal)
        for (privateValue in listOf("custom", "My Town", "private.app", "myphoto", "profile", "previews")) {
            assertFalse(file.contains(privateValue))
        }
        val themes = ThemeFile.read(file.byteInputStream())
        assertEquals(Theme.builtIns + personal, themes)
        for (theme in themes) {
            theme.applyTo(prefs)
            assertEquals(theme, Theme.capture(prefs, theme.name))
            assertEquals("myphoto.jpg", prefs.getString("wallpaper", null))
            assertEquals("initial", prefs.getString("icon|profile|pkg", null))
            assertFalse(prefs.getBoolean("previews", true))
        }
    }

    @Test fun themeFilesWithoutTintAmountPreserveTheOriginalSwitch() {
        val old = Theme("Legacy").encode().apply { remove("tintAmount") }
        Theme.decode(old).applyTo(ctx.personal)
        assertEquals(55, ctx.personal.wallpaperTint)
        Theme.decode(old.put("tint", false)).applyTo(ctx.personal)
        assertEquals(0, ctx.personal.wallpaperTint)
    }

    @Test fun rejectNonThemeContentBrokenFilesAndLargeCatalogues() {
        val encoded = JSONObject(ThemeFile.encode(listOf(Theme("Test"))))
        val record = encoded.getJSONArray("themes").getJSONObject(0)
        for ((key, value) in listOf("font" to "file:///etc", "wallpaper" to "image", "icons" to "bogus",
            "name" to "Fake\nMenu", "size" to 600, "tint" to "false", "tintAmount" to 101, "tintAmount" to -2, "author" to "x".repeat(49))) {
            val original = record.remove(key)
            record.put(key, value)
            assertTrue(key, runCatching { ThemeFile.decode(encoded.toString()) }.isFailure)
            record.remove(key)
            if (original != null) record.put(key, original)
        }
        assertTrue(runCatching { ThemeFile.decode("{}") }.isFailure)
        assertTrue(runCatching { ThemeFile.read(ByteArray(ThemeFile.LIMIT + 1).inputStream()) }.isFailure)
        assertTrue(runCatching { ThemeFile.encode(List(101) { Theme("Test") }) }.isFailure)
    }

    @Test fun changingVisibleAppsKeepsSelectionsInALockedProfile() {
        val saved = setOf("work|app", "personal|news")
        val result = updateSelection(saved, listOf("personal|app", "personal|news"), booleanArrayOf(true, false))
        assertEquals(setOf("work|app", "personal|app"), result)
    }

    @Test fun glyphsCoverUnknownNamesAndKeepTheRightProfileOverride() {
        val profile = Process.myUserHandle()
        val prefs = ctx.personal
        assertEquals("𐐀", initialOf("  𐐨 Music"))
        assertEquals("图", initialOf("图片"))
        assertEquals("•", initialOf(" "))
        assertEquals(Glyph.CAMERA, Glyph.suggestions("Lens", "org.camera.lens").first())
        assertTrue(Glyph.suggestions("Example", "org.example").isEmpty())
        for (glyph in Glyph.entries) assertNotNull(glyph.path)
        val view = TextView(ctx)
        Theme("Test", icons = IconStyle.OUTLINE).applyTo(prefs)
        fun bind() = view.run {
            styleRow(AppModel.App("Unknown", null, "pkg", null, user = profile), 30)
            compoundDrawablesRelative[0]
        }
        assertTrue(bind() is PersonalGlyph)
        prefs.edit { putString("icon|$profile|pkg", "dot") }
        assertTrue(bind() is android.graphics.drawable.GradientDrawable)
        Theme("Hidden", icons = IconStyle.NONE).applyTo(prefs)
        assertNull(bind())
        Theme("Restored", icons = IconStyle.TILE).applyTo(prefs)
        assertTrue(bind() is android.graphics.drawable.GradientDrawable)
        prefs.edit { remove("icon|$profile|pkg"); putString("icon|UserHandle{10}|pkg", "dot") }
        assertTrue(bind() is PersonalGlyph)
    }

    @Test fun ambiguousWeatherPlacesRemainSeparateAndForecastUsesDailyValues() {
        val places = WeatherPlace.matches(JSONObject("""{"results":[
            {"name":"London","admin1":"England","country":"United Kingdom","latitude":51.5,"longitude":-0.1},
            {"name":"London","admin1":"Ontario","country":"Canada","latitude":43,"longitude":-81},
            {"name":"Unknown","latitude":95,"longitude":0}
        ]}"""))
        assertEquals(2, places.size)
        assertNotEquals(places[0].label, places[1].label)
        assertEquals(places[1], WeatherPlace.decode(places[1].encode()))
        assertNull(WeatherPlace.decode("not a place"))
        val data = JSONObject("""{"current":{"temperature_2m":7.6,"weather_code":2},"daily":{
            "time":["2026-12-18","2026-12-19"],"weather_code":[61,71],
            "temperature_2m_max":[9.8,2],"temperature_2m_min":[4.1,-3.2],
            "precipitation_probability_max":[60,null]}}""")
        val forecast = Forecast.parse(data)
        assertEquals("8°C   Partly cloudy", forecast.current)
        assertEquals("Rain", forecast.days.first().conditions)
        assertEquals("10° / 4°", forecast.days.first().temperatures)
        assertEquals(60, forecast.days.first().rain)
        assertEquals("Snow", forecast.days.last().conditions)
        assertNull(forecast.days.last().rain)
        assertTrue(forecast.atmosphere.isEmpty())
        data.getJSONObject("current").put("relative_humidity_2m", 86).put("cloud_cover", 0)
        val fahrenheit = Forecast.parse(data, fahrenheit = true)
        assertEquals("86% humidity   ·   0% cloud cover", fahrenheit.atmosphere)
        assertEquals("46°F", fahrenheit.temperature)
        assertEquals("36° / 26°", fahrenheit.days.last().temperatures)
        ctx.personal.edit { putString("forecast", data.toString()); putBoolean("fahrenheit", true) }
        assertEquals(fahrenheit, ctx.personal.cachedForecast())
        data.getJSONObject("current").put("relative_humidity_2m", 101).put("cloud_cover", JSONObject.NULL)
        assertTrue(Forecast.parse(data).atmosphere.isEmpty())
        assertTrue(runCatching { Forecast.parse(JSONObject("{}")) }.isFailure)
    }

    @Test fun estimateOnlyWhenBatteryCountersAreUsable() {
        assertEquals("About 3h 30 min left at current use", dischargeEstimate(1_750_000, -500_000))
        assertEquals("About 45 min left at current use", dischargeEstimate(375_000, -500_000))
        for (rate in listOf(Int.MIN_VALUE, -1, 0, 40_000)) assertNull(dischargeEstimate(2_000_000, rate))
        assertNull(dischargeEstimate(Int.MIN_VALUE, -12345))
    }

    @Test fun detectExternalOutputsWithoutTreatingThePhoneItselfAsHeadphones() {
        for (route in listOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID)) {
            assertTrue(externalAudio(route))
        }
        assertFalse(externalAudio(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertFalse(externalAudio(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
    }

    @Test fun onlyPersonalNonSecretIndividualNotificationsHavePreviews() {
        fun note(profile: UserHandle = Process.myUserHandle(), secret: Boolean = false, group: Boolean = false): StatusBarNotification {
            val notification = Notification.Builder(ctx, "test")
                .setContentTitle("Conversation").setContentText("Hello\nthere")
                .setGroup("messages").setGroupSummary(group).build().apply {
                    if (secret) visibility = Notification.VISIBILITY_SECRET
                }
            return StatusBarNotification("messages", "messages", 1, null, 10000, 0,
                0, notification, profile, System.currentTimeMillis())
        }
        assertTrue(note().canPreview())
        assertEquals("Conversation · Hello there", note().summary())
        assertFalse(note(UserHandle.getUserHandleForUid(1010000)).canPreview())
        val long = note()
        val message = "Detailed message ".repeat(15)
        long.notification.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, message)
        assertEquals("Conversation · Hello there", long.summary())
        assertEquals("Conversation\n$message", long.expandedText())
        assertTrue(note(secret = true).expandedText().isEmpty())
        assertFalse(note(secret = true).canPreview())
        assertFalse(note(group = true).canPreview())
    }
}
