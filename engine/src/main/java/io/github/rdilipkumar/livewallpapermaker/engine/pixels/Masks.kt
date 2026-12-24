package io.github.rdilipkumar.livewallpapermaker.engine.pixels

import kotlin.math.max
import kotlin.math.min

/** A changed area, inclusive-exclusive: [l, r) x [t, b). Empty when r <= l. */
class MaskRect(var l: Int = Int.MAX_VALUE, var t: Int = Int.MAX_VALUE, var r: Int = Int.MIN_VALUE, var b: Int = Int.MIN_VALUE) {
  val isEmpty: Boolean get() = r <= l || b <= t
  fun add(l2: Int, t2: Int, r2: Int, b2: Int) {
    l = min(l, l2); t = min(t, t2); r = max(r, r2); b = max(b, b2)
  }
}

/** What both the player and the photo editor need to know about a mask (one byte per pixel, 0..255). */
object Masks {

  /** Bounding box of values above [threshold], or null. */
  fun bounds(m: ByteArray, w: Int, h: Int, threshold: Int = 8): MaskRect? {
    val r = MaskRect()
    for (y in 0 until h) {
      val row = y * w
      for (x in 0 until w) if (m[row + x].toInt() and 0xFF > threshold) r.add(x, y, x + 1, y + 1)
    }
    return if (r.isEmpty) null else r
  }

  /** Nearest-neighbour resize. */
  fun resize(src: ByteArray, w: Int, h: Int, nw: Int, nh: Int): ByteArray {
    if (nw == w && nh == h) return src.copyOf()
    val out = ByteArray(nw * nh)
    for (y in 0 until nh) {
      val sy = min(h - 1, ((y + 0.5f) * h / nh).toInt())
      for (x in 0 until nw) out[y * nw + x] = src[sy * w + min(w - 1, ((x + 0.5f) * w / nw).toInt())]
    }
    return out
  }
}
