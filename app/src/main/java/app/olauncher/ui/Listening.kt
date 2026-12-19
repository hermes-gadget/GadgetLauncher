package app.olauncher.ui

import androidx.core.view.isNotEmpty
import android.app.Notification
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Process
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.isVisible
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.helper.showToast

internal fun externalAudio(type: Int) = when (type) {
    AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
    AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> true
    else -> false
}

internal class Listening(private val home: HomeFragment, private val box: LinearLayout) : AudioDeviceCallback() {
    private val ctx = box.context
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val prefs get() = ctx.personal
    var displayed = emptySet<String>()
        private set
    private var connected = false
    private var started = false
    private var controller: MediaController? = null
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = render()
        override fun onPlaybackStateChanged(state: PlaybackState?) = render()
        override fun onSessionDestroyed() = setPlayer(null)
    }

    fun start() {
        started = true
        audio.registerAudioDeviceCallback(this, null)
        update()
    }

    fun stop() {
        started = false
        audio.unregisterAudioDeviceCallback(this)
        setPlayer(null)
        box.removeAllViews()
    }

    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = update()
    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = update()

    fun update() {
        if (!started) return
        connected = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { externalAudio(it.type) }
        render()
    }

    private fun selections(): Set<String> = prefs.getStringSet("audioApps", null)
        ?: setOfNotNull(prefs.getString("music", null))

    fun settings() {
        home.chooseApps("With headphones or a speaker", home.apps, selections()) { selected ->
            prefs.edit { putStringSet("audioApps", selected); remove("music") }
            update()
        }
    }

    // Consume only tokens from permitted personal notifications. No media library or
    // Bluetooth permissions and no polling while the launcher is in the background.
    fun notifications(notes: List<StatusBarNotification>) {
        if (!started || !prefs.getBoolean("mediaControls", true)) return setPlayer(null)
        val visible = home.apps.filter { it.user == Process.myUserHandle() }.map { it.appPackage }.toSet()
        val sessions = notes.asSequence().filter { it.packageName in visible }.mapNotNull { note ->
            runCatching {
                val extras = note.notification.extras
                @Suppress("DEPRECATION")
                val token = if (Build.VERSION.SDK_INT >= 33)
                    extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
                else extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
                token?.let { MediaController(ctx, it) }?.takeIf { it.packageName == note.packageName }
            }.getOrNull()
        }.toList()
        setPlayer(sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED })
    }

    fun displays(note: StatusBarNotification): Boolean = controller?.packageName == note.packageName &&
        note.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)

    private fun setPlayer(next: MediaController?) {
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = next
            runCatching { next?.registerCallback(callback) }.onFailure { controller = null }
        }
        render()
    }

    private fun render() {
        if (!started) return
        box.removeAllViews()
        val player = controller
        if (player != null) runCatching { addPlayer(player) }
        if (connected) {
            val selected = selections()
            for (app in home.apps.filter { it.ref in selected && it.appPackage != player?.packageName }) {
                box.addView(TextView(ctx).apply {
                    text = ctx.getString(R.string.connected_app, app.choiceLabel())
                    setTextColor(ctx.highlight)
                    textSize = 17f
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = ctx.px(48)
                    setOnClickListener { home.launch(app) }
                }, -1, -2)
            }
        }
        box.isVisible = box.isNotEmpty()
        val shown = if (connected) selections() else emptySet()
        val active = player?.let { media -> home.apps.firstOrNull {
            it.appPackage == media.packageName && it.user == Process.myUserHandle()
        } }
        val rows = if (active == null) shown else shown + active.ref
        if (displayed != rows) {
            displayed = rows
            home.renderSuggestions()
        }
    }

    private fun addPlayer(player: MediaController) {
        val state = player.playbackState ?: return
        val app = home.apps.firstOrNull { it.appPackage == player.packageName && it.user == Process.myUserHandle() } ?: return
        val description = player.metadata?.description
        val playing = state.state == PlaybackState.STATE_PLAYING
        val compact = ctx.resources.configuration.screenWidthDp >= 340 && ctx.resources.configuration.fontScale <= 1.35f
        val line = LinearLayout(ctx).apply {
            orientation = if (compact) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ctx.px(60)
        }
        val track = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = ctx.px(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { home.launch(app) }
            setPadding(0, 0, ctx.px(6), 0)
        }
        fun label(text: CharSequence, title: Boolean) {
            track.addView(TextView(ctx).apply {
                this.text = text.toString().take(256)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                textSize = if (title) 16f else 13f
                setTextColor(if (title) ctx.ink else ctx.highlight)
            }, -1, -2)
        }
        label(description?.title ?: app.appLabel, true)
        label(description?.subtitle ?: app.appLabel, false)
        line.addView(track, if (compact) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-1, -2))
        val controls = LinearLayout(ctx)
        fun button(label: Int, icon: Int, mask: Long, main: Boolean = false, action: () -> Unit) {
            if (state.actions and mask == 0L) return
            controls.addView(ImageButton(ctx).apply {
                contentDescription = ctx.getString(label)
                setImageResource(icon)
                setColorFilter(if (main) 0xff102025.toInt() else ctx.ink)
                val circle = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (main) ctx.accent else 0)
                }
                background = RippleDrawable(ColorStateList.valueOf(0x40809090), circle, null)
                val pad = ctx.px(12)
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    runCatching(action).onFailure { ctx.showToast("Playback unavailable") }
                }
            }, ctx.px(48), ctx.px(48))
        }
        val t = player.transportControls
        button(R.string.previous_track, R.drawable.ic_track_previous, PlaybackState.ACTION_SKIP_TO_PREVIOUS, action = t::skipToPrevious)
        if (playing) button(R.string.pause_track, R.drawable.ic_track_pause,
            PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE, true, t::pause)
        else button(R.string.play_track, R.drawable.ic_track_play,
            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE, true, t::play)
        button(R.string.next_track, R.drawable.ic_track_next, PlaybackState.ACTION_SKIP_TO_NEXT, action = t::skipToNext)
        if (controls.isNotEmpty()) line.addView(controls, -2, -2)
        box.addView(line, -1, -2)
    }
}
