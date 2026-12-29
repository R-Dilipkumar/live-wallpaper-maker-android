package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.exp

/** Smooths paper texture and noise and leaves lines and edges alone. */
internal object FineGrain {
  private const val REACH = 2

  /** Averages each pixel with neighbours that differ by little ([strength] of 255); a clear edge differs by more and stays. */
  fun soften(photo: Bitmap, strength: Int): Bitmap {
    val w = photo.width
    val h = photo.height
    val from = IntArray(w * h).also { photo.getPixels(it, 0, w, 0, 0, w, h) }
    val to = IntArray(w * h)
    val near = FloatArray(256 * 3) { d -> exp(-(d / 3f) * (d / 3f) / (2f * strength * strength)) }
    for (y in 0 until h) for (x in 0 until w) {
      val c = from[y * w + x]
      var r = 0f
      var g = 0f
      var b = 0f
      var sum = 0f
      for (dy in -REACH..REACH) {
        val row = (y + dy).coerceIn(0, h - 1) * w
        for (dx in -REACH..REACH) {
          val n = from[row + (x + dx).coerceIn(0, w - 1)]
          val k = near[abs((n shr 16 and 255) - (c shr 16 and 255)) + abs((n shr 8 and 255) - (c shr 8 and 255)) + abs((n and 255) - (c and 255))]
          r += k * (n shr 16 and 255)
          g += k * (n shr 8 and 255)
          b += k * (n and 255)
          sum += k
        }
      }
      to[y * w + x] = (c and (0xFF shl 24)) or ((r / sum + 0.5f).toInt() shl 16) or ((g / sum + 0.5f).toInt() shl 8) or (b / sum + 0.5f).toInt()
    }
    return Bitmap.createBitmap(to, w, h, Bitmap.Config.ARGB_8888)
  }
}
