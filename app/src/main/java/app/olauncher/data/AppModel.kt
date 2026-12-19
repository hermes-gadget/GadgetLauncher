package app.olauncher.data

import android.os.UserHandle
import java.text.CollationKey

sealed class AppModel : Comparable<AppModel> {
    abstract val appLabel: String
    abstract val key: CollationKey?
    abstract val appPackage: String
    abstract val user: UserHandle
    abstract val isNew: Boolean
    open val profileKey: String get() = user.toString()

    val ref: String get() = when (this) {
        is Folder -> "folder|$id"
        is App -> "$profileKey|$appPackage|app|$activityClassName"
        is PinnedShortcut -> "$profileKey|$appPackage|shortcut|$shortcutId"
        else -> ""
    }

    data class App(
        override val appLabel: String,
        override val key: CollationKey?,
        override val appPackage: String,
        val activityClassName: String?,
        override val isNew: Boolean = false,
        override val user: UserHandle,
        override val profileKey: String = user.toString(),
    ) : AppModel()

    data class PinnedShortcut(
        override val appLabel: String,
        override val key: CollationKey?,
        override val appPackage: String,
        val shortcutId: String,
        override val isNew: Boolean = false,
        override val user: UserHandle,
        override val profileKey: String = user.toString(),
    ) : AppModel() {
        val identity: String
            get() = shortcutIdentity(appPackage, shortcutId, profileKey)
    }

    // A local folder has an id, never an Android package or activity.
    data class Folder(
        val id: String,
        override val appLabel: String,
        override val user: UserHandle = android.os.Process.myUserHandle(),
    ) : AppModel() {
        override val key: CollationKey? = null
        override val appPackage = ""
        override val isNew = false
    }

    data class PrivateSpaceHeader(
        val isLocked: Boolean = true,
        override val user: UserHandle = android.os.Process.myUserHandle(),
    ) : AppModel() {
        override val appLabel: String = ""
        override val key: CollationKey? = null
        override val appPackage: String = ""
        override val isNew: Boolean = false
    }

    override fun compareTo(other: AppModel): Int = when {
        key != null && other.key != null -> key!!.compareTo(other.key)
        else -> appLabel.compareTo(other.appLabel, true)
    }
}
