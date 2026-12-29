package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.graphics.Bitmap
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One stroke of the eraser. Strokes stay a list, so everything can be undone or brought back later.
 * [size] is the brush radius in shares of the picture's short side; [fx] is one effect's id, or [EVERY].
 */
@Serializable
data class EraserStroke(
  val pts: List<Pt>,
  val size: Float,
  val soft: Float = 0.3f,
  /** Only touch what looks like the colour under the middle of the brush. */
  val similar: Boolean = false,
  /** Bring the effect back instead of taking it away. */
  val back: Boolean = false,
  val fx: String = EVERY,
) {
  companion object {
    const val EVERY = "*"
  }
}

/** The photo at the size the eraser works in. */
class EraserPhoto(val w: Int, val h: Int, val pixels: IntArray) {
  companion object {
    private const val SHORT_SIDE = 480

    fun of(photo: Bitmap): EraserPhoto {
      val k = SHORT_SIDE.toFloat() / min(photo.width, photo.height)
      val w = max(1, (photo.width * k).roundToInt())
      val h = max(1, (photo.height * k).roundToInt())
      val small = Bitmap.createScaledBitmap(photo, w, h, true)
      val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
      if (small !== photo) small.recycle()
      return EraserPhoto(w, h, pixels)
    }
  }
}

/** For every place: the distance to the erased part (below 0 inside it) and how much of the effect stays, one after the other. */
class EraserMap private constructor(val w: Int, val h: Int, val data: FloatArray) {
  fun stays(x: Int, y: Int): Float = data[(y * w + x) * 2 + 1]
  fun distance(x: Int, y: Int): Float = data[(y * w + x) * 2]

  companion object {
    private const val NOWHERE = 1000f

    /** One map for every effect, plus one for each effect with strokes of its own. */
    fun all(strokes: List<EraserStroke>, photo: EraserPhoto): Map<String, EraserMap> =
      if (strokes.isEmpty()) emptyMap()
      else (listOf(EraserStroke.EVERY) + strokes.map { it.fx }).distinct()
        .associateWith { id -> strokes.filter { it.fx == EraserStroke.EVERY || it.fx == id } }
        .filterValues { it.isNotEmpty() }
        .mapValues { (_, own) -> of(own, photo) }

    fun of(strokes: List<EraserStroke>, photo: EraserPhoto): EraserMap {
      val w = photo.w
      val h = photo.h
      val gone = FloatArray(w * h)
      val near = FloatArray(w * h)
      val from = IntArray(w * h)
      for (s in strokes) stamp(s, photo, gone, near, from)
      val outline = OutlineMap.from(ByteArray(w * h) { (gone[it] * 255).roundToInt().toByte() }, w, h)
      val everything = outline == null && gone.all { it > 0.5f }
      return EraserMap(w, h, FloatArray(w * h * 2) { i ->
        val at = i / 2
        if (i % 2 == 1) 1f - gone[at] else outline?.data?.get(at) ?: if (everything) -1f else NOWHERE
      })
    }

    /** Where a brushed effect may run: inside [painted], minus what was erased. */
    fun inside(painted: EraserMap, rubbed: EraserMap?): EraserMap = EraserMap(painted.w, painted.h, FloatArray(painted.data.size) { i ->
      if (i % 2 == 0) min(-painted.data[i], rubbed?.data?.get(i) ?: NOWHERE) else (1 - painted.data[i]) * (rubbed?.data?.get(i) ?: 1f)
    })

    private fun smooth(v: Float): Float = v.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun stamp(s: EraserStroke, photo: EraserPhoto, gone: FloatArray, near: FloatArray, from: IntArray) {
      val w = photo.w
      val h = photo.h
      val k = min(w, h).toFloat()
      val q = s.pts.map { Pt(it.x * k, it.y * k) }.let { if (it.size == 1) it + Pt(it[0].x + 0.01f, it[0].y) else it }
      if (q.isEmpty()) return
      val r = max(1.2f, s.size * k)
      val inner = r * (0.92f - 0.87f * s.soft)
      fun low(v: Float) = max(0, floor(v - r).toInt())
      fun high(v: Float, limit: Int) = min(limit - 1, ceil(v + r).toInt())
      val left = low(q.minOf { it.x })
      val right = high(q.maxOf { it.x }, w)
      val top = low(q.minOf { it.y })
      val bottom = high(q.maxOf { it.y }, h)
      if (left > right || top > bottom) return
      for (y in top..bottom) near.fill(Float.MAX_VALUE, y * w + left, y * w + right + 1)
      for (i in 0 until q.size - 1) {
        val a = q[i]
        val b = q[i + 1]
        val ex = b.x - a.x
        val ey = b.y - a.y
        val l = max(ex * ex + ey * ey, 1e-6f)
        for (y in low(min(a.y, b.y))..high(max(a.y, b.y), h)) for (x in low(min(a.x, b.x))..high(max(a.x, b.x), w)) {
          val u = (((x + 0.5f - a.x) * ex + (y + 0.5f - a.y) * ey) / l).coerceIn(0f, 1f)
          val cx = a.x + ex * u
          val cy = a.y + ey * u
          val d = (x + 0.5f - cx) * (x + 0.5f - cx) + (y + 0.5f - cy) * (y + 0.5f - cy)
          val at = y * w + x
          if (d < near[at]) {
            near[at] = d
            from[at] = cy.toInt().coerceIn(0, h - 1) * w + cx.toInt().coerceIn(0, w - 1)
          }
        }
      }
      for (y in top..bottom) for (x in left..right) {
        val at = y * w + x
        if (near[at] >= r * r) continue
        var a = 1f - smooth((sqrt(near[at]) - inner) / (r - inner))
        if (s.similar) a *= 1f - smooth((colourGap(photo.pixels[at], photo.pixels[from[at]]) - 26f) / 22f)
        gone[at] = if (s.back) gone[at] * (1 - a) else max(gone[at], a)
      }
    }

    /** Light and shade count less than the colour itself, so a shiny or shaded piece of metal stays one thing. */
    private fun colourGap(a: Int, b: Int): Float {
      val r = ((a shr 16 and 255) - (b shr 16 and 255)).toFloat()
      val g = ((a shr 8 and 255) - (b shr 8 and 255)).toFloat()
      val u = ((a and 255) - (b and 255)).toFloat()
      val light = r * 0.3f + g * 0.59f + u * 0.11f
      return sqrt(light * light * 0.5f + (r - light) * (r - light) + (g - light) * (g - light) + (u - light) * (u - light))
    }
  }
}
