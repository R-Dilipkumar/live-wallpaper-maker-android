package io.github.rdilipkumar.livewallpapermaker.engine.creator

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Picture-editing maths on plain arrays (no Android), used by the photo editor.
 * A mask is a ByteArray with one byte per pixel: 0 = not chosen / see-through, 255 = chosen / visible.
 * Pixels are ARGB ints. Every function works on whole arrays of size w * h.
 */
object MaskOps {

  fun v(m: ByteArray, i: Int): Int = m[i].toInt() and 0xFF

  /** A changed area, inclusive-exclusive: [l, r) x [t, b). Empty when r <= l. */
  class Rect(var l: Int = Int.MAX_VALUE, var t: Int = Int.MAX_VALUE, var r: Int = Int.MIN_VALUE, var b: Int = Int.MIN_VALUE) {
    val isEmpty: Boolean get() = r <= l || b <= t
    fun add(l2: Int, t2: Int, r2: Int, b2: Int) {
      l = min(l, l2); t = min(t, t2); r = max(r, r2); b = max(b, b2)
    }
  }

  // ---------------- Painting ----------------

  /**
   * One round brush dab at ([cx], [cy]). [hardness] 1 = crisp edge, 0 = soft all the way.
   * [add] raises values towards 255 (paint in), otherwise lowers them towards 0 (paint out).
   * Values only ever move one way during a dab, so going over the same spot doesn't build up.
   */
  fun dab(m: ByteArray, w: Int, h: Int, cx: Float, cy: Float, radius: Float, hardness: Float, add: Boolean, changed: Rect? = null) {
    val r = max(0.5f, radius)
    val x0 = max(0, floor(cx - r).toInt())
    val x1 = min(w - 1, ceil(cx + r).toInt())
    val y0 = max(0, floor(cy - r).toInt())
    val y1 = min(h - 1, ceil(cy + r).toInt())
    if (x0 > x1 || y0 > y1) return
    val inner = r * hardness.coerceIn(0f, 1f)
    for (y in y0..y1) {
      val dy = y + 0.5f - cy
      for (x in x0..x1) {
        val dx = x + 0.5f - cx
        val d = sqrt(dx * dx + dy * dy)
        if (d >= r) continue
        var s = if (d <= inner) 1f else 1f - (d - inner) / max(0.001f, r - inner)
        s = s * s * (3f - 2f * s)
        val i = y * w + x
        val old = v(m, i)
        val target = (s * 255f).roundToInt()
        val nv = if (add) max(old, target) else min(old, 255 - target)
        if (nv != old) m[i] = nv.toByte()
      }
    }
    changed?.add(x0, y0, x1 + 1, y1 + 1)
  }

