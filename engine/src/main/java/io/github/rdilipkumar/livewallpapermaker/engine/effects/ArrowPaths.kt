package io.github.rdilipkumar.livewallpapermaker.engine.effects

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A smooth line cut into [ArrowPaths.POINTS] evenly spaced points, as the shaders want it. */
class ArrowPath(val pts: List<Pt>, val len: Float) {
  /** x, y, distance from the start, unused */
  val points = FloatArray(ArrowPaths.POINTS * 4)
  val tangents = FloatArray(ArrowPaths.POINTS * 2)
  val left = pts.minOf { it.x }
  val top = pts.minOf { it.y }
  val right = pts.maxOf { it.x }
  val bottom = pts.maxOf { it.y }

  init {
    val last = ArrowPaths.POINTS - 1
    for (i in 0..last) {
      val u = pts[max(i - 1, 0)]
      val v = pts[min(i + 1, last)]
      val m = hypot(v.x - u.x, v.y - u.y).let { if (it == 0f) 1f else it }
      points[i * 4] = pts[i].x
      points[i * 4 + 1] = pts[i].y
      points[i * 4 + 2] = len * i / last
      tangents[i * 2] = (v.x - u.x) / m
      tangents[i * 2 + 1] = (v.y - u.y) / m
    }
  }
}

/** One streak to draw: a drawn arrow gives one or many of these. */
class Streak(val path: ArrowPath, val seed: Float, val start: Float, val fat: Float, val clip: FloatArray? = null) {
  /** A curled-up path isn't drawn as wide as its full length. */
  val span: Float = min(path.len, 1.1f * hypot(path.right - path.left, path.bottom - path.top))
}

/** All arrows of a field effect as short straight pieces, in the layout the field shaders read. */
class FieldPieces(val e0: FloatArray, val e1: FloatArray, val owner: IntArray, val lengths: FloatArray, val count: Int, val box: FloatArray)

/** The arrow maths. It mirrors research/prototypes/effects/engine.js, so a layout looks the same in the studio and in the app. */
object ArrowPaths {
  const val POINTS = 25
  const val MAX_PIECES = 32
  const val LAST = POINTS - 1
  const val MIDDLE = LAST / 2

  /** About 50 degrees: a sharper turn is a corner and stays one. */
  private const val CORNER = 0.87f

  private fun turn(a: Pt, b: Pt, c: Pt): Float {
    val ux = b.x - a.x
    val uy = b.y - a.y
    val vx = c.x - b.x
    val vy = c.y - b.y
    val m = hypot(ux, uy) * hypot(vx, vy)
    return if (m < 1e-12f) 0f else acos(((ux * vx + uy * vy) / m).coerceIn(-1f, 1f))
  }

  private fun lengths(o: List<Pt>) = FloatArray(o.size).also { for (i in 1 until o.size) it[i] = it[i - 1] + hypot(o[i].x - o[i - 1].x, o[i].y - o[i - 1].y) }

  private fun even(o: List<Pt>, along: FloatArray, count: Int): MutableList<Pt> {
    val len = max(along.last(), 1e-4f)
    var j = 0
    return MutableList(count) { i ->
      val s = len * i / (count - 1)
      while (j < o.size - 2 && along[j + 1] < s) j++
      val k = ((s - along[j]) / max(along[j + 1] - along[j], 1e-9f)).coerceIn(0f, 1f)
      Pt(o[j].x + (o[j + 1].x - o[j].x) * k, o[j].y + (o[j + 1].y - o[j].y) * k)
    }
  }

