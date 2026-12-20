package app.olauncher.ui

import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.text.Spannable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.RequiresApi
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentAppDrawerBinding
import app.olauncher.helper.*

/** The live drawer sits under Home's rail. App pickers remain separate navigation destinations. */
class AppDrawerFragment : BaseFragment() {
    private val viewModel: MainViewModel by activityViewModels()
    private val home get() = parentFragment as? HomeFragment
    private val flag get() = arguments?.getInt(Constants.Key.FLAG, Constants.FLAG_LAUNCH_APP)
        ?: Constants.FLAG_LAUNCH_APP
    private val browsing get() = flag == Constants.FLAG_LAUNCH_APP
    private val hidden get() = flag == Constants.FLAG_HIDDEN_APPS
    private lateinit var prefs: Prefs
    private lateinit var adapter: AppDrawerAdapter
    private var _binding: FragmentAppDrawerBinding? = null
    private val binding get() = _binding!!
    private var apps = emptyList<AppModel>()
    private var filtered = emptyList<AppModel>()
    private var letter: String? = null
    private var pendingSection = RecyclerView.NO_POSITION
    private var previewing = false
    private var searchMode = false
    private var revealPrivateApps = false
    private var navigationExtra = 0
    private var keyboardHeight = 0
    private var autoLaunched: String? = null
    private var launchGeneration = 0
    private var pendingLaunch: Runnable? = null
    private var cjkKeyboard: Boolean? = null
    private var commands = emptyMap<String, QuickAction>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentAppDrawerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        prefs = Prefs(ctx)
        // The embedded drawer already sits over Home's chosen wallpaper tint.
        if (home == null || ctx.personal.getBoolean("dimSearch", false)) {
            view.setBackgroundColor(if (ctx.dark) 0x99000000.toInt() else 0xb3ffffff.toInt())
        }
        val drawer = binding
        if (home != null) {
            commands = ctx.commands()
            // Leave the entire list for browsing. Only an active search needs
            // a field, directly above the keyboard and within thumb reach.
            if (Build.VERSION.SDK_INT >= 30 && !ctx.isEinkDisplay()) followKeyboard(drawer)
            drawer.searchBar.apply {
                isVisible = false
                bringToFront()
                (layoutParams as LinearLayout.LayoutParams).apply {
                    marginStart = ctx.px(16)
                    marginEnd = ctx.px(16)
                    topMargin = ctx.px(8)
                }
                background = GradientDrawable().apply {
                    cornerRadius = ctx.px(28).toFloat()
                    setColor(ctx.getColor(R.color.setting_group))
                }
            }
        }
        view.launcherInsets { extra, keyboard ->
            drawer.drawerButton.setBottomSpace(44, extra)
            drawer.rail.setBottomSpace(112, extra)
            navigationExtra = extra
            keyboardHeight = keyboard
            updateInsets()
        }
        binding.drawerButton.apply {
            isVisible = home != null
            setColorFilter(ctx.ink)
            setOnClickListener { startSearch() }
        }
        binding.rail.ink = ctx.ink
        binding.rail.accent = ctx.accent
        binding.rail.jump = { selected, released -> jumpTo(selected, preview = !released) }
        binding.rail.cancelled = ::endPreview
        adapter = AppDrawerAdapter(prefs.appLabelAlignment, ::open, ::options, ::swipeRight)
        binding.recyclerView.apply {
            adapter = this@AppDrawerFragment.adapter
            itemAnimator = null
            layoutManager = object : LinearLayoutManager(ctx) {
                override fun onLayoutChildren(recycler: RecyclerView.Recycler, state: RecyclerView.State) {
                    // The first drag creates the drawer before it has a height. Set
                    // the anchor in this pass, before rows are laid out. A scroll
                    // requested from a layout listener can wait until finger-up.
                    if (!state.isPreLayout && height > 0 && pendingSection != RecyclerView.NO_POSITION) {
                        if (letter != null && pendingSection in 0 until state.itemCount)
                            scrollToPositionWithOffset(pendingSection, height / 5)
                        pendingSection = RecyclerView.NO_POSITION
                    }
                    super.onLayoutChildren(recycler, state)
                }
            }
            if (home != null) overScrollMode = View.OVER_SCROLL_NEVER
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                        letter = null
                        endPreview()
                        this@AppDrawerFragment.adapter.highlight(-1)
                        binding.search.hideKeyboard()
                    }
                }
            })
        }
        initSearch()
        val source = if (hidden) viewModel.hiddenApps else viewModel.visibleApps
        source.observe(viewLifecycleOwner) { list ->
            apps = if (flag in Constants.FLAG_SET_CLOCK_APP..Constants.FLAG_SET_SCREEN_TIME_APP)
                list.filterIsInstance<AppModel.App>() else list
            reload()
        }
        if (browsing) {
            viewModel.privateSpaceAvailable.observe(viewLifecycleOwner) { updatePrivateRows() }
            viewModel.privateSpaceLocked.observe(viewLifecycleOwner) { updatePrivateRows() }
            viewModel.privateSpaceApps.observe(viewLifecycleOwner) { updatePrivateRows() }
        }
    }

    internal fun cancelPendingLaunch() {
        // A search diff can still be in flight when the user starts leaving.
        launchGeneration++
        pendingLaunch?.let { _binding?.search?.removeCallbacks(it) }
        pendingLaunch = null
    }

    internal fun startSearch() {
        endPreview()
        binding.searchBar.isVisible = true
        updateInsets()
        binding.search.findViewById<EditText>(R.id.search_src_text).showKeyboard()
    }

    // Android lays out the final IME inset before animating the keyboard.
    // Follow its actual edge each frame without remeasuring the app list.
    @RequiresApi(30)
    private fun followKeyboard(drawer: FragmentAppDrawerBinding) {
        val bar = drawer.searchBar
        val ime = WindowInsets.Type.ime()
        val mode = WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE
        drawer.root.setWindowInsetsAnimationCallback(object : WindowInsetsAnimation.Callback(mode) {
            override fun onProgress(
                insets: WindowInsets,
                runningAnimations: MutableList<WindowInsetsAnimation>
            ): WindowInsets {
                if (bar.isVisible && runningAnimations.any { it.typeMask and ime != 0 }) {
                    val rest = bar.context.px(32) + navigationExtra
                    val current = maxOf(rest, insets.getInsets(ime).bottom)
                    bar.translationY = (maxOf(rest, keyboardHeight) - current).toFloat()
                }
                return insets
            }

            override fun onEnd(animation: WindowInsetsAnimation) {
                if (animation.typeMask and ime != 0) bar.translationY = 0f
            }
        })
    }

    private fun updateInsets() {
        val drawer = _binding ?: return
        val ctx = drawer.root.context
        val bottom = when {
            home == null -> maxOf(ctx.px(48) + navigationExtra, keyboardHeight + ctx.px(8))
            drawer.searchBar.isVisible -> {
                drawer.searchBar.setBottomSpace(8, maxOf(ctx.px(32) + navigationExtra, keyboardHeight))
                ctx.px(4)
            }
            else -> ctx.px(104) + navigationExtra
        }
        drawer.recyclerView.setPadding(0, 0, 0, bottom)
    }

    private fun initSearch() {
        val canRename = arguments?.getBoolean(Constants.Key.RENAME) == true
        val field = binding.search.findViewById<EditText>(R.id.search_src_text)
        field.gravity = prefs.appLabelAlignment or android.view.Gravity.CENTER_VERTICAL
        val ctx = requireContext()
        field.setTextColor(ctx.ink)
        binding.search.findViewById<ImageView>(R.id.search_close_btn).setColorFilter(ctx.ink)
        if (home != null) {
            field.textSize = 18f
            field.setHintTextColor(ctx.getColor(R.color.settings_detail))
            val glass = AppCompatResources.getDrawable(ctx, R.drawable.ic_quick)?.mutate()?.apply { setTint(ctx.highlight) }
            field.setCompoundDrawablesRelativeWithIntrinsicBounds(glass, null, null, null)
            field.compoundDrawablePadding = ctx.px(12)
        }
        binding.search.setOnQueryTextFocusChangeListener { _, focused ->
            if (_binding != null && isAdded && home != null && searchMode != focused) {
                searchMode = focused
                // A swipe across the unused edge can end on the drawer's
                // background. Keep the keyboard attached to the search field.
                binding.root.isFocusableInTouchMode = !focused
                letter = null
                adapter.highlight(-1)
                filter(binding.search.query.toString(), resetScroll = true)
            }
        }
        if (hidden) binding.search.queryHint = getString(R.string.hidden_apps)
        else if (!browsing) binding.search.queryHint = getString(R.string.pick_application)
        binding.search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                cancelPendingLaunch()
                val term = query.orEmpty().trim()
                val phrase = commandKey(term)
                val command = commands[phrase]
                when {
                    !browsing && filtered.isEmpty() -> return true
                    command != null && home != null -> home?.runAction(command)
                    browsing && term.startsWith("!") -> requireContext().openUrl(Constants.URL_DUCK_SEARCH + android.net.Uri.encode(term))
                    filtered.isEmpty() && phrase.isNotEmpty() && commands.keys.any { it.startsWith(phrase) } -> {
                        // Never send an unfinished local command to a search engine.
                        if (binding.commandRow.isVisible) binding.commandRow.performClick()
                    }
                    filtered.isEmpty() && term.isNotBlank() -> requireContext().openSearch(term)
                    else -> filtered.firstOrNull { it !is AppModel.PrivateSpaceHeader }?.let(::open)
                }
                return true
            }

            override fun onQueryTextChange(newText: String): Boolean {
                if (_binding == null) return true
                letter = null
                adapter.highlight(-1)
                binding.appRename.isVisible = canRename && newText.isNotBlank()
                if (newText != autoLaunched) autoLaunched = null
                filter(newText, auto = !isComposing(field.text), resetScroll = true)
                return true
            }
        })
        binding.appRename.setOnClickListener {
            val name = binding.search.query.toString().trim()
            if (flag in 1..Constants.MAX_FAVOURITES && name.isNotBlank()) {
                prefs.renameFavourite(flag, name)
                closeDrawer()
            }
        }
    }

    private fun isComposing(text: Spannable): Boolean {
        val start = BaseInputConnection.getComposingSpanStart(text)
        if (start !in 0 until BaseInputConnection.getComposingSpanEnd(text)) return false
        cjkKeyboard?.let { return it }
        val subtype = requireContext().getSystemService(InputMethodManager::class.java).currentInputMethodSubtype
        @Suppress("DEPRECATION")
        val locale = subtype?.languageTag.orEmpty().ifBlank { subtype?.locale.orEmpty() }
        return listOf("zh", "ja", "ko").any { locale.startsWith(it) }.also { cjkKeyboard = it }
    }

    private var indexed = emptyList<AppModel>()
    private var privateRows = emptyList<AppModel>()
    private var combined = emptyList<AppModel>()
    internal fun reload() {
        if (_binding == null) return
        val sections = (home?.folders?.withFolders(apps) ?: apps).groupBy { section(it.appLabel) }
        indexed = sections.values.flatten()
        if (home == null) binding.rail.letters = sections.keys.filter(String::isNotBlank)
        updatePrivateRows(indexChanged = true)
    }

    // All three LiveData sources can replay during the first drag frame.
    // A profile change only affects the rows after the alphabetical index.
    private fun updatePrivateRows(indexChanged: Boolean = false) {
        val rows = buildList<AppModel> {
            if (browsing && prefs.showPrivateSpace && viewModel.privateSpaceAvailable.value == true) {
                val locked = viewModel.privateSpaceLocked.value != false
                add(AppModel.PrivateSpaceHeader(locked))
                if (!locked) addAll(viewModel.privateSpaceApps.value.orEmpty())
            }
        }
        if (!indexChanged && privateRows == rows) return
        privateRows = rows
        combined = if (rows.isEmpty()) indexed else indexed + rows
        filter(binding.search.query.toString())
    }

    private fun filter(query: String, auto: Boolean = false, resetScroll: Boolean = false) {
        cancelPendingLaunch()
        val searching = query.isNotBlank()
        val phrase = commandKey(query)
        val matches = if (searching) commands.filterKeys { it.startsWith(phrase) } else emptyMap()
        val match = matches[phrase]?.let { phrase to it }
            ?: matches.entries.singleOrNull()?.toPair()
        binding.commandRow.apply {
            isVisible = match != null
            if (match == null) {
                text = null
                setOnClickListener(null)
            } else {
                val (word, action) = match
                val label = home?.let { action.description(it) } ?: "Unavailable"
                text = getString(R.string.command_result, word, label)
                setTextColor(context.highlight)
                gravity = prefs.appLabelAlignment or android.view.Gravity.CENTER_VERTICAL
                setOnClickListener {
                    cancelPendingLaunch()
                    home?.runAction(action)
                }
            }
        }
        val recents = if (searchMode && !searching) indexed.filterIsInstance<AppModel.App>().filter {
            it.isNew && it.user == Process.myUserHandle()
        }.distinctBy { it.appPackage }.take(6) else emptyList()
        binding.rail.isVisible = home == null && !searching
        home?.setIndexVisible(!searching && !searchMode)
        binding.searchBar.isVisible = home == null || searchMode || searching
        updateInsets()
        binding.drawerButton.isVisible = home != null && !searchMode && !searching && !previewing
        filtered = when {
            searching -> combined.filter { it !is AppModel.PrivateSpaceHeader && appLabelMatches(it.appLabel, query) }
            recents.isNotEmpty() -> recents + combined.filterNot { it in recents }
            else -> combined
        }
        binding.noResults.apply {
            isVisible = searching && filtered.isEmpty() && match == null
            setTextColor(requireContext().ink)
            setText(when {
                matches.size > 1 -> R.string.several_commands
                browsing -> R.string.no_matching_apps_search
                else -> R.string.no_matching_apps
            })
        }
        val snapshot = filtered
        val generation = launchGeneration
        val privateUser = privateRows.firstOrNull { it !is AppModel.PrivateSpaceHeader }?.user
        val rows = snapshot.mapIndexed { i, app ->
            val privateSpace = app.user == privateUser
            val title = when {
                searching && privateSpace && snapshot.getOrNull(i - 1)?.user != privateUser ->
                    getString(R.string.private_space)
                searching || !browsing -> null
                i >= indexed.size -> null
                i < recents.size -> if (i == 0) getString(R.string.recent_apps) else null
                searchMode -> if (i == recents.size) getString(R.string.all_applications) else null
                else -> section(app.appLabel).takeIf { i == 0 || section(snapshot[i - 1].appLabel) != it }
            }
            DrawerEntry(app, title, indexed = i < indexed.size && !searching, privateSpace = privateSpace)
        }
        adapter.submitList(rows) {
            if (_binding == null || snapshot !== filtered) return@submitList
            if (revealPrivateApps && !searching && rows.any { it.privateSpace }) {
                revealPrivateApps = false
                (binding.recyclerView.layoutManager as LinearLayoutManager)
                    .scrollToPositionWithOffset(indexed.size, 0)
            } else if (resetScroll) binding.recyclerView.scrollToPosition(0)
            letter?.let { jumpTo(it, previewing) }
            // Never auto-launch just because the app list changed underneath a query.
            val only = snapshot.singleOrNull()
            if (auto && matches.isEmpty() && generation == launchGeneration && prefs.openSingleMatch && browsing && isResumed && only != null &&
                only !is AppModel.Folder && only in indexed && autoLaunched != query &&
                canOpenAutomatically(only.appLabel, query)
            ) {
                val field = binding.search
                val task = Runnable {
                    pendingLaunch = null
                    if (!isResumed || _binding == null || filtered !== snapshot ||
                        query != field.query.toString() || !field.hasFocus() ||
                        isComposing(field.findViewById<EditText>(R.id.search_src_text).text)) return@Runnable
                    autoLaunched = query
                    open(only)
                }
                pendingLaunch = task
                field.postDelayed(task, 280L)
            }
        }
    }

    internal fun refreshIcons() {
        adapter.notifyItemRangeChanged(0, adapter.itemCount)
    }

    internal fun endPreview() {
        if (!previewing || _binding == null) return
        previewing = false
        adapter.previewSection(null, binding.recyclerView)
        binding.drawerButton.isVisible = home != null && !searchMode && binding.search.query.isBlank()
    }

    internal fun jumpTo(target: String, preview: Boolean = false) {
        // Lifting a finger reveals neighbouring rows without moving the list,
        // even when LinearLayoutManager clamped the preview at the start or end.
        val release = previewing && !preview && letter == target
        letter = target
        if (!preview) endPreview()
        if (release) return
        previewing = preview
        val position = adapter.currentList.indexOfFirst { section(it.app.appLabel) == target }
        pendingSection = position
        if (position < 0) return
        val list = binding.recyclerView
        if (preview) {
            binding.drawerButton.isVisible = false
            adapter.previewSection(target, list)
        }
        adapter.highlight(position)
        list.stopScroll()
        list.requestLayout()
    }

    private fun open(app: AppModel) {
        cancelPendingLaunch()
        if (!isResumed || app !in filtered) return
        when {
            app is AppModel.PrivateSpaceHeader -> {
                revealPrivateApps = app.isLocked
                viewModel.togglePrivateSpaceLock()
            }
            app is AppModel.Folder -> home?.folders?.open(app)
            !browsing && !hidden -> {
                if (flag in 1..Constants.MAX_FAVOURITES) {
                    changeFavourites("Favourite replaced") { viewModel.selectedApp(app, flag) }
                } else viewModel.selectedApp(app, flag)
                closeDrawer()
            }
            else -> requireContext().withPause(app) {
                if (isResumed && app in filtered) {
                    viewModel.selectedApp(app, flag)
                    if (home != null) closeDrawer()
                    else findNavController().popBackStack(R.id.mainFragment, false)
                }
            }
        }
    }

    private fun swipeRight(app: AppModel) {
        if (home != null && app in apps) home?.appPopup(app)
        else options(app)
    }

    private fun options(app: AppModel) {
        cancelPendingLaunch()
        if (app !in filtered) return
        val ctx = requireContext()
        when (app) {
            is AppModel.PrivateSpaceHeader -> return viewModel.openPrivateSpaceSettings()
            is AppModel.Folder -> { home?.folders?.open(app); return }
            else -> Unit
        }
        val regular = app in apps
        Actions(ctx, app.appLabel).apply {
            if (regular && !hidden && home != null) {
                row("Pop-up and shortcuts") { home?.appPopup(app) }
                row("Add to favourites") { home?.pin(app) }
                row("Add temporarily") { ctx.pinDuration { until -> home?.pin(app, until) } }
                row("Add to folder") { home?.folders?.addTo(app) }
                row("Change icon") { home?.changeIcon(app) }
            }
            if (regular && !hidden) row(getString(R.string.rename)) { rename(app) }
            if (regular && app is AppModel.App) {
                row(getString(if (hidden) R.string.adapter_show else R.string.adapter_hide)) {
                    viewModel.changeHidden(app, !hidden)
                    if (hidden && apps.size == 1) closeDrawer()
                }
            }
            row(getString(R.string.info)) {
                runCatching { openAppInfo(ctx, app.user, app.appPackage) }
                    .onFailure { ctx.showToast(R.string.app_not_found) }
            }
            if (app is AppModel.PinnedShortcut && Build.VERSION.SDK_INT >= 26) {
                row(getString(R.string.remove)) {
                    ctx.deletePinnedShortcut(app.appPackage, app.shortcutId, app.user)
                    viewModel.getAppList()
                }
            } else if (app is AppModel.App && app.user == Process.myUserHandle()) {
                row(getString(R.string.delete)) {
                    if (ctx.isSystemApp(app.appPackage, app.user)) ctx.showToast(R.string.system_app_cannot_delete)
                    else ctx.uninstall(app.appPackage)
                }
            }
        }.show()
    }

    private fun rename(app: AppModel) {
        val ctx = requireContext()
        val edit = EditText(ctx).apply { setText(app.appLabel); selectAll(); isSingleLine = true }
        val key = if (app is AppModel.PinnedShortcut) app.identity else "label|${app.profileKey}|${app.appPackage}"
        HomeDialog(ctx).setTitle(R.string.rename).setInput(edit)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                prefs.setAppRenameLabel(key, edit.text.toString().trim())
                viewModel.getAppList()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun closeDrawer() {
        val parent = home
        if (parent != null) parent.closeDrawer()
        else findNavController().popBackStack(R.id.appListFragment, true)
    }

    override fun onStart() {
        super.onStart()
        cjkKeyboard = null
        if (arguments?.getBoolean("keyboard", prefs.autoShowKeyboard) ?: prefs.autoShowKeyboard) {
            startSearch()
        }
    }

    override fun onPause() {
        cancelPendingLaunch()
        super.onPause()
    }

    internal fun dismissSearch() {
        cancelPendingLaunch()
        val search = _binding?.search ?: return
        if (search.hasFocus()) {
            // Keep the results in place during the slide. Clearing focus would
            // repopulate the drawer and move the search field mid-gesture.
            search.context.getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(search.windowToken, 0)
        }
    }

    internal fun hideSearchKeyboard() {
        _binding?.search?.hideKeyboard()
    }

    override fun onStop() {
        hideSearchKeyboard()
        super.onStop()
    }

    override fun onDestroyView() {
        cancelPendingLaunch()
        binding.search.setOnQueryTextFocusChangeListener(null)
        binding.search.setOnQueryTextListener(null)
        binding.recyclerView.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