  /** Dabs along a line, close enough together to look like one smooth stroke. */
  fun line(m: ByteArray, w: Int, h: Int, x0: Float, y0: Float, x1: Float, y1: Float, radius: Float, hardness: Float, add: Boolean, changed: Rect? = null) {
    val len = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))
    val step = max(0.5f, radius * 0.25f)
    val n = max(1, ceil(len / step).toInt())
    for (k in 0..n) {
      val t = k.toFloat() / n
      dab(m, w, h, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, radius, hardness, add, changed)
    }
  }

  /**
   * Fills the inside of a drawn outline ([pts] = x0, y0, x1, y1, ...; closed automatically).
   * Edges are smoothed with 4 samples per pixel row. [add] true selects the inside, false removes it.
   */
  fun polygon(m: ByteArray, w: Int, h: Int, pts: FloatArray, add: Boolean, changed: Rect? = null) {
    val n = pts.size / 2
    if (n < 3) return
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (k in 0 until n) { minY = min(minY, pts[k * 2 + 1]); maxY = max(maxY, pts[k * 2 + 1]) }
    val y0 = max(0, floor(minY).toInt())
    val y1 = min(h - 1, ceil(maxY).toInt())
    val cover = FloatArray(w)
    val xs = FloatArray(n)
    var rl = Int.MAX_VALUE
    var rr = Int.MIN_VALUE
    for (y in y0..y1) {
      cover.fill(0f)
      var any = false
      for (sub in 0 until 4) {
        val sy = y + (sub + 0.5f) / 4f
        var cnt = 0
        for (k in 0 until n) {
          val ax = pts[k * 2]; val ay = pts[k * 2 + 1]
          val bx = pts[((k + 1) % n) * 2]; val by = pts[((k + 1) % n) * 2 + 1]
          if ((ay <= sy && by > sy) || (by <= sy && ay > sy)) {
            xs[cnt++] = ax + (sy - ay) / (by - ay) * (bx - ax)
          }
        }
        if (cnt < 2) continue
        java.util.Arrays.sort(xs, 0, cnt)
        var k = 0
        while (k + 1 < cnt) {
          val a = xs[k].coerceIn(0f, w.toFloat())
          val b = xs[k + 1].coerceIn(0f, w.toFloat())
          k += 2
          if (b <= a) continue
          any = true
          val ia = floor(a).toInt()
          val ib = min(w - 1, floor(b).toInt())
          for (x in ia..ib) {
            val lo = max(a, x.toFloat())
            val hi = min(b, x + 1f)
            if (hi > lo) cover[x] += (hi - lo) * 0.25f
          }
          rl = min(rl, ia); rr = max(rr, ib + 1)
        }
      }
      if (!any) continue
      val row = y * w
      for (x in 0 until w) {
        val c = cover[x]
        if (c <= 0f) continue
        val target = (c.coerceAtMost(1f) * 255f).roundToInt()
        val old = v(m, row + x)
        m[row + x] = (if (add) max(old, target) else min(old, 255 - target)).toByte()
      }
    }
    if (rl < rr) changed?.add(rl, y0, rr, y1 + 1)
  }

  // ---------------- Picking by colour ----------------

  /** Colour difference 0..1 (weighted for how eyes see it). */
  fun colorDistance(a: Int, b: Int): Float {
    val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
    val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
    val db = (a and 0xFF) - (b and 0xFF)
    return sqrt((2f * dr * dr + 4f * dg * dg + 3f * db * db) / 9f) / 255f
  }

  /**
   * "Magic wand": everything close in colour to the pixel at ([x], [y]). [tolerance] 0..1.
   * With [connected] only the area touching that pixel is taken; otherwise that colour everywhere.
   * Colours just past the tolerance get a soft edge.
   */
  fun wand(pixels: IntArray, w: Int, h: Int, x: Int, y: Int, tolerance: Float, connected: Boolean): ByteArray {
    val out = ByteArray(w * h)
    if (x !in 0 until w || y !in 0 until h) return out
    val seed = pixels[y * w + x]
    val tol = tolerance.coerceIn(0.005f, 1f)
    val soft = tol * 0.35f + 0.01f
    fun amount(i: Int): Int {
      val d = colorDistance(pixels[i], seed)
      return when {
        d <= tol -> 255
        d >= tol + soft -> 0
        else -> ((1f - (d - tol) / soft) * 255f).roundToInt()
      }
    }
    if (!connected) {
      for (i in out.indices) out[i] = amount(i).toByte()
      return out
    }
    // Flood fill from the seed through pixels inside the tolerance; soft-edge pixels are taken but not spread from.
    val visited = BooleanArray(w * h)
    val queue = IntArray(w * h)
    var head = 0
    var tail = 0
    val start = y * w + x
    queue[tail++] = start
    visited[start] = true
    while (head < tail) {
      val i = queue[head++]
      val a = amount(i)
      out[i] = a.toByte()
      if (a < 255) continue
      val px = i % w
      val py = i / w
      if (px > 0 && !visited[i - 1]) { visited[i - 1] = true; queue[tail++] = i - 1 }
      if (px < w - 1 && !visited[i + 1]) { visited[i + 1] = true; queue[tail++] = i + 1 }
      if (py > 0 && !visited[i - w]) { visited[i - w] = true; queue[tail++] = i - w }
      if (py < h - 1 && !visited[i + w]) { visited[i + w] = true; queue[tail++] = i + w }
    }
    return out
  }

  // ---------------- Combining ----------------

  /** out = max(a, b) */
  fun union(a: ByteArray, b: ByteArray) { for (i in a.indices) if (v(b, i) > v(a, i)) a[i] = b[i] }

  /** a = min(a, 255 - b) */
  fun subtract(a: ByteArray, b: ByteArray) { for (i in a.indices) { val nv = min(v(a, i), 255 - v(b, i)); a[i] = nv.toByte() } }

  /** a = min(a, b) */
  fun intersect(a: ByteArray, b: ByteArray) { for (i in a.indices) if (v(b, i) < v(a, i)) a[i] = b[i] }

  fun invert(a: ByteArray) { for (i in a.indices) a[i] = (255 - v(a, i)).toByte() }

  fun isEmpty(m: ByteArray, threshold: Int = 8): Boolean = m.none { (it.toInt() and 0xFF) > threshold }

  fun isFull(m: ByteArray): Boolean = m.all { it == 255.toByte() }

  /** Bounding box of values above [threshold], or null. */
  fun bounds(m: ByteArray, w: Int, h: Int, threshold: Int = 8): Rect? {
    val r = Rect()
    for (y in 0 until h) {
      val row = y * w
      for (x in 0 until w) if (v(m, row + x) > threshold) { r.add(x, y, x + 1, y + 1) }
    }
    return if (r.isEmpty) null else r
  }

  // ---------------- Edges ----------------

  /** Soft blur of a mask (three box blurs ~ a Gaussian with this [radius]). */
  fun blur(m: ByteArray, w: Int, h: Int, radius: Float): ByteArray {
    if (radius < 0.5f) return m.copyOf()
    val r = max(1, (radius / 1.7f).roundToInt())
    var a = IntArray(m.size) { v(m, it) }
    var b = IntArray(m.size)
    repeat(3) {
      boxH(a, b, w, h, r)
      boxV(b, a, w, h, r)
    }
    return ByteArray(m.size) { a[it].coerceIn(0, 255).toByte() }
  }

  private fun boxH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (y in 0 until h) {
      val row = y * w
      var sum = 0
      for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
      for (x in 0 until w) {
        dst[row + x] = (sum + div / 2) / div
        sum += src[row + min(w - 1, x + r + 1)] - src[row + max(0, x - r)]
      }
    }
  }

  private fun boxV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (x in 0 until w) {
      var sum = 0
      for (k in -r..r) sum += src[k.coerceIn(0, h - 1) * w + x]
      for (y in 0 until h) {
        dst[y * w + x] = (sum + div / 2) / div
        sum += src[min(h - 1, y + r + 1) * w + x] - src[max(0, y - r) * w + x]
      }
    }
  }

  /**
   * Moves the edge outwards ([px] > 0) or inwards ([px] < 0) by that many pixels, measured as a true circle.
   * Soft edges that are already there are kept where possible.
   */
  fun growShrink(m: ByteArray, w: Int, h: Int, px: Float): ByteArray {
    if (abs(px) < 0.25f) return m.copyOf()
    val grow = px > 0f
    // Distance from every pixel to the nearest "inside" (grow) or "outside" (shrink) pixel.
    val dist = distance(w, h) { i -> if (grow) v(m, i) >= 128 else v(m, i) < 128 }
    val r = abs(px)
    val out = ByteArray(m.size)
    for (i in out.indices) {
      val d = sqrt(dist[i])
      // 1 px smooth transition at the new edge.
      val k = (r + 0.5f - d).coerceIn(0f, 1f)
      val o = v(m, i)
      out[i] = if (grow) max(o, (k * 255f).roundToInt()).toByte() else min(o, ((1f - k) * 255f).roundToInt()).toByte()
    }
    return out
  }

  /** Smooths jagged, stair-step edges while keeping them fairly crisp. */
  fun smooth(m: ByteArray, w: Int, h: Int, radius: Float = 2.5f): ByteArray {
    val b = blur(m, w, h, radius)
    for (i in b.indices) {
      val t = (v(b, i) / 255f - 0.3f) / 0.4f
      val c = t.coerceIn(0f, 1f)
      b[i] = (c * c * (3f - 2f * c) * 255f).roundToInt().toByte()
    }
    return b
  }

  /**
   * Squared distance from every pixel to the nearest pixel where [inside] is true (exact Euclidean,
   * Felzenszwalb & Huttenlocher). Pixels with no inside pixel at all get a huge value.
   */
  fun distance(w: Int, h: Int, inside: (Int) -> Boolean): FloatArray {
    val inf = 1e12f
    val d = FloatArray(w * h) { if (inside(it)) 0f else inf }
    val n = max(w, h)
    val f = FloatArray(n)
    val out = FloatArray(n)
    val vIdx = IntArray(n)
    val z = FloatArray(n + 1)
    for (x in 0 until w) {
      for (y in 0 until h) f[y] = d[y * w + x]
      edt1d(f, h, out, vIdx, z)
      for (y in 0 until h) d[y * w + x] = out[y]
    }
    for (y in 0 until h) {
      val row = y * w
      for (x in 0 until w) f[x] = d[row + x]
      edt1d(f, w, out, vIdx, z)
      for (x in 0 until w) d[row + x] = out[x]
    }
    return d
  }

  private fun edt1d(f: FloatArray, n: Int, d: FloatArray, v: IntArray, z: FloatArray) {
    var k = 0
    v[0] = 0
    z[0] = -Float.MAX_VALUE
    z[1] = Float.MAX_VALUE
    for (q in 1 until n) {
      var s: Float
      while (true) {
        val p = v[k]
        s = ((f[q] + q.toFloat() * q) - (f[p] + p.toFloat() * p)) / (2f * q - 2f * p)
        if (s <= z[k] && k > 0) k-- else break
      }
      if (s <= z[k]) {
        // k == 0 and the new parabola wins everywhere.
        v[0] = q
        z[0] = -Float.MAX_VALUE
        z[1] = Float.MAX_VALUE
        continue
      }
      k++
      v[k] = q
      z[k] = s
      z[k + 1] = Float.MAX_VALUE
    }
    k = 0
    for (q in 0 until n) {
      while (z[k + 1] < q) k++
      val dq = (q - v[k]).toFloat()
      d[q] = dq * dq + f[v[k]]
    }
  }

  /**
   * "Snap edges to the picture": a guided filter that lets the soft edge of [mask] follow the
   * brightness edges in [pixels] (hair, fur, fuzzy outlines). Runs on a smaller copy to stay fast,
   * then is applied at full size. Only the area near the edge changes.
   */
  fun snapToPicture(pixels: IntArray, mask: ByteArray, w: Int, h: Int, radiusPx: Float = 8f, eps: Float = 0.0009f): ByteArray {
    val s = max(1, ceil(max(w, h) / 900f).toInt())
    val sw = max(1, w / s)
    val sh = max(1, h / s)
    val n = sw * sh
    val gI = FloatArray(n)
    val gP = FloatArray(n)
    // Box-average down to the small size.
    for (y in 0 until sh) for (x in 0 until sw) {
      var si = 0f; var sp = 0f; var c = 0
      for (yy in y * s until min(h, y * s + s)) for (xx in x * s until min(w, x * s + s)) {
        val i = yy * w + xx
        si += luma(pixels[i]); sp += v(mask, i) / 255f; c++
      }
      gI[y * sw + x] = si / c
      gP[y * sw + x] = sp / c
    }
    val r = max(1, (radiusPx / s).roundToInt())
    val meanI = boxF(gI, sw, sh, r)
    val meanP = boxF(gP, sw, sh, r)
    val corrI = boxF(FloatArray(n) { gI[it] * gI[it] }, sw, sh, r)
    val corrIP = boxF(FloatArray(n) { gI[it] * gP[it] }, sw, sh, r)
    val a = FloatArray(n)
    val b = FloatArray(n)
    for (i in 0 until n) {
      val varI = corrI[i] - meanI[i] * meanI[i]
      val cov = corrIP[i] - meanI[i] * meanP[i]
      a[i] = cov / (varI + eps)
      b[i] = meanP[i] - a[i] * meanI[i]
    }
    val ma = boxF(a, sw, sh, r)
    val mb = boxF(b, sw, sh, r)
    // Only touch pixels near the current edge (within the filter size).
    val band = blur(mask, w, h, radiusPx * 1.5f)
    val out = mask.copyOf()
    for (y in 0 until h) {
      val fy = ((y + 0.5f) / s - 0.5f).coerceIn(0f, (sh - 1).toFloat())
      val y0 = fy.toInt(); val y1 = min(sh - 1, y0 + 1); val ty = fy - y0
      for (x in 0 until w) {
        val i = y * w + x
        val bv = v(band, i)
        if (bv < 3 || bv > 252) continue
        val fx = ((x + 0.5f) / s - 0.5f).coerceIn(0f, (sw - 1).toFloat())
        val x0 = fx.toInt(); val x1 = min(sw - 1, x0 + 1); val tx = fx - x0
        fun bil(g: FloatArray) = (g[y0 * sw + x0] * (1 - tx) + g[y0 * sw + x1] * tx) * (1 - ty) + (g[y1 * sw + x0] * (1 - tx) + g[y1 * sw + x1] * tx) * ty
        val q = bil(ma) * luma(pixels[i]) + bil(mb)
        out[i] = (q.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
      }
    }
    return out
  }

  private fun luma(c: Int): Float = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f

  private fun boxF(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
    val tmp = FloatArray(src.size)
    val out = FloatArray(src.size)
    for (y in 0 until h) {
      val row = y * w
      var sum = 0f; var cnt = 0
      for (k in 0..min(r, w - 1)) { sum += src[row + k]; cnt++ }
      for (x in 0 until w) {
        tmp[row + x] = sum / cnt
        val add = x + r + 1
        val rem = x - r
        if (add < w) { sum += src[row + add]; cnt++ }
        if (rem >= 0) { sum -= src[row + rem]; cnt-- }
      }
    }
    for (x in 0 until w) {
      var sum = 0f; var cnt = 0
      for (k in 0..min(r, h - 1)) { sum += tmp[k * w + x]; cnt++ }
      for (y in 0 until h) {
        out[y * w + x] = sum / cnt
        val add = y + r + 1
        val rem = y - r
        if (add < h) { sum += tmp[add * w + x]; cnt++ }
        if (rem >= 0) { sum -= tmp[rem * w + x]; cnt-- }
      }
    }
    return out
  }

  /**
   * "Clean edge colours": cut-outs from a dark (or bright) background keep a thin halo of it in their
   * soft edge. Each edge pixel takes the colour of the nearest solid pixel inside the shape instead.
   * [pixels] is changed in place; [reach] limits how far from the solid part this looks.
   */
  fun cleanEdgeColours(pixels: IntArray, mask: ByteArray, w: Int, h: Int, reach: Int = 24) {
    // Work only on the box around the soft edge (plus [reach]) to keep memory small on big photos.
    val box = Rect()
    for (y in 0 until h) for (x in 0 until w) {
      val a = v(mask, y * w + x)
      if (a in 1..244) box.add(x, y, x + 1, y + 1)
    }
    if (box.isEmpty) return
    val bl = max(0, box.l - reach); val bt = max(0, box.t - reach)
    val bw = min(w, box.r + reach) - bl; val bh = min(h, box.b + reach) - bt
    val n = bw * bh
    val src = IntArray(n) { -1 } // nearest solid pixel, as a box index
    val depth = ByteArray(n)
    val queue = IntArray(n)
    var head = 0
    var tail = 0
    for (y in 0 until bh) for (x in 0 until bw) {
      val j = y * bw + x
      if (v(mask, (y + bt) * w + x + bl) >= 245) { src[j] = j; queue[tail++] = j }
    }
    while (head < tail) {
      val i = queue[head++]
      val d = depth[i].toInt() and 0xFF
      if (d >= reach) continue
      val x = i % bw
      val y = i / bw
      for (k in 0 until 4) {
        val j = when (k) {
          0 -> if (x > 0) i - 1 else -1
          1 -> if (x < bw - 1) i + 1 else -1
          2 -> if (y > 0) i - bw else -1
          else -> if (y < bh - 1) i + bw else -1
        }
        if (j < 0 || src[j] >= 0) continue
        src[j] = src[i]
        depth[j] = (d + 1).toByte()
        queue[tail++] = j
      }
    }
    for (j in 0 until n) {
      val s = src[j]
      if (s < 0 || s == j) continue
      val gi = (j / bw + bt) * w + j % bw + bl
      val a = v(mask, gi)
      if (a in 1..244) {
        val gs = (s / bw + bt) * w + s % bw + bl
        pixels[gi] = (pixels[gi] and 0xFF000000.toInt()) or (pixels[gs] and 0x00FFFFFF)
      }
    }
  }

  // ---------------- Filling ----------------

  /**
   * Fills the area where [hole] > 127 from its surroundings (removes objects, fills the gap a cut-out
   * leaves). Works on a small copy for speed and smoothness, then blends it into the hole at full size.
   */
  fun fillHole(pixels: IntArray, w: Int, h: Int, hole: ByteArray, smallSide: Int = 480) {
    val holeB = BooleanArray(w * h) { v(hole, it) > 127 }
    if (holeB.none { it }) return
    val s = min(1f, smallSide.toFloat() / max(w, h))
    val sw = max(8, (w * s).roundToInt())
    val sh = max(8, (h * s).roundToInt())
    val small = Resample.down(pixels, w, h, sw, sh)
    val smallHole = BooleanArray(sw * sh)
    for (y in 0 until sh) for (x in 0 until sw) {
      val x0 = x * w / sw; val x1 = max(x0 + 1, (x + 1) * w / sw)
      val y0 = y * h / sh; val y1 = max(y0 + 1, (y + 1) * h / sh)
      var any = false
      loop@ for (yy in y0 until min(h, y1)) for (xx in x0 until min(w, x1)) if (holeB[yy * w + xx]) { any = true; break@loop }
      smallHole[y * sw + x] = any
    }
    Inpaint.fill(small, sw, sh, Inpaint.dilate(smallHole, sw, sh, 1))
    val big = Resample.up(small, sw, sh, w, h)
    // Soft blend at the hole's edge so there is no hard seam.
    val soft = blur(ByteArray(w * h) { if (holeB[it]) 255.toByte() else 0 }, w, h, 2f)
    for (i in 0 until w * h) {
      val k = max(if (holeB[i]) 255 else 0, v(soft, i)) / 255f
      if (k <= 0f) continue
      pixels[i] = mix(pixels[i], big[i], k) or 0xFF000000.toInt()
    }
  }

  fun mix(a: Int, b: Int, t: Float): Int {
    val r = (((a shr 16) and 0xFF) * (1 - t) + ((b shr 16) and 0xFF) * t).roundToInt()
    val g = (((a shr 8) and 0xFF) * (1 - t) + ((b shr 8) and 0xFF) * t).roundToInt()
    val bl = ((a and 0xFF) * (1 - t) + (b and 0xFF) * t).roundToInt()
    return (a and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
  }

  /** Fills the chosen area with one colour (soft edges blend). */
  fun fillColor(pixels: IntArray, area: ByteArray, color: Int) {
    for (i in pixels.indices) {
      val k = v(area, i)
      if (k == 0) continue
      pixels[i] = mix(pixels[i], color, k / 255f) or 0xFF000000.toInt()
    }
  }

  // ---------------- Turning and cropping ----------------

  /** Turns a w x h array by [quarterTurns] x 90° clockwise and optionally mirrors it. Returns (array, newW, newH). */
  fun rotateInts(src: IntArray, w: Int, h: Int, quarterTurns: Int, flipH: Boolean): Triple<IntArray, Int, Int> {
    val q = ((quarterTurns % 4) + 4) % 4
    val nw = if (q % 2 == 0) w else h
    val nh = if (q % 2 == 0) h else w
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      var tx: Int; var ty: Int
      when (q) {
        0 -> { tx = x; ty = y }
        1 -> { tx = h - 1 - y; ty = x }
        2 -> { tx = w - 1 - x; ty = h - 1 - y }
        else -> { tx = y; ty = w - 1 - x }
      }
      if (flipH) tx = nw - 1 - tx
      out[ty * nw + tx] = src[y * w + x]
    }
    return Triple(out, nw, nh)
  }

  /** Crop rectangle in pixels for fractions of a w x h picture (at least 1 x 1). */
  fun cropPixels(w: Int, h: Int, l: Float, t: Float, r: Float, b: Float): IntArray {
    val x0 = (min(l, r) * w).roundToInt().coerceIn(0, w - 1)
    val y0 = (min(t, b) * h).roundToInt().coerceIn(0, h - 1)
    val x1 = (max(l, r) * w).roundToInt().coerceIn(x0 + 1, w)
    val y1 = (max(t, b) * h).roundToInt().coerceIn(y0 + 1, h)
    return intArrayOf(x0, y0, x1, y1)
  }

  /**
   * The finished picture: [pixels] with [mask] as transparency (null = all visible), turned, mirrored
   * and cropped. Returns (ARGB, w, h).
   */
  fun compose(
    pixels: IntArray, mask: ByteArray?, w: Int, h: Int,
    rotation: Int, flipH: Boolean, cl: Float, ct: Float, cr: Float, cb: Float,
  ): Triple<IntArray, Int, Int> {
    val withAlpha = IntArray(w * h) { i ->
      val a = if (mask == null) 255 else v(mask, i)
      (a shl 24) or (pixels[i] and 0x00FFFFFF)
    }
    val (turned, tw, th) = rotateInts(withAlpha, w, h, rotation / 90, flipH)
    val (x0, y0, x1, y1) = cropPixels(tw, th, cl, ct, cr, cb).let { listOf(it[0], it[1], it[2], it[3]) }
    val ow = x1 - x0
    val oh = y1 - y0
    if (ow == tw && oh == th) return Triple(turned, tw, th)
    val out = IntArray(ow * oh)
    for (y in 0 until oh) System.arraycopy(turned, (y + y0) * tw + x0, out, y * ow, ow)
    return Triple(out, ow, oh)
  }
}