  /** Smooth between its corners (Catmull-Rom), sharp at them, then evenly spaced. */
  fun smooth(raw: List<Pt>): Pair<List<Pt>, Float> {
    val p = if (raw.size == 1) listOf(raw[0], Pt(raw[0].x, raw[0].y - 0.02f)) else raw
    val sharp = BooleanArray(p.size) { it == 0 || it == p.size - 1 || turn(p[it - 1], p[it], p[it + 1]) > CORNER }
    val o = ArrayList<Pt>(p.size * 16)
    val corners = ArrayList<Int>()
    for (i in 0 until p.size - 1) {
      val b = p[i]
      val c = p[i + 1]
      val a = if (sharp[i]) Pt(2 * b.x - c.x, 2 * b.y - c.y) else p[i - 1]
      val d = if (sharp[i + 1]) Pt(2 * c.x - b.x, 2 * c.y - b.y) else p[i + 2]
      if (i > 0 && sharp[i]) corners += o.size
      for (k in 0 until 16) {
        val t = k / 16f
        fun f(a: Float, b: Float, c: Float, d: Float) =
          0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
        o += Pt(f(a.x, b.x, c.x, d.x), f(a.y, b.y, c.y, d.y))
      }
    }
    o += p.last()
    val along = lengths(o)
    val q = even(o, along, POINTS)
    for (c in corners) q[(along[c] / max(along.last(), 1e-4f) * LAST).roundToInt().coerceIn(1, LAST - 1)] = o[c]
    return q to max(along.last(), 1e-4f)
  }

  fun path(raw: List<Pt>): ArrowPath = smooth(raw).let { (pts, len) -> ArrowPath(pts, max(len, 0.02f)) }

  /** A shaky hand becomes a clean path: straight parts get straight, curves get even, corners stay where they were drawn. */
  fun tidy(raw: List<Pt>): List<Pt> {
    val along = lengths(raw)
    if (along.last() < 1e-4f) return listOf(raw[0], Pt(raw[0].x, raw[0].y - 0.02f))
    val m = 64
    val w = 5
    var q: List<Pt> = even(raw, along, m)
    val bend = FloatArray(m) { if (it < w || it >= m - w) 0f else turn(q[it - w], q[it], q[it + w]) }
    val pinned = BooleanArray(m) { i -> i == 0 || i == m - 1 || (bend[i] > 0.95f && (max(0, i - w)..min(m - 1, i + w)).all { bend[it] <= bend[i] }) }
    repeat(6) {
      q = q.mapIndexed { i, p -> if (pinned[i]) p else Pt((q[i - 1].x + 2 * p.x + q[i + 1].x) / 4, (q[i - 1].y + 2 * p.y + q[i + 1].y) / 4) }
    }
    val keep = max(0.0045f, along.last() * 0.008f)
    val out = ArrayList<Pt>()
    fun cut(a: Int, b: Int) {
      val ex = q[b].x - q[a].x
      val ey = q[b].y - q[a].y
      val l = max(hypot(ex, ey), 1e-9f)
      val far = (a + 1 until b).maxByOrNull { abs(ex * (q[it].y - q[a].y) - ey * (q[it].x - q[a].x)) }
      if (far != null && abs(ex * (q[far].y - q[a].y) - ey * (q[far].x - q[a].x)) / l > keep) {
        cut(a, far)
        cut(far, b)
      } else out += q[a]
    }
    var from = 0
    for (i in 1 until m) if (pinned[i]) {
      cut(from, i)
      from = i
    }
    return out + q.last()
  }

  /** Distance from [p] to the line. */
  fun distance(path: ArrowPath, p: Pt): Float {
    var m = Float.MAX_VALUE
    for (i in 0 until LAST) {
      val a = path.pts[i]
      val b = path.pts[i + 1]
      val ex = b.x - a.x
      val ey = b.y - a.y
      val k = (((p.x - a.x) * ex + (p.y - a.y) * ey) / max(ex * ex + ey * ey, 1e-9f)).coerceIn(0f, 1f)
      m = min(m, hypot(p.x - a.x - ex * k, p.y - a.y - ey * k))
    }
    return m
  }

  private fun rand(n: Double): Float = (sin(n * 127.1 + 11.7) * 43758.5453).let { (it - floor(it)).toFloat() }

