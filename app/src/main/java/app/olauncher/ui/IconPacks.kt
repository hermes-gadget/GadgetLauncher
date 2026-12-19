package app.olauncher.ui

import androidx.core.content.res.ResourcesCompat
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Process
import android.util.Xml
import app.olauncher.data.Prefs
import org.xmlpull.v1.XmlPullParser

internal data class InstalledPack(val pkg: String, val label: String)

/** Read Android icon pack resource tables without loading code from another app. */
internal object IconPacks {
    private val actions = listOf(
        "org.adw.ActivityStarter.THEMES", "com.novalauncher.THEME", "com.anddoes.launcher.THEME",
        "com.teslacoilsw.launcher.THEME", "com.gau.go.launcherex.theme", "com.dlto.atom.launcher.THEME"
    )
    @Volatile private var cached: Pair<String, PackIcons?>? = null
    private val lock = Any()

    fun invalidate() { cached = null }

    @Suppress("DEPRECATION")
    fun activeLabel(ctx: Context, pack: String): String? {
        if ("$pack|${Process.myUserHandle()}" in Prefs(ctx).hiddenApps) return null
        val pm = ctx.packageManager
        return runCatching {
            pm.getApplicationInfo(pack, 0).takeIf { it.enabled }?.loadLabel(pm)?.toString()
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    fun installed(ctx: Context): List<InstalledPack> {
        val pm = ctx.packageManager
        val hidden = Prefs(ctx).hiddenApps
        return actions.flatMap { action -> pm.queryIntentActivities(Intent(action), 0) }
            .mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }
            .filter { "${it.packageName}|${Process.myUserHandle()}" !in hidden }
            .map { InstalledPack(it.packageName, it.loadLabel(pm).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    fun load(ctx: Context, pack: String): PackIcons? = synchronized(lock) {
        cached?.takeIf { it.first == pack }?.let { return it.second }
        val icons = runCatching {
            val resources = ctx.packageManager.getResourcesForApplication(pack)
            val mapping = read(resources, pack)
            if (mapping.isEmpty()) null else PackIcons(resources, pack, mapping)
        }.getOrNull()
        cached = pack to icons
        icons
    }

    @Suppress("DiscouragedApi")
    private fun read(res: Resources, pkg: String): Map<String, String> {
        val xml = res.getIdentifier("appfilter", "xml", pkg)
        if (xml != 0) return res.getXml(xml).use(::parse)
        val raw = res.getIdentifier("appfilter", "raw", pkg)
        return (if (raw != 0) res.openRawResource(raw) else res.assets.open("appfilter.xml")).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, "UTF-8")
            parse(parser)
        }
    }

    internal fun parse(parser: XmlPullParser): Map<String, String> {
        val mapping = mutableMapOf<String, String>()
        val filename = Regex("[a-z0-9_]+")
        var count = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            check(++count <= 100_000)
            if (parser.name != "item") continue
            val item = parser.getAttributeValue(null, "component") ?: continue
            val name = parser.getAttributeValue(null, "drawable")?.removePrefix("@drawable/") ?: continue
            if (item.length > 512 || name.length !in 1..192 || !filename.matches(name)) continue
            val value = item.removePrefix("ComponentInfo{").removeSuffix("}")
            val component = ComponentName.unflattenFromString(value)
            if (component != null) mapping[component.flattenToString()] = name
            val pkg = component?.packageName ?: value.substringBefore('/')
            if (pkg.isNotBlank()) mapping.putIfAbsent(pkg, name)
        }
        return mapping
    }
}

internal class PackIcons(
    private val resources: Resources, private val pkg: String, private val names: Map<String, String>
) {
    fun nameFor(app: String, component: String?): String? =
        component?.let { names[ComponentName(app, it).flattenToString()] } ?: names[app]

    @Suppress("DiscouragedApi")
    fun drawable(app: String, component: String?): Drawable? {
        val name = nameFor(app, component) ?: return null
        return runCatching {
            val id = resources.getIdentifier(name, "drawable", pkg)
            if (id == 0) null else ResourcesCompat.getDrawable(resources, id, null)
        }.getOrNull()
    }
}