/** Plain-array image resizing (box average down; bilinear up, which returns opaque pixels). */
object Resample {
  fun down(src: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
    val out = IntArray(nw * nh)
    for (y in 0 until nh) {
      val y0 = y * h / nh
      val y1 = max(y0 + 1, (y + 1) * h / nh)
      for (x in 0 until nw) {
        val x0 = x * w / nw
        val x1 = max(x0 + 1, (x + 1) * w / nw)
        var a = 0L; var r = 0L; var g = 0L; var b = 0L; var c = 0
        for (yy in y0 until min(h, y1)) for (xx in x0 until min(w, x1)) {
          val p = src[yy * w + xx]
          a += (p ushr 24); r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; c++
        }
        out[y * nw + x] = ((a / c).toInt() shl 24) or ((r / c).toInt() shl 16) or ((g / c).toInt() shl 8) or (b / c).toInt()
      }
    }
    return out
  }

  fun up(src: IntArray, w: Int, h: Int, nw: Int, nh: Int): IntArray {
    val out = IntArray(nw * nh)
    for (y in 0 until nh) {
      val fy = ((y + 0.5f) * h / nh - 0.5f).coerceIn(0f, (h - 1).toFloat())
      val y0 = fy.toInt(); val y1 = min(h - 1, y0 + 1); val ty = fy - y0
      for (x in 0 until nw) {
        val fx = ((x + 0.5f) * w / nw - 0.5f).coerceIn(0f, (w - 1).toFloat())
        val x0 = fx.toInt(); val x1 = min(w - 1, x0 + 1); val tx = fx - x0
        val top = MaskOps.mix(src[y0 * w + x0], src[y0 * w + x1], tx)
        val bot = MaskOps.mix(src[y1 * w + x0], src[y1 * w + x1], tx)
        out[y * nw + x] = MaskOps.mix(top, bot, ty) or 0xFF000000.toInt()
      }
    }
    return out
  }