  private class Lane(val from: Pt, val to: Pt, val fat: Float, val clip: FloatArray)

  /** Arrows that fill a brushed area, each as long as the area is at that place. */
  private fun lanes(a: EffectArrow, info: EffectInfo, painted: EraserMap?): List<Lane> {
    if (painted == null) return emptyList()
    val k = min(painted.w, painted.h).toFloat()
    val l = hypot(a.raw.last().x - a.raw.first().x, a.raw.last().y - a.raw.first().y).coerceAtLeast(1e-6f)
    val dx = (a.raw.last().x - a.raw.first().x) / l
    val dy = (a.raw.last().y - a.raw.first().y) / l
    val on = ArrayList<Pt>() // along and across
    var left = 9f
    var top = 9f
    var right = -9f
    var bottom = -9f
    for (y in 1 until painted.h step 3) for (x in 1 until painted.w step 3) if (painted.stays(x, y) < 0.5f) {
      val px = x / k
      val py = y / k
      on += Pt(px * dx + py * dy, py * dx - px * dy)
      left = min(left, px)
      right = max(right, px)
      top = min(top, py)
      bottom = max(bottom, py)
    }
    if (on.isEmpty()) return emptyList()
    val s0 = on.minOf { it.x }
    val s1 = on.maxOf { it.x }
    val o0 = on.minOf { it.y }
    val o1 = on.maxOf { it.y }
    val wide = o1 - o0 + 0.01f
    val high = s1 - s0 + 0.01f
    val clip = floatArrayOf(left - 0.03f, top - 0.03f, right + 0.03f, bottom + 0.03f)
    fun at(s: Float, o: Float) = Pt(s * dx - o * dy, s * dy + o * dx)
    fun lane(from: Float, to: Float, o: Float, fat: Float) = Lane(at(from, o), at(to, o), fat, clip)
    return when (info.lay) {
      "cover" -> listOf(lane(s0 - high * 0.06f, s1 + high * 0.06f, (o0 + o1) / 2, max(0.35f, wide / (2 * 0.16f * high * 1.12f * info.fill))))
      "top" -> listOf(lane(s0, s1, (o0 + o1) / 2, 1f))
      "middle" -> {
        val s = on.map { it.x }.average().toFloat()
        listOf(lane(s, s + max(wide, high) * 0.62f, on.map { it.y }.average().toFloat(), 1f))
      }
      else -> {
        val n = (wide / max(0.055f, high * 0.26f)).roundToInt().coerceIn(1, max(1, info.fill.toInt()))
        val step = wide / n
        val byLane = on.groupBy { ((it.y - o0) / step).toInt().coerceIn(0, n - 1) }
        (0 until n).mapNotNull { i ->
          val own = byLane[i]?.takeIf { it.size >= 3 } ?: return@mapNotNull null
          val low = own.minOf { it.x }
          val tall = max(0.04f, own.maxOf { it.x } - low)
          lane(low - tall * 0.03f, low + tall * 1.10f, o0 + (i + 0.5f) * step, (step / (0.24f * tall)).coerceIn(0.7f, 2.6f))
        }
      }
    }
  }

