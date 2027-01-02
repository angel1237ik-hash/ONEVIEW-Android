package com.oneview.app.features.viewer.viewers

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.oneview.app.core.designsystem.LocalOneViewColors
import com.oneview.app.engines.extra.MeshDocumentSession
import com.oneview.app.engines.extra.MeshRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

private const val START_YAW = -0.6f
private const val START_PITCH = 0.45f

/** Turn a 3D model with one finger and zoom with two. */
@Composable
fun MeshViewer(session: MeshDocumentSession, showControls: Boolean, modifier: Modifier = Modifier) {
    val renderer = remember(session) { MeshRenderer(session.mesh) }
    val background = MaterialTheme.colorScheme.background.toArgb()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var yaw by remember(session) { mutableFloatStateOf(START_YAW) }
    var pitch by remember(session) { mutableFloatStateOf(START_PITCH) }
    var zoom by remember(session) { mutableFloatStateOf(1f) }
    var frame by remember(session) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(session, background) {
        // Only the newest position is drawn, so turning stays smooth with detailed models.
        snapshotFlow { listOf(size.width.toFloat(), size.height.toFloat(), yaw, pitch, zoom) }.conflate().collect { (w, h, y, p, z) ->
            if (w < 1 || h < 1) return@collect
            val shrink = minOf(1f, 900f / maxOf(w, h))
            val width = (w * shrink).toInt().coerceAtLeast(1)
            val height = (h * shrink).toInt().coerceAtLeast(1)
            frame = withContext(Dispatchers.Default) {
                Bitmap.createBitmap(renderer.render(width, height, y, p, z, background), width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(session) {
                detectTransformGestures { _, pan, change, _ ->
                    yaw += pan.x * 0.005f
                    pitch = (pitch + pan.y * 0.005f).coerceIn(-1.55f, 1.55f)
                    zoom = (zoom * change).coerceIn(0.3f, 12f)
                }
            }
    ) {
        frame?.let { Image(it, contentDescription = "3D model", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        if (showControls) {
            Text(
                "${session.mesh.triangleCount} triangles · drag to turn, pinch to zoom",
                style = MaterialTheme.typography.bodySmall,
                color = LocalOneViewColors.current.secondaryText,
                modifier = Modifier.align(Alignment.BottomStart).padding(20.dp)
            )
            FilledTonalIconButton(
                onClick = { yaw = START_YAW; pitch = START_PITCH; zoom = 1f },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            ) { Icon(Icons.Outlined.CenterFocusStrong, contentDescription = "Reset view") }
        }
    }
}
