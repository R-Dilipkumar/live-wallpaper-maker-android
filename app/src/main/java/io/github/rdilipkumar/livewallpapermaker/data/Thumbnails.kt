package io.github.rdilipkumar.livewallpapermaker.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** The small pictures shown in the layer list. */
object Thumbnails {
  private const val SIDE = 240f

  fun file(storage: StorageLayout, assetId: String): File = File(storage.assetsDir, ProjectRepository.thumbName(assetId))

  fun write(storage: StorageLayout, assetId: String, picture: Bitmap) {
    val s = SIDE / max(picture.width, picture.height)
    val w = max(1, (picture.width * s).roundToInt())
    val h = max(1, (picture.height * s).roundToInt())
    // Thumbnails are JPEGs; put see-through pictures on the app's dark grey instead of black.
    val thumb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(thumb).apply {
      drawColor(0xFF2A2E3A.toInt())
      drawBitmap(picture, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    try {
      thumb.saveTo(file(storage, assetId), Bitmap.CompressFormat.JPEG, 85)
    } finally {
      thumb.recycle()
    }
  }
}