  /** One drawn arrow becomes one or many streaks. [painted] is the map of its brushed area, if it has one. */
  fun streaks(a: EffectArrow, info: EffectInfo? = null, painted: EraserMap? = null): List<Streak> {
    val s = a.shape
    if (a.area != null && info != null) return lanes(a, info, painted).mapIndexed { i, l ->
      val k = if (info.lay == "lanes") 0.45f + 0.55f * s.size else s.size
      Streak(
        path(listOf(l.from, Pt(l.from.x + (l.to.x - l.from.x) * k, l.from.y + (l.to.y - l.from.y) * k))),
        (a.seed + i * 17.31f) % 100f, s.start + if (i > 0) rand(a.seed + i * 3.7) else 0f, s.fat * l.fat, l.clip,
      )
    }
    val c = path(a.raw)
    val n = s.n.roundToInt().coerceIn(1, 12)
    val out = ArrayList<Streak>(n)
    fun add(pts: List<Pt>, i: Int, fat: Float = 1f) {
      out += Streak(path(pts), (a.seed + i * 17.31f) % 100f, s.start + if (i > 0) s.vary * rand(a.seed + i * 3.7) else 0f, s.fat * fat)
    }
    for (i in 0 until n) {
      fun r(k: Int) = rand(a.seed * 0.73 + i * 5.1 + k)
      val short = if (n > 1) 1f - 0.55f * s.vary * r(1) else 1f
      when (s.mode) {
        ArrowMode.along -> {
          val lane = (i - (n - 1) / 2f) * (1f + 0.3f * s.vary * (r(2) - 0.5f))
          val cut = short * s.size
          val pts = c.pts.mapIndexed { j, p ->
            val o = lane * c.len * 0.16f * (s.side * 1.6f + s.fan * 3.2f * j / LAST)
            Pt(p.x - c.tangents[j * 2 + 1] * o, p.y + c.tangents[j * 2] * o)
          }
          val o = pts[0]
          add(pts.map { Pt(o.x + (it.x - o.x) * cut, o.y + (it.y - o.y) * cut) }, i)
        }
        ArrowMode.burst -> {
          val o = c.pts.first()
          val q = c.pts.last()
          val g = atan2(q.y - o.y, q.x - o.x) + i * 2 * PI.toFloat() / n + if (i > 0) s.vary * (r(3) - 0.5f) * 4 / n else 0f
          val l = c.len * s.size * short
          add(listOf(o, Pt(o.x + cos(g) * l, o.y + sin(g) * l)), i)
        }
        ArrowMode.row, ArrowMode.sides -> {
          val both = s.mode == ArrowMode.sides
          val at = ((i + 0.5f + s.vary * 0.7f * (r(4) - 0.5f)) / n).coerceIn(0f, 0.999f) * LAST
          val k = min(LAST - 1, at.toInt())
          val f = at - k
          val p = Pt(c.pts[k].x + (c.pts[k + 1].x - c.pts[k].x) * f, c.pts[k].y + (c.pts[k + 1].y - c.pts[k].y) * f)
          val tall = (c.len * 0.42f).coerceIn(0.07f, 0.55f) * s.size * short
          val sign = if (i % 2 == 1) 1f else -1f
          val straight = if (both) atan2(c.tangents[k * 2] * sign, -c.tangents[k * 2 + 1] * sign) else s.angle * PI.toFloat() / 180f
          val g = straight + s.vary * (r(5) - 0.5f) * 0.5f
          val bend = s.vary * (r(6) - 0.5f) * 0.5f
          val x = cos(g)
          val y = sin(g)
          val gap = c.len / n * if (both) 2 else 1
          add(
            listOf(p, Pt(p.x + (x - y * bend * 0.35f) * tall * 0.5f, p.y + (y + x * bend * 0.35f) * tall * 0.5f), Pt(p.x + x * tall, p.y + y * tall)),
            i, (gap / (0.32f * tall)).coerceIn(0.8f, 2.6f),
          )
        }
      }
    }
    return out
  }

  private class Piece(val a: Pt, val b: Pt, val dx: Float, val dy: Float, val from: Float, val r: Float, val gain: Float, val side: Float, val owner: Int)

