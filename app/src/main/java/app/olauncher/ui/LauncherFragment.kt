package app.olauncher.ui

import androidx.fragment.app.activityViewModels
import androidx.lifecycle.LiveData
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs

/** Shared by Home and Settings so pickers can stay over the screen that opened them. */
abstract class LauncherFragment : BaseFragment() {
    protected val viewModel by activityViewModels<MainViewModel>()
    protected val prefs by lazy { Prefs(requireContext()) }
    protected val personal get() = requireContext().personal
    internal val widgets get() = (requireActivity() as MainActivity).widgets
    internal val appCatalogue: LiveData<List<AppModel>> get() = viewModel.visibleApps
    internal val apps get() = appCatalogue.value.orEmpty()
    internal val folderEditor = FolderEditor(this)

    internal fun favourite(n: Int): AppModel? {
        val folder = prefs.folderId(n)
        if (folder != null) return folderEditor.all.find { it.id == folder }
        return apps.resolve(prefs.getAppPackage(n), prefs.getAppUser(n), prefs.getAppActivityClassName(n),
            prefs.getShortcutId(n).takeIf { prefs.getIsShortcut(n) })
    }
}