  /** Nearest-neighbour mask resize (for previews and moving masks between sizes). */
  fun mask(src: ByteArray, w: Int, h: Int, nw: Int, nh: Int): ByteArray {
    if (nw == w && nh == h) return src.copyOf()
    val out = ByteArray(nw * nh)
    for (y in 0 until nh) {
      val sy = min(h - 1, ((y + 0.5f) * h / nh).toInt())
      for (x in 0 until nw) out[y * nw + x] = src[sy * w + min(w - 1, ((x + 0.5f) * w / nw).toInt())]
    }
    return out
  }
}

/** Masks on disk: a small header and the bytes, deflate-compressed. */
object MaskFile {
  private const val MAGIC = 0x4C574D4B // "LWMK"

  fun write(file: File, w: Int, h: Int, mask: ByteArray) {
    require(mask.size == w * h)
    file.parentFile?.mkdirs()
    val tmp = File(file.path + ".tmp")
    DataOutputStream(DeflaterOutputStream(tmp.outputStream().buffered())).use { out ->
      out.writeInt(MAGIC)
      out.writeInt(w)
      out.writeInt(h)
      out.write(mask)
    }
    if (!tmp.renameTo(file)) {
      file.delete()
      if (!tmp.renameTo(file)) throw IOException("Could not save ${file.name}")
    }
  }

  /** Returns (w, h, mask). */
  fun read(file: File): Triple<Int, Int, ByteArray> =
    DataInputStream(InflaterInputStream(file.inputStream().buffered())).use { input ->
      if (input.readInt() != MAGIC) throw IOException("Not a mask file")
      val w = input.readInt()
      val h = input.readInt()
      if (w !in 1..16384 || h !in 1..16384) throw IOException("Bad mask size")
      val m = ByteArray(w * h)
      input.readFully(m)
      Triple(w, h, m)
    }
}