  /** Offsets are chosen so neighbouring arrows move in step: a few arrows on a dress ripple as one cloth. */
  fun pieces(arrows: List<EffectArrow>, info: EffectInfo, outline: OutlineMap?, painted: (EffectArrow) -> EraserMap? = { null }): FieldPieces {
    val el = ArrayList<Piece>()
    val lengths = FloatArray(arrows.size)
    arrows.forEachIndexed { k, a ->
      if (a.area != null) {
        val own = lanes(a, info, painted(a))
        val sizes = own.map { max(hypot(it.to.x - it.from.x, it.to.y - it.from.y), 1e-5f) }
        lengths[k] = if (sizes.isEmpty()) 0.1f else sizes.average().toFloat() * 1.5f
        own.forEachIndexed { i, l ->
          if (el.size < MAX_PIECES) el += Piece(
            l.from, l.to, (l.to.x - l.from.x) / sizes[i], (l.to.y - l.from.y) / sizes[i], 0f,
            max(0.10f, sizes[i] * 0.45f * l.fat + 0.06f) * max(1f, a.shape.size), a.shape.gain, 1f, k,
          )
        }
        return@forEachIndexed
      }
      val c = path(a.raw)
      val chord = hypot(c.pts[LAST].x - c.pts[0].x, c.pts[LAST].y - c.pts[0].y)
      val cuts = if (chord / c.len > 0.985f) 1 else 4
      lengths[k] = c.len
      val side = if (outline != null && outline.at(c.pts[0]) < 0f) -1f else 1f
      val bendLimit = if (cuts > 1) 0.75f * c.len / (2 * sqrt(6 * max(0f, 1 - chord / c.len)) + 1e-3f) else 9f
      val r = max(0.03f, min(c.len * info.radius, bendLimit) * a.shape.fat * a.shape.size)
      for (i in 0 until cuts) {
        if (el.size >= MAX_PIECES) break
        val p = c.pts[LAST * i / cuts]
        val q = c.pts[LAST * (i + 1) / cuts]
        val l = hypot(q.x - p.x, q.y - p.y).let { if (it == 0f) 1e-5f else it }
        el += Piece(p, q, (q.x - p.x) / l, (q.y - p.y) / l, c.len * i / cuts, r, a.shape.gain, side, k)
      }
    }
    val off = FloatArray(arrows.size)
    repeat(24) {
      for (k in 1 until arrows.size) {
        var w = 1e-9f
        var v = 0f
        for (a in el) if (a.owner == k) for (b in el) if (b.owner != k) {
          val ax = (a.a.x + a.b.x) / 2
          val ay = (a.a.y + a.b.y) / 2
          val bx = (b.a.x + b.b.x) / 2
          val by = (b.a.y + b.b.y) / 2
          val mx = (ax + bx) / 2
          val my = (ay + by) / 2
          val reach = a.r + b.r
          val far = ((ax - bx) * (ax - bx) + (ay - by) * (ay - by)) / (reach * reach)
          val g = exp(-4 * far) * max(0f, a.dx * b.dx + a.dy * b.dy)
          val fa = (mx - a.a.x) * a.dx + (my - a.a.y) * a.dy + a.from
          val fb = (mx - b.a.x) * b.dx + (my - b.a.y) * b.dy + b.from + off[b.owner]
          w += g
          v += g * (fb - fa)
        }
        off[k] = v / w
      }
    }
    val e0 = FloatArray(MAX_PIECES * 4)
    val e1 = FloatArray(MAX_PIECES * 4)
    val box = floatArrayOf(1e9f, 1e9f, -1e9f, -1e9f)
    el.forEachIndexed { i, e ->
      floatArrayOf(e.a.x, e.a.y, e.b.x, e.b.y).copyInto(e0, i * 4)
      floatArrayOf(e.from + off[e.owner], e.r, e.gain, e.side).copyInto(e1, i * 4)
      for (p in listOf(e.a, e.b)) {
        box[0] = min(box[0], p.x - e.r)
        box[1] = min(box[1], p.y - e.r)
        box[2] = max(box[2], p.x + e.r)
        box[3] = max(box[3], p.y + e.r)
      }
    }
    return FieldPieces(e0, e1, IntArray(el.size) { el[it].owner }, lengths, el.size, box)
  }
}
