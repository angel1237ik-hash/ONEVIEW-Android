package com.oneview.app.features.viewer.viewers

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Surface
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media

internal const val TAG = "OneViewPlayer"

/** What the player screen needs from a decoder. Callbacks arrive on the main thread. */
internal interface MediaBackend {
    var onReady: (durationMs: Int) -> Unit
    var onVideoSize: (width: Int, height: Int) -> Unit
    var onFinished: () -> Unit
    var onFailed: () -> Unit
    val position: Int

    /** Blocking; call it away from the main thread. */
    fun load(context: Context, uri: Uri)
    fun prepare()
    fun start(speed: Float)
    fun pause()
    fun seek(ms: Int)
    fun repeat(on: Boolean)
    fun attach(texture: SurfaceTexture, width: Int, height: Int)
    fun resize(width: Int, height: Int)
    fun detach()
    fun release()
}

/** Android's own player: uses the phone's video hardware, so it is always tried first. */
internal class AndroidBackend(attributes: AudioAttributes, private val expectsVideo: Boolean) : MediaBackend {
    private val player = MediaPlayer().apply { setAudioAttributes(attributes) }
    private var surface: Surface? = null
    override var onReady: (Int) -> Unit = {}
    override var onVideoSize: (Int, Int) -> Unit = { _, _ -> }
    override var onFinished: () -> Unit = {}
    override var onFailed: () -> Unit = {}
    override val position get() = player.currentPosition

    override fun load(context: Context, uri: Uri) = player.setDataSource(context, uri)
    override fun prepare() {
        player.setOnPreparedListener {
            // Some files have a picture that Android silently leaves out.
            if (expectsVideo && it.videoWidth == 0) onFailed() else onReady(it.duration.coerceAtLeast(0))
        }
        player.setOnVideoSizeChangedListener { _, w, h -> if (w > 0 && h > 0) onVideoSize(w, h) }
        player.setOnCompletionListener { onFinished() }
        player.setOnErrorListener { _, _, _ -> onFailed(); true }
        player.prepareAsync()
    }
    override fun start(speed: Float) {
        // Setting the speed also starts playback, so it is only applied here.
        runCatching { player.playbackParams = player.playbackParams.setSpeed(speed) }
        player.start()
    }
    override fun pause() { if (player.isPlaying) player.pause() }
    override fun seek(ms: Int) = player.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST)
    override fun repeat(on: Boolean) { player.isLooping = on }
    override fun attach(texture: SurfaceTexture, width: Int, height: Int) { surface = Surface(texture).also { runCatching { player.setSurface(it) } } }
    override fun resize(width: Int, height: Int) = Unit
    override fun detach() { runCatching { player.setSurface(null) }; surface?.release(); surface = null }
    override fun release() = player.release()
}

/** VLC's decoders, for the formats Android does not know. */
internal class VlcBackend(private val expectsVideo: Boolean) : MediaBackend {
    private var vlc: LibVLC? = null
    private var player: org.videolan.libvlc.MediaPlayer? = null
    private var file: ParcelFileDescriptor? = null
    private var media: Media? = null
    private var decoded = false
    private var knownLength = 0
    private var ended = false
    private var looping = false
    private var speed = 1f
    private var target = 0
    private var released = false
    private var waitsForSurface = false
    private var startWhenAttached = false
    override var onReady: (Int) -> Unit = {}
    override var onVideoSize: (Int, Int) -> Unit = { _, _ -> }
    override var onFinished: () -> Unit = {}
    override var onFailed: () -> Unit = {}
    // VLC reports no useful time for a few formats (VOC, Speex), so the app counts along.
    private var clockBase = 0L
    private var clockStart = 0L
    private fun clock() = clockBase + if (clockStart == 0L) 0L else ((SystemClock.elapsedRealtime() - clockStart) * speed).toLong()
    private fun setClock(ms: Long, running: Boolean) { clockBase = ms; clockStart = if (running) SystemClock.elapsedRealtime() else 0L }
    override val position: Int get() {
        val reported = (player?.time ?: 0L).coerceAtLeast(0)
        return (if (clock() - reported > 1_200) clock() else reported).toInt().let { if (knownLength > 1_000) it.coerceAtMost(knownLength) else it }
    }

