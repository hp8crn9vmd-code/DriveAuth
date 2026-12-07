// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.car

import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import app.driveauth.desktop.Privileged
import app.driveauth.notify.CarNotificationListener

/**
 * What is playing on the phone, with artwork, progress and controls. It follows the active media session.
 * Reading sessions needs notification access (or desktop access).
 */
class MusicWidget(context: Context, private val onOpenApp: (String) -> Unit) : LinearLayout(context) {
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var listening: ComponentName? = null
    private var started = false

    private val art = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = Ui.shape(context, Ui.RAISED, 12)
        clipToOutline = true
    }
    private val title = Ui.text(context, "Nothing playing", 18f, bold = true)
    private val artist = Ui.text(context, "", 13f, Ui.MUTED)
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 1000
        progressTintList = ColorStateList.valueOf(Ui.ACCENT)
        progressBackgroundTintList = ColorStateList.valueOf(Ui.RAISED)
    }
    private val elapsed = Ui.text(context, "", 11f, Ui.MUTED)
    private val length = Ui.text(context, "", 11f, Ui.MUTED)
    private val play = Ui.iconButton(context, R_PLAY, "Play or pause", 60, Ui.ACCENT, Ui.ON_ACCENT, 30)
    private val prev = Ui.iconButton(context, R_PREV, "Previous track", 48, Ui.RAISED, Ui.TEXT, 24)
    private val next = Ui.iconButton(context, R_NEXT, "Next track", 48, Ui.RAISED, Ui.TEXT, 24)

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = render()
        override fun onPlaybackStateChanged(state: PlaybackState?) = render()
        override fun onSessionDestroyed() = pick(currentSessions())
    }
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list.orEmpty()) }
    private val tick = object : Runnable {
        override fun run() {
            renderProgress()
            main.postDelayed(this, 1000)
        }
    }

    init {
        orientation = VERTICAL
        background = Ui.card(context)
        val pad = Ui.dp(context, 16)
        setPadding(pad, pad, pad, pad)

        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(art, LayoutParams(Ui.dp(context, 76), Ui.dp(context, 76)))
            addView(LinearLayout(context).apply {
                orientation = VERTICAL
                setPadding(Ui.dp(context, 14), 0, 0, 0)
                addView(Ui.caption(context, "Now playing"))
                addView(title)
                addView(artist)
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            setOnClickListener { controller?.packageName?.let(onOpenApp) }
        }
        val times = LinearLayout(context).apply {
            orientation = HORIZONTAL
            addView(elapsed, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(length)
        }
        val controls = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            val gap = Ui.dp(context, 20)
            addView(prev, LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)).apply { marginEnd = gap })
            addView(play, LayoutParams(Ui.dp(context, 60), Ui.dp(context, 60)))
            addView(next, LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)).apply { marginStart = gap })
        }
        addView(top)
        addView(android.view.View(context), LayoutParams(1, 0, 1f))
        addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 6)))
        addView(times)
        addView(android.view.View(context), LayoutParams(1, 0, 1f))
        addView(controls, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        play.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
        }
        prev.setOnClickListener { controller?.transportControls?.skipToPrevious() }
        next.setOnClickListener { controller?.transportControls?.skipToNext() }
        render()
    }

    /** Starts following media sessions. Call when the launcher is visible. */
    fun start() {
        if (started) return
        started = true
        for (component in candidates()) {
            try {
                sessions.addOnActiveSessionsChangedListener(sessionsChanged, component, main)
                listening = component
                pick(sessions.getActiveSessions(component))
                main.post(tick)
                return
            } catch (_: SecurityException) {
                // Try the next way of reading sessions.
            }
        }
        started = false
        title.text = "Music info needs notification access"
        artist.text = "Allow it in DriveAuth on the phone."
    }

    fun stop() {
        if (!started) return
        started = false
        main.removeCallbacks(tick)
        sessions.removeOnActiveSessionsChangedListener(sessionsChanged)
        controller?.unregisterCallback(callback)
        controller = null
    }

    /** Desktop access (shell identity) can read sessions without a listener; notification access can with one. */
    private fun candidates(): List<ComponentName?> = buildList {
        if (CarNotificationListener.allowed(context)) add(CarNotificationListener.component(context))
        if (Privileged.active) add(null)
    }

    private fun currentSessions(): List<MediaController> =
        try { sessions.getActiveSessions(listening) } catch (_: SecurityException) { emptyList() }

    private fun pick(list: List<MediaController>) {
        val chosen = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
        if (chosen?.sessionToken == controller?.sessionToken) return render()
        controller?.unregisterCallback(callback)
        controller = chosen
        chosen?.registerCallback(callback, main)
        render()
    }

    private fun render() {
        val c = controller
        val meta = c?.metadata
        if (c == null || meta == null) {
            if (started) {
                title.text = "Nothing playing"
                artist.text = "Start music on the phone or the car."
            }
            art.setImageResource(R_MUSIC)
            art.imageTintList = ColorStateList.valueOf(Ui.MUTED)
            art.scaleType = ImageView.ScaleType.CENTER
        } else {
            title.text = meta.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Unknown track"
            val by = meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            val appLabel = try {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(c.packageName, 0))
            } catch (_: Exception) { c.packageName }
            artist.text = listOfNotNull(by, appLabel).joinToString(" · ")
            val bitmap: Bitmap? = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            if (bitmap != null) {
                art.imageTintList = null
                art.scaleType = ImageView.ScaleType.CENTER_CROP
                art.setImageBitmap(bitmap)
            } else {
                art.setImageResource(R_MUSIC)
                art.imageTintList = ColorStateList.valueOf(Ui.MUTED)
                art.scaleType = ImageView.ScaleType.CENTER
            }
        }
        val playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING
        play.setImageResource(if (playing) R_PAUSE else R_PLAY)
        renderProgress()
    }

    private fun renderProgress() {
        val c = controller
        val total = c?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val state = c?.playbackState
        if (total <= 0 || state == null) {
            progress.progress = 0
            elapsed.text = ""
            length.text = ""
            return
        }
        var pos = state.position
        if (state.state == PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0) {
            pos += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        pos = pos.coerceIn(0, total)
        progress.progress = (pos * 1000 / total).toInt()
        elapsed.text = LauncherLayout.duration(pos)
        length.text = LauncherLayout.duration(total)
    }

    private companion object {
        val R_PLAY = app.driveauth.R.drawable.ic_play
        val R_PAUSE = app.driveauth.R.drawable.ic_pause
        val R_NEXT = app.driveauth.R.drawable.ic_next
        val R_PREV = app.driveauth.R.drawable.ic_prev
        val R_MUSIC = app.driveauth.R.drawable.ic_music
    }
}
