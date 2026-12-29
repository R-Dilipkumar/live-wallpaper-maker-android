package io.github.rdilipkumar.livewallpapermaker.engine.effects

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Distance to the person's outline in shares of the picture's short side: below 0 inside, above 0 outside. */
class OutlineMap private constructor(val w: Int, val h: Int, val data: FloatArray) {

  fun at(p: Pt): Float {
    val s = min(w, h)
    return data[(p.y * s).roundToInt().coerceIn(0, h - 1) * w + (p.x * s).roundToInt().coerceIn(0, w - 1)]
  }

  companion object {
    /** Width the masks are reduced to: enough for a soft outline, quick to compute. */
    const val WIDTH = 288
    private const val FAR = 1e12

    /** [mask] is 0..255 with the subject bright; null when nothing or everything is marked. */
    fun from(mask: ByteArray, w: Int, h: Int): OutlineMap? {
      val inside = BooleanArray(w * h) { (mask[it].toInt() and 0xFF) > 127 }
      if (inside.none { it } || inside.all { it }) return null
      val out = squared(w, h) { inside[it] }
      val inn = squared(w, h) { !inside[it] }
      val s = min(w, h)
      return OutlineMap(w, h, FloatArray(w * h) { ((sqrt(out[it]) - sqrt(inn[it])) / s).toFloat() })
    }

    /** Exact squared distance to the nearest marked pixel (Felzenszwalb and Huttenlocher). */
    private fun squared(w: Int, h: Int, marked: (Int) -> Boolean): DoubleArray {
      val d = DoubleArray(w * h) { if (marked(it)) 0.0 else FAR }
      val n = max(w, h)
      val v = IntArray(n)
      val z = DoubleArray(n + 1)
      val g = DoubleArray(n)
      fun line(offset: Int, step: Int, len: Int) {
        for (q in 0 until len) g[q] = d[offset + q * step]
        var k = 0
        v[0] = 0
        z[0] = -1e20
        z[1] = 1e20
        for (q in 1 until len) {
          var s: Double
          while (true) {
            val r = v[k]
            s = (g[q] + q.toDouble() * q - g[r] - r.toDouble() * r) / (2.0 * q - 2.0 * r)
            if (s > z[k] || k == 0) break
            k--
          }
          k++
          v[k] = q
          z[k] = s
          z[k + 1] = 1e20
        }
        k = 0
        for (q in 0 until len) {
          while (z[k + 1] < q) k++
          val r = v[k]
          d[offset + q * step] = (q - r).toDouble() * (q - r) + g[r]
        }
      }
      for (x in 0 until w) line(x, w, h)
      for (y in 0 until h) line(y * w, 1, w)
      return d
    }
  }
}
