package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Effect colours that fit the photo. */
object PhotoColors {
  /** From the strongest colours under [path]. */
  fun under(photo: Bitmap, path: ArrowPath): List<String> {
    val side = min(photo.width, photo.height)
    val spread = (path.len * 0.12f).coerceIn(0.02f, 0.12f)
    val seen = ArrayList<IntArray>()
    for (p in path.pts) for (dx in -2..2) for (dy in -2..2) {
      val x = ((p.x + dx * spread / 2) * side).roundToInt()
      val y = ((p.y + dy * spread / 2) * side).roundToInt()
      if (x in 0 until photo.width && y in 0 until photo.height) seen += rgb(photo.getPixel(x, y))
    }
    if (seen.isEmpty()) return around(0x808080)
    // The strongest fifth: an average of everything is always a dull brown.
    val best = seen.sortedByDescending { c -> strength(c) }.take(max(1, seen.size / 5))
    return around((0..2).fold(0) { all, i -> all shl 8 or best.sumOf { it[i] } / best.size })
  }

  /** The three colours of an effect around one picked colour: a light core, the colour, a deep edge. */
  fun around(color: Int): List<String> {
    val c = rgb(color)
    val top = max(1, c.max())
    val mid = c.map { it * max(1f, 150f / top) }
    return listOf(mid.map { it + (255 - it) * 0.72f }, mid, mid.map { it * 0.5f }).map { l -> "#" + l.joinToString("") { "%02x".format(it.roundToInt().coerceIn(0, 255)) } }
  }

  private fun rgb(c: Int) = intArrayOf(c shr 16 and 255, c shr 8 and 255, c and 255)
  private fun strength(c: IntArray) = (c.max() - c.min()) * 2 + c.max()
}