    override fun load(context: Context, uri: Uri) {
        file = context.contentResolver.openFileDescriptor(uri, "r")
        vlc = LibVLC(context.applicationContext, arrayListOf("--no-video-title-show", "--no-stats", "--no-sub-autodetect-file"))
        media = Media(vlc, file!!.fileDescriptor)
    }

    /** VLC cannot look into a file given by handle before playing it, so knownLength and size arrive later. */
    override fun prepare() {
        waitsForSurface = expectsVideo
        player = org.videolan.libvlc.MediaPlayer(vlc).apply {
            media = this@VlcBackend.media
            setEventListener { event ->
                if (!released) when (event.type) {
                    org.videolan.libvlc.MediaPlayer.Event.LengthChanged -> if (event.lengthChanged > 0) { knownLength = event.lengthChanged.toInt(); onReady(knownLength) }
                    org.videolan.libvlc.MediaPlayer.Event.Playing -> {
                        reportSize()
                        if (target > 0) { time = target.toLong(); clockBase = target.toLong(); target = 0 }
                        setClock(clockBase, running = true)
                    }
                    org.videolan.libvlc.MediaPlayer.Event.Paused -> setClock(clock(), running = false)
                    org.videolan.libvlc.MediaPlayer.Event.TimeChanged -> decoded = true
                    org.videolan.libvlc.MediaPlayer.Event.ESAdded, org.videolan.libvlc.MediaPlayer.Event.Vout -> reportSize()
                    org.videolan.libvlc.MediaPlayer.Event.EndReached -> {
                        ended = true
                        if (knownLength < clock() - 1_200) { knownLength = clock().toInt(); onReady(knownLength) }
                        setClock(0, running = false)
                        // A file VLC cannot read "ends" without having played anything.
                        if (!decoded) onFailed() else if (looping) start(speed) else onFinished()
                    }
                    org.videolan.libvlc.MediaPlayer.Event.EncounteredError -> onFailed()
                }
            }
        }
        onReady(0)
    }

    private fun reportSize() {
        val v = player?.currentVideoTrack ?: return
        if (v.width > 0 && v.height > 0) onVideoSize(if (v.sarNum > 0 && v.sarDen > 0) v.width * v.sarNum / v.sarDen else v.width, v.height)
    }

    override fun start(speed: Float) {
        val p = player ?: return
        setClock(clock(), clockStart != 0L)
        this.speed = speed
        // VLC needs the picture area before it starts, otherwise it plays the sound only.
        if (waitsForSurface) { startWhenAttached = true; return }
        // VLC has to be stopped once it reached the end before it plays again.
        if (ended) { p.stop(); ended = false }
        p.play()
        p.rate = speed
    }
    override fun pause() { startWhenAttached = false; player?.let { if (it.isPlaying) it.pause() } }
    override fun seek(ms: Int) {
        val p = player ?: return
        if (ended || !p.isSeekable) { target = ms; return }
        p.time = ms.toLong()
        setClock(ms.toLong(), running = p.isPlaying)
    }
    override fun repeat(on: Boolean) { looping = on }
    override fun attach(texture: SurfaceTexture, width: Int, height: Int) {
        val out = player?.vlcVout ?: return
        if (out.areViewsAttached()) out.detachViews()
        out.setVideoSurface(texture)
        out.setWindowSize(width, height)
        out.attachViews()
        waitsForSurface = false
        if (startWhenAttached) { startWhenAttached = false; start(speed) }
    }
    override fun resize(width: Int, height: Int) { player?.vlcVout?.setWindowSize(width, height) }
    override fun detach() { player?.vlcVout?.detachViews() }
    override fun release() {
        released = true
        player?.setEventListener(null)
        player?.vlcVout?.detachViews()
        // Stopping can wait for the decoders, which must not freeze the screen.
        val oldPlayer = player; val oldMedia = media; val oldVlc = vlc; val oldFile = file
        Thread { oldPlayer?.stop(); oldPlayer?.release(); oldMedia?.release(); oldVlc?.release(); runCatching { oldFile?.close() } }.start()
    }
}
