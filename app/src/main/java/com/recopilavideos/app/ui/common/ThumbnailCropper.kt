package com.recopilavideos.app.ui.common

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.recopilavideos.app.importer.CropRect
import com.recopilavideos.app.importer.VideoImporter
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt


/**
 * Elige una imagen como miniatura: si no tiene el formato recomendado por YouTube (16:9) o
 * supera 1280×720, abre un editor para encuadrarla; si no, la guarda directamente.
 *
 * @param onSaved recibe la ruta del JPEG guardado (copia local de la app).
 */
@Composable
fun ThumbnailPickerFlow(
    uri: Uri?,
    importer: VideoImporter,
    onSaved: (String) -> Unit,
    onError: (String) -> Unit,
    onFinished: () -> Unit,
) {
    if (uri == null) return
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var saving by remember(uri) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(uri) {
        try {
            val bmp = importer.loadImageForCrop(uri)
            if (VideoImporter.needsCrop(bmp.width, bmp.height)) {
                bitmap = bmp
            } else {
                onSaved(importer.saveThumbnail(bmp, null))
                onFinished()
            }
        } catch (e: Exception) {
            onError(e.message ?: "No se pudo abrir la imagen.")
            onFinished()
        }
    }

    val bmp = bitmap ?: return
    ThumbnailCropDialog(
        bitmap = bmp,
        saving = saving,
        onCancel = onFinished,
        onConfirm = { rect ->
            saving = true
            scope.launch {
                try {
                    onSaved(importer.saveThumbnail(bmp, rect))
                } catch (e: Exception) {
                    onError(e.message ?: "No se pudo guardar la miniatura.")
                } finally {
                    onFinished()
                }
            }
        }
    )
}

@Composable
private fun ThumbnailCropDialog(
    bitmap: Bitmap,
    saving: Boolean,
    onCancel: () -> Unit,
    onConfirm: (CropRect) -> Unit,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val bw = bitmap.width.toFloat()
    val bh = bitmap.height.toFloat()
    var frame by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var initialized by remember { mutableStateOf(false) }

    // Escala mínima para que la imagen cubra todo el marco 16:9.
    fun baseScale(): Float = if (frame.width == 0) 1f else max(frame.width / bw, frame.height / bh)
    fun clamp(o: Offset, z: Float): Offset {
        val s = baseScale() * z
        val minX = frame.width - bw * s
        val minY = frame.height - bh * s
        return Offset(o.x.coerceIn(minOf(minX, 0f), 0f), o.y.coerceIn(minOf(minY, 0f), 0f))
    }
    fun center() {
        val s = baseScale()
        zoom = 1f
        offset = Offset((frame.width - bw * s) / 2f, (frame.height - bh * s) / 2f)
    }

    val confirm: () -> Unit = {
        val s = baseScale() * zoom
        val left = (-offset.x / s).roundToInt().coerceIn(0, bitmap.width - 1)
        val top = (-offset.y / s).roundToInt().coerceIn(0, bitmap.height - 1)
        val w = (frame.width / s).roundToInt().coerceIn(1, bitmap.width - left)
        val h = (frame.height / s).roundToInt().coerceIn(1, bitmap.height - top)
        onConfirm(CropRect(left, top, w, h))
    }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF111111)).statusBarsPadding().navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, "Cancelar", tint = Color.White) }
                Text("Recortar miniatura", style = MaterialTheme.typography.titleLarge, color = Color.White,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = ::center) { Icon(Icons.Outlined.RestartAlt, "Restablecer", tint = Color.White) }
                Button(onClick = confirm, enabled = !saving && frame.width > 0) {
                    if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    else Text("Usar")
                }
            }
            Text(
                "Mueve la imagen con un dedo y amplíala con dos para elegir el encuadre. " +
                    "Se guardará en 16:9 (1280×720), el formato recomendado por YouTube.",
                color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth().aspectRatio(16f / 9f)
                        .clipToBounds()
                        .border(2.dp, Color.White)
                        .onSizeChanged { size ->
                            frame = size
                            if (!initialized && size.width > 0) { center(); initialized = true }
                        }
                        .pointerInput(bitmap) {
                            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                val oldScale = baseScale() * zoom
                                val newZoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                                val newScale = baseScale() * newZoom
                                // Zoom centrado en el punto entre los dedos.
                                val focus = (centroid - offset) / oldScale
                                val moved = centroid - focus * newScale + pan
                                zoom = newZoom
                                offset = clamp(moved, newZoom)
                            }
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val s = baseScale() * zoom
                        drawImage(
                            image,
                            dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt()),
                            dstSize = IntSize((bw * s).roundToInt(), (bh * s).roundToInt())
                        )
                        // Guías de tercios para ayudar a encuadrar.
                        val line = Color.White.copy(alpha = 0.35f)
                        for (i in 1..2) {
                            drawLine(line, Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1.5f)
                            drawLine(line, Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1.5f)
                        }
                    }
                }
            }
            Text(
                "Imagen original: ${bitmap.width}×${bitmap.height} px",
                color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium
            )
        }
    }
}
