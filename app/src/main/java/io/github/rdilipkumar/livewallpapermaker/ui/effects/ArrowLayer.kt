package io.github.rdilipkumar.livewallpapermaker.ui.effects

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowPaths
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectArrow
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserStroke
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Motion
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Pt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class Grip { START, END, BEND, SIZE, MOVE }

private fun far(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

/** Where the picture lies on the screen: its top left corner and its short side, in pixels. */
class PictureView(val left: Float, val top: Float, val width: Float, val height: Float) {
  val side = min(width, height)
}

/** Turns and sizes [raw] about [about], then puts that point at [to]. */
private fun turned(raw: List<Pt>, about: Pt, c: Float, s: Float, to: Pt) = raw.map {
  val x = it.x - about.x
  val y = it.y - about.y
  Pt(to.x + c * x - s * y, to.y + s * x + c * y)
}

private fun turnTo(raw: List<Pt>, about: Pt, was: Pt, now: Pt, to: Pt): List<Pt> {
  val ux = was.x - about.x
  val uy = was.y - about.y
  val wx = now.x - to.x
  val wy = now.y - to.y
  val n = max(ux * ux + uy * uy, 1e-6f)
  return turned(raw, about, (ux * wx + uy * wy) / n, (ux * wy - uy * wx) / n, to)
}

/** Area inside a drawn loop. */
internal fun areaOf(q: List<Pt>): Float = abs(q.indices.sumOf { i -> val b = q[(i + 1) % q.size]; (q[i].x * b.y - b.x * q[i].y).toDouble() }.toFloat()) / 2

/** Where the grips of the chosen arrow sit. Short arrows only get the end grip, so grips never lie on top of each other. */
private fun grips(s: EffectSession, a: EffectArrow, side: Float, dp: Float): List<Pair<Grip, Pt>> {
  val c = s.pathOf(a)
  if (a.area != null) return listOf(Grip.START to c.pts.first(), Grip.END to c.pts.last())
  if (c.len * side < 84 * dp) return listOf(Grip.END to c.pts.last())
  val big = if (s.usesSize(a)) a.shape.size else a.shape.fat
  val d = (GRIP_BASE + GRIP_STEP * big) * dp / side
  val mid = c.pts[ArrowPaths.MIDDLE]
  return listOf(Grip.START to c.pts.first(), Grip.END to c.pts.last(), Grip.BEND to mid, Grip.SIZE to Pt(mid.x - c.tangents[ArrowPaths.MIDDLE * 2 + 1] * d, mid.y + c.tangents[ArrowPaths.MIDDLE * 2] * d))
}

private const val GRIP_BASE = 26f
private const val GRIP_STEP = 22f

/**
 * Arrows by finger. An empty place starts a new arrow; grips exist only on the chosen one; two fingers move, turn and
 * size it, or zoom the picture when no arrow is chosen. The eraser paints with one finger. The layer covers the whole
 * screen, so a stroke can start beside the picture. [onDrawing] is true while the finger draws or drags.
 */
@Composable
fun ArrowLayer(s: EffectSession, view: PictureView, tint: ImageBitmap?, onDrawing: (Boolean) -> Unit, onLoop: (List<Pt>, startEffect: Boolean) -> Unit, onOutline: (List<EraserStroke>) -> Unit, say: (String) -> Unit, modifier: Modifier) {
  var sketch by remember { mutableStateOf<List<Pt>?>(null) }
  val place by rememberUpdatedState(view)
  val haptics = LocalHapticFeedback.current
  Canvas(
    modifier.systemGestureExclusion().semantics { contentDescription = "Picture. Draw an arrow to add the chosen effect" }
      .pointerInput(s) { arrowGestures(s, { place }, onDrawing, onLoop, onOutline, say, { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }) { sketch = it } },
  ) {
    translate(view.left, view.top) {
      val erasing = s.fx == EffectSession.ERASER_ID
      if (erasing) tint?.let { drawImage(it, dstSize = IntSize(view.width.roundToInt(), view.height.roundToInt())) }
      else if (s.showArrows && !s.tuning) drawArrows(s, view.side)
      sketch?.let {
        val brushing = !s.isTool && s.way == Way.BRUSH
        val color = if (brushing) Color(0x6BFFFFFF) else if (!erasing) Paper else if (s.eraser.back) Color(0x7378FFAA) else Color(0x80FF3C46)
        drawPath(it.toPath(view.side), color, style = Stroke(if (erasing) 2 * s.eraser.size.dp.toPx() else if (brushing) 2 * s.brushSize.dp.toPx() else 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
      }
    }
  }
}

private suspend fun PointerInputScope.arrowGestures(
  s: EffectSession, view: () -> PictureView, onDrawing: (Boolean) -> Unit, onLoop: (List<Pt>, Boolean) -> Unit, onOutline: (List<EraserStroke>) -> Unit, say: (String) -> Unit, tick: () -> Unit, sketch: (List<Pt>?) -> Unit,
) = awaitEachGesture {
  val side = view().side
  val dp = density
  fun at(o: Offset) = view().let { Pt((o.x - it.left) / it.side, (o.y - it.top) / it.side) }
  val down = awaitFirstDown()
  down.consume()
  val from = at(down.position)
  if (s.dropping && s.chosen != null) {
    s.pickColorAt(from)
    return@awaitEachGesture tick()
  }
  val erasing = s.fx == EffectSession.ERASER_ID
  val was = s.selected
  val a = if (s.showArrows) s.chosen else null
  val touch = 24 * dp / side
  var grip = a?.let { g -> grips(s, g, side, dp).map { it.first to far(it.second, from) }.filter { it.second < touch }.minByOrNull { it.second }?.first }
  val brushing = !s.isTool && s.way == Way.BRUSH && grip == null
  val painting = erasing || brushing
  // On lightning, a stroke that starts on the bolt is a side bolt; two fingers move it.
  if (grip == null && a != null && !brushing && a.fx != "lightning" && ArrowPaths.distance(s.pathOf(a), from) < touch * 0.8f) grip = Grip.MOVE
  var raw = a?.raw.orEmpty()
  val drawn = arrayListOf(from)
  var made = -1
  var moved = false
  var two = false
  var twoFrom = emptyList<Pt>()
  var look: Look? = null
  var restAt = from
  var restSince = 0L
  var straight = false
  while (true) {
    // Holding still at the end of a path makes it straight; from then on its end follows the finger.
    val event = if (made < 0 || straight) awaitPointerEvent() else withTimeoutOrNull(HOLD_MS) { awaitPointerEvent() }
    if (event == null || (made >= 0 && !straight && event.changes[0].uptimeMillis - restSince > HOLD_MS && far(at(event.changes[0].position), restAt) * side < 6 * dp)) {
      straight = true
      s.setRaw(made, listOf(from, restAt))
      tick()
      if (event == null) continue
    }
    val fingers = event.changes.filter { it.pressed }
    if (fingers.isEmpty()) break
    event.changes.forEach { it.consume() }
    if (fingers.size >= 2 && !two) {
      if (made >= 0) {
        s.removeAt(made)
        s.dropCheckpoint()
        made = -1
        moved = false
        s.select(was)
      }
      sketch(null)
      two = true
      twoFrom = fingers.take(2).map { at(it.position) }
      if (s.chosen == null) look = Look(fingers[0].position, fingers[1].position, s.zoom, s.pan)
      raw = s.chosen?.raw.orEmpty()
      if (s.chosen != null && !moved) s.checkpoint()
      moved = true
      onDrawing(true)
    }
    if (two) {
      val l = look
      if (fingers.size >= 2 && l != null) l.move(s, fingers[0].position, fingers[1].position, Offset(size.width / 2f, size.height / 2f))
      else if (fingers.size >= 2 && s.chosen != null) {
        val (p, q) = fingers.take(2).map { at(it.position) }
        s.setRaw(s.selected, turnTo(raw, twoFrom[0], twoFrom[1], q, p))
      }
      continue
    }
    val p = at(fingers.first().position)
    if (s.fx == EffectSession.MOTION_ID) continue
    if (painting) {
      if (!moved) onDrawing(true)
      moved = true
      if (far(p, drawn.last()) * side > 2 * dp) drawn += p
      sketch(drawn.toList())
      continue
    }
    if (!moved) {
      if (far(p, from) * side < 7 * dp) continue
      moved = true
      onDrawing(true)
      s.checkpoint()
      if (grip == null) made = if (s.fx == EffectSession.OUTLINE_ID) NO_ARROW else s.begin(from, p)
    }
    when (grip) {
      null -> {
        if (far(p, drawn.last()) > 0.008f) drawn += p
        if (far(p, restAt) * side > 6 * dp) {
          restAt = p
          restSince = fingers.first().uptimeMillis
        }
        if (made == NO_ARROW) sketch(drawn + p) else s.setRaw(made, if (straight) listOf(from, p) else ArrowPaths.tidy(drawn + p))
      }
      Grip.MOVE -> s.setRaw(s.selected, raw.map { Pt(it.x + p.x - from.x, it.y + p.y - from.y) })
      Grip.SIZE -> s.chosen?.let { s.setSize(s.selected, (ArrowPaths.distance(s.pathOf(it), p) * side / dp - GRIP_BASE) / GRIP_STEP) }
      Grip.BEND -> {
        val c = ArrowPaths.smooth(raw).first
        val base = if (raw.size > 2) raw else List(5) { c[ArrowPaths.LAST * it / 4] }
        val along = base.runningFoldIndexed(0f) { i, sum, q -> if (i == 0) 0f else sum + far(q, base[i - 1]) }.drop(1)
        val dx = p.x - c[ArrowPaths.MIDDLE].x
        val dy = p.y - c[ArrowPaths.MIDDLE].y
        s.setRaw(s.selected, base.mapIndexed { i, q ->
          val k = sin(PI.toFloat() * along[i] / along.last().coerceAtLeast(1e-6f)).coerceAtLeast(0f)
          Pt(q.x + dx * k, q.y + dy * k)
        })
      }
      Grip.START, Grip.END -> {
        val fix = if (grip == Grip.END) raw.first() else raw.last()
        val end = if (grip == Grip.END) raw.last() else raw.first()
        if (far(p, fix) > 0.03f) s.setRaw(s.selected, turnTo(raw, fix, end, p, fix))
      }
    }
  }
  onDrawing(false)
  sketch(null)
  when {
    two -> Unit
    s.fx == EffectSession.MOTION_ID -> s.aim(s.arrows.indices.minByOrNull { ArrowPaths.distance(s.pathOf(s.arrows[it]), from) }?.takeIf { ArrowPaths.distance(s.pathOf(s.arrows[it]), from) < touch * 1.3f } ?: -1)
    brushing && moved -> EraserStroke(drawn.toList(), s.brushSize * dp / side, soft = 0.45f).let { if (s.info.usesOutline) onOutline(s.outline?.strokes.orEmpty() + it) else s.paint(it) }
    erasing -> s.eraser.let { s.rub(EraserStroke(drawn.toList(), it.size * dp / side, it.soft, it.similar, it.back, it.fx)) }
    made == NO_ARROW -> if (areaOf(drawn) > MIN_LOOP) onLoop(drawn, false) else {
      s.dropCheckpoint()
      say("Draw a loop around the person")
    }
    made >= 0 -> {
      val length = s.pathOf(s.arrows[made]).len
      if (length < 0.035f) {
        s.removeAt(made)
        s.dropCheckpoint()
        say("Too short: drag a little further")
      } else if (s.info.usesOutline && s.outline == null && areaOf(drawn) > 0.042f * length * length) {
        s.removeAt(made)
        onLoop(drawn, true)
      } else {
        if (s.joinBolt(made)) say("Side bolt: it strikes together with the main one")
        s.select(made)
        if (s.info.usesOutline && s.outline == null) say("Tip: draw a loop around the character, and all of it moves")
      }
    }
    moved -> s.select(s.selected)
    else -> {
      // A tap chooses; tapping again goes through the arrows lying on top of each other.
      val hits = if (s.showArrows) s.arrows.indices.map { it to ArrowPaths.distance(s.pathOf(s.arrows[it]), from) }.filter { it.second < touch }.sortedBy { it.second }.map { it.first } else emptyList()
      s.select(if (hits.isEmpty()) -1 else hits[(hits.indexOf(s.selected) + 1) % hits.size])
    }
  }
}

/** Two fingers looking closer: the spot between them stays between them. */
private class Look(val a: Offset, val b: Offset, val zoom: Float, val pan: Offset) {
  fun move(s: EffectSession, p: Offset, q: Offset, middle: Offset) {
    val z = (zoom * (q - p).getDistance() / (b - a).getDistance().coerceAtLeast(1f)).coerceIn(1f, 6f)
    s.zoom = z
    s.pan = if (z == 1f) Offset.Zero else (p + q) / 2f - middle - ((a + b) / 2f - middle - pan) * (z / zoom)
  }
}

private const val NO_ARROW = -2
private const val HOLD_MS = 450L
private const val MIN_LOOP = 0.004f
internal val Paper = Color(0xFFFFFBE9)
private val Ink = Color(0xFF16181E)

private fun List<Pt>.toPath(side: Float, close: Boolean = false) = Path().also { p ->
  forEachIndexed { i, q -> if (i == 0) p.moveTo(q.x * side, q.y * side) else p.lineTo(q.x * side, q.y * side) }
  if (close) p.close()
}

private fun DrawScope.drawArrows(s: EffectSession, side: Float) {
  val round = { w: Float, e: PathEffect? -> Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = e) }
  val dots = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 6.dp.toPx()))
  s.outline?.loop?.let { drawPath(it.toPath(side, close = true), Paper.copy(alpha = 0.6f), style = round(1.5.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 7.dp.toPx())))) }
  // What was painted stays faintly visible: the chosen area, or all of them while nothing is chosen.
  val chosen = s.chosen
  if (chosen != null) drawPainted(chosen.area?.strokes ?: s.outline?.strokes?.takeIf { s.infoOf(chosen).usesOutline }.orEmpty(), side, 0.30f)
  else if (!s.isTool) for (a in s.arrows) drawPainted(a.area?.strokes.orEmpty(), side, 0.22f)
  s.arrows.forEachIndexed { i, a ->
    val c = s.pathOf(a)
    val line = c.pts.toPath(side)
    val on = i == s.selected
    val aiming = s.fx == EffectSession.MOTION_ID && s.motionFor != Motion.EVERYTHING
    val mate = (s.chosen != null && s.all && a.fx == s.fx) || (aiming && (if (s.motionFor == EffectSession.THIS_ARROW) i == s.aimed else a.fx == s.motionFor))
    val quiet = (s.chosen != null || aiming) && !on && !mate
    val z = min(12f, 5 + c.len * 22).dp.toPx()
    val end = Offset(c.pts.last().x * side, c.pts.last().y * side)
    val tx = c.tangents[ArrowPaths.LAST * 2]
    val ty = c.tangents[ArrowPaths.LAST * 2 + 1]
    val head = Path().apply {
      for (k in listOf(-1f, 1f)) {
        moveTo(end.x, end.y)
        lineTo(end.x - z * (tx * 0.8f - k * ty * 0.6f), end.y - z * (ty * 0.8f + k * tx * 0.6f))
      }
    }
    val colors = if (quiet) listOf(Paper.copy(alpha = 0.4f) to 1.5f) else listOf(Ink.copy(alpha = 0.55f) to 5f, (if (on || mate) Paper else Paper.copy(alpha = 0.8f)) to 2f)
    for ((color, w) in colors) {
      drawPath(line, color, style = round(w.dp.toPx(), if (on) null else dots))
      drawPath(head, color, style = round(w.dp.toPx(), null))
    }
    if (!on) drawCircle(Paper.copy(alpha = if (quiet) 0.5f else 1f), (if (quiet) 2.5f else 4f).dp.toPx(), Offset(c.pts.first().x * side, c.pts.first().y * side))
    if (on) for ((grip, p) in grips(s, a, side, density)) {
      val o = Offset(p.x * side, p.y * side)
      if (grip == Grip.SIZE) drawLine(Paper.copy(alpha = 0.7f), Offset(c.pts[ArrowPaths.MIDDLE].x * side, c.pts[ArrowPaths.MIDDLE].y * side), o, 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
      drawCircle(if (grip == Grip.BEND) Paper else Ink, (if (grip == Grip.BEND) 9f else 11f).dp.toPx(), o)
      drawCircle(when (grip) { Grip.SIZE -> Color(0xFFB7A6FF); Grip.BEND -> Ink; else -> Paper }, (if (grip == Grip.BEND) 7f else 9f).dp.toPx(), o)
    }
  }
}

/** All strokes of one area as one see-through shape, so places painted twice don't look darker. */
private fun DrawScope.drawPainted(strokes: List<EraserStroke>, side: Float, alpha: Float) {
  if (strokes.isEmpty()) return
  val all = Rect(
    strokes.minOf { q -> q.pts.minOf { it.x } - q.size } * side, strokes.minOf { q -> q.pts.minOf { it.y } - q.size } * side,
    strokes.maxOf { q -> q.pts.maxOf { it.x } + q.size } * side, strokes.maxOf { q -> q.pts.maxOf { it.y } + q.size } * side,
  )
  drawIntoCanvas { canvas ->
    canvas.saveLayer(all, Paint().also { it.alpha = alpha })
    for (q in strokes) {
      val pts = if (q.pts.size > 1) q.pts else listOf(q.pts[0], Pt(q.pts[0].x + 0.0005f, q.pts[0].y))
      drawPath(pts.toPath(side), PaintedTint, style = Stroke(2 * q.size * side, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    canvas.restore()
  }
}

private val PaintedTint = Color(0xFFB7A6FF)
