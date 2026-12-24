package io.github.rdilipkumar.livewallpapermaker.ui.editor

import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.Crop
import io.github.rdilipkumar.livewallpapermaker.engine.model.CropFrame
import io.github.rdilipkumar.livewallpapermaker.engine.model.CropFrame.Handle
import io.github.rdilipkumar.livewallpapermaker.ui.ChipRow
import io.github.rdilipkumar.livewallpapermaker.ui.Hint
import io.github.rdilipkumar.livewallpapermaker.ui.screenAspect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** A picture from early in the clip, but past its very start, which may be black. */
private fun earlyFrame(file: File, durationMs: Long): ImageBitmap? {
  val r = MediaMetadataRetriever()
  return try {
    r.setDataSource(file.path)
    // Past a fade-in, but near the start: prepared clips have one full picture, so a later moment takes long to reach.
    r.getScaledFrameAtTime(minOf(durationMs / 2, 1000L) * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1024, 1024)?.asImageBitmap()
  } catch (e: RuntimeException) {
    Log.w("LwmApp", "No picture to crop on for ${file.name}, showing an empty frame", e)
    null
  } finally {
    r.release()
  }
}

/** Choose the part of a clip that shows: drag the corners, the sides or the whole frame. */
@Composable
fun CropDialog(asset: Asset, file: File, initial: Crop, onDismiss: () -> Unit, onCrop: (Crop) -> Unit) {
  val context = LocalContext.current
  val screen = remember { screenAspect(context) }
  val shapes = listOf<Pair<String, Float?>>("Free" to null, "Screen" to screen, "Square" to 1f, "4:5" to 0.8f, "9:16" to 9f / 16f, "16:9" to 16f / 9f)
  val picture = asset.width.toFloat() / asset.height.coerceAtLeast(1)
  var crop by remember { mutableStateOf(initial) }
  var shape by remember { mutableStateOf(shapes[0]) }
  val frame by produceState<ImageBitmap?>(null, file.path) { value = withContext(Dispatchers.IO) { earlyFrame(file, asset.durationMs) } }

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Surface(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Crop", style = MaterialTheme.typography.titleLarge)
        ChipRow(shapes, shape, { it.first }, { s ->
          shape = s
          s.second?.let { crop = CropFrame.centred(it / picture) }
        })
        Canvas(
          Modifier.align(Alignment.CenterHorizontally).heightIn(max = 420.dp).aspectRatio(picture, matchHeightConstraintsFirst = picture < 1f)
            .semantics { contentDescription = "Crop frame" }
            .pointerInput(shape) {
              var start = crop
              var handle: Handle? = null
              var moved = Offset.Zero
              detectDragGestures(
                onDragStart = { pos ->
                  start = crop
                  moved = Offset.Zero
                  handle = handleAt(pos, crop, size, grab = 28.dp.toPx(), sides = shape.second == null)
                },
              ) { change, by ->
                change.consume()
                moved += by
                handle?.let { crop = CropFrame.drag(start, it, moved.x / size.width, moved.y / size.height, shape.second?.div(picture)) }
              }
            },
        ) { drawCrop(frame, crop) }
        Hint(
          "${(asset.width * crop.width).roundToInt()} × ${(asset.height * crop.height).roundToInt()} of ${asset.width} × ${asset.height}. " +
            "Drag the corners, the sides or the middle.",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
          TextButton(onClick = { crop = Crop(); shape = shapes[0] }) { Text("Whole picture") }
          TextButton(onClick = onDismiss) { Text("Cancel") }
          Button(onClick = { onCrop(crop) }) { Text("Crop") }
        }
      }
    }
  }
}

private fun rectOf(c: Crop, size: Size) = Rect(c.left * size.width, c.top * size.height, c.right * size.width, c.bottom * size.height)

private fun handleAt(pos: Offset, crop: Crop, size: IntSize, grab: Float, sides: Boolean): Handle? {
  val r = rectOf(crop, size.toSize())
  val corners = listOf(Handle.TOP_LEFT to r.topLeft, Handle.TOP_RIGHT to r.topRight, Handle.BOTTOM_LEFT to r.bottomLeft, Handle.BOTTOM_RIGHT to r.bottomRight)
  corners.minBy { (it.second - pos).getDistance() }.takeIf { (it.second - pos).getDistance() < grab }?.let { return it.first }
  val inX = pos.x in r.left..r.right
  val inY = pos.y in r.top..r.bottom
  return when {
    sides && inY && abs(pos.x - r.left) < grab -> Handle.LEFT
    sides && inY && abs(pos.x - r.right) < grab -> Handle.RIGHT
    sides && inX && abs(pos.y - r.top) < grab -> Handle.TOP
    sides && inX && abs(pos.y - r.bottom) < grab -> Handle.BOTTOM
    inX && inY -> Handle.MOVE
    else -> null
  }
}

private fun DrawScope.drawCrop(frame: ImageBitmap?, crop: Crop) {
  if (frame == null) drawRect(Color(0xFF2A2E3A)) else drawImage(frame, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
  val r = rectOf(crop, size)
  val dim = Color(0xB0000000)
  drawRect(dim, size = Size(size.width, r.top))
  drawRect(dim, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
  drawRect(dim, Offset(0f, r.top), Size(r.left, r.height))
  drawRect(dim, Offset(r.right, r.top), Size(size.width - r.right, r.height))
  drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
  for (c in listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)) drawCircle(Color.White, 8.dp.toPx(), c)
}
