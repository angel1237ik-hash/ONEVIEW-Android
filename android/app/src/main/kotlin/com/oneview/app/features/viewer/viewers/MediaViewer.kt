package com.oneview.app.features.viewer.viewers

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.util.Log
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.core.designsystem.OneViewErrorState
import com.oneview.app.engines.media.MediaDocumentSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun clock(ms: Int): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val tail = "%02d".format(seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:${"%02d".format(seconds / 60 % 60)}:$tail" else "${seconds / 60}:$tail"
}

/** Player for audio and video files with seeking, speed and repeat controls. */
@Composable
fun MediaViewer(
    session: MediaDocumentSession,
    showControls: Boolean,
    onOpenWithAnotherApp: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val extra = LocalOneViewColors.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var ready by remember(session) { mutableStateOf(false) }
    var failed by remember(session) { mutableStateOf(false) }
    var playing by remember(session) { mutableStateOf(false) }
    var position by remember(session) { mutableIntStateOf(0) }
    var duration by remember(session) { mutableIntStateOf(0) }
    var dragging by remember(session) { mutableStateOf<Float?>(null) }
    var speed by remember(session) { mutableFloatStateOf(1f) }
    var repeat by remember(session) { mutableStateOf(false) }
    var videoRatio by remember(session) { mutableFloatStateOf(16f / 9f) }

    var useVlc by remember(session) { mutableStateOf(false) }
    var hasPicture by remember(session) { mutableStateOf(session.isVideo) }
    // The video surface can be ready before or after the player is.
    var texture by remember(session) { mutableStateOf<Triple<SurfaceTexture, Int, Int>?>(null) }

    val attributes = remember {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }
    val expectsVideo = session.isVideo || session.metadata.category == com.oneview.app.core.model.DocumentCategory.VIDEO
    val player = remember(session, useVlc) { if (useVlc) VlcBackend(expectsVideo) else AndroidBackend(attributes, expectsVideo) }
    fun pause() {
        if (ready) player.pause()
        playing = false
    }
    val focus = remember(session) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
            .build()
    }
    fun play() {
        if (!ready || audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        player.start(speed)
        playing = true
    }
    fun seek(ms: Int) {
        if (!ready) return
        position = ms.coerceIn(0, duration)
        player.seek(position)
    }

    DisposableEffect(player) {
        player.onReady = { total ->
            duration = total
            val first = !ready
            ready = true
            // The length can arrive a second time, once the file is playing.
            if (first) {
                player.repeat(repeat)
                texture?.let { (t, w, h) -> player.attach(t, w, h) }
            }
            // Opening a song or video starts it, unless the user has already left the app.
            if (first && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) play()
        }
        player.onVideoSize = { w, h -> hasPicture = true; videoRatio = w.toFloat() / h }
        player.onFinished = { playing = false; position = duration }
        player.onFailed = { ready = false; playing = false; if (useVlc) failed = true else { hasPicture = expectsVideo; useVlc = true } }
        onDispose {
            ready = false
            player.release()
            audioManager.abandonAudioFocusRequest(focus)
        }
    }
    LaunchedEffect(player) {
        runCatching {
            withContext(Dispatchers.IO) { player.load(context, session.uri) }
            player.prepare()
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else { Log.w(TAG, "Player could not open the file", it); player.onFailed() } }
    }
    LaunchedEffect(playing) {
        var stuck = 0
        while (playing && ready) {
            if (dragging == null) position = player.position
            delay(250)
            // Android sometimes accepts a file it cannot decode and then stays at the start.
            if (!useVlc && player.position == 0) { if (++stuck > 12) { player.onFailed(); break } } else stuck = -1_000_000
        }
    }
    DisposableEffect(playing) {
        view.keepScreenOn = playing && hasPicture
        onDispose { view.keepScreenOn = false }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { pause() }

    val currentPlayer by rememberUpdatedState(player)

    if (failed) {
        OneViewErrorState(
            title = "Can't play this file",
            message = "This file is damaged, copy-protected, or uses an unknown audio or video format.",
            primaryLabel = "Open with another app",
            onPrimary = onOpenWithAnotherApp
        )
        return
    }

    Column(modifier = modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (hasPicture) Modifier.background(Color.Black) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            if (hasPicture) {
                AndroidView(
                    modifier = Modifier
                        // VLC keeps the proportions itself and must not be resized while it starts.
                        .then(if (useVlc) Modifier.fillMaxSize() else Modifier.aspectRatio(videoRatio))
                        .semantics { contentDescription = "Video picture" },
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(t: SurfaceTexture, width: Int, height: Int) {
                                    texture = Triple(t, width, height)
                                    if (ready) currentPlayer.attach(t, width, height)
                                }
                                override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
                                    texture = null
                                    currentPlayer.detach()
                                    return true
                                }
                                override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, width: Int, height: Int) {
                                    texture = Triple(t, width, height)
                                    currentPlayer.resize(width, height)
                                }
                                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                            }
                        }
                    }
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    val art = Modifier.size(220.dp).clip(RoundedCornerShape(24.dp))
                    if (session.cover != null) {
                        Image(session.cover.asImageBitmap(), contentDescription = "Album cover", contentScale = ContentScale.Crop, modifier = art)
                    } else {
                        Box(art.background(extra.elevatedSurface), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(96.dp))
                        }
                    }
                    Text(
                        text = session.title ?: session.metadata.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 20.dp)
                    )
                    listOfNotNull(session.artist, session.album).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = extra.secondaryText, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }

        if (showControls) {
            Column(modifier = Modifier.widthIn(max = 640.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Slider(
                    value = dragging ?: position.toFloat(),
                    onValueChange = { dragging = it },
                    onValueChangeFinished = { dragging?.let { seek(it.toInt()) }; dragging = null },
                    valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                    enabled = ready && duration > 0,
                    modifier = Modifier.semantics { contentDescription = "Playback position" }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(clock(dragging?.toInt() ?: position), style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                    Text(clock(duration), style = MaterialTheme.typography.bodySmall, color = extra.secondaryText)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        enabled = ready,
                        onClick = {
                            speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f }
                            if (playing) play()
                        },
                        modifier = Modifier.semantics { contentDescription = "Playback speed $speed" }
                    ) { Text("${speed.toString().removeSuffix(".0")}×") }
                    IconButton(enabled = ready, onClick = { seek(position - 10_000) }) {
                        Icon(Icons.Outlined.Replay10, contentDescription = "Back 10 seconds")
                    }
                    FilledIconButton(enabled = ready, onClick = { if (playing) pause() else play() }, modifier = Modifier.size(60.dp)) {
                        Icon(
                            if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(enabled = ready, onClick = { seek(position + 10_000) }) {
                        Icon(Icons.Outlined.Forward10, contentDescription = "Forward 10 seconds")
                    }
                    IconButton(enabled = ready, onClick = { repeat = !repeat; player.repeat(repeat) }) {
                        Icon(
                            Icons.Outlined.Repeat,
                            contentDescription = if (repeat) "Stop repeating" else "Repeat",
                            tint = if (repeat) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
