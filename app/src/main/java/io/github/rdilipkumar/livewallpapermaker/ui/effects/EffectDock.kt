package io.github.rdilipkumar.livewallpapermaker.ui.effects

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowMode
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowShape
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectArrow
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectInfo
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectLibrary
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserStroke
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Motion
import io.github.rdilipkumar.livewallpapermaker.engine.effects.MotionPlan
import io.github.rdilipkumar.livewallpapermaker.ui.ColorPickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val DockColor = Color(0xFF1B1C20)
private val Raised = Color(0xFF2A2C33)
private val Quiet = Color(0xFF9A9CA6)
private val Value = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
private val Label = TextStyle(fontSize = 15.sp)

/**
 * The controls under the picture. One property at a time sits on one big ruler, so the photo stays in sight. The dock
 * takes the colour of the effect in hand.
 */
@Composable
fun EffectDock(drawing: EffectDrawing, s: EffectSession, modifier: Modifier) = Surface(
  modifier.fillMaxWidth(), color = DockColor, contentColor = Color.White, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
) {
  Column(Modifier.navigationBarsPadding().padding(top = 10.dp, bottom = 12.dp)) {
    if (s.chosen == null) ToolRow(s)
    when (s.fx) {
      EffectSession.ERASER_ID -> EraserDock(s)
      EffectSession.MOTION_ID -> MotionDock(s)
      EffectSession.OUTLINE_ID -> OutlineDock(drawing, s)
      else -> ArrowDock(s, s.info)
    }
  }
}

/** The effect's middle colour, lightened until dark text reads on it. */
private fun toneOf(s: EffectSession): Color {
  if (s.isTool || s.fx == FLOAT) return Color.White
  val c = colorOf(s.current.colors[1])
  val l = c.luminance()
  return if (l < 0.4f) lerp(c, Color.White, (0.4f - l) / (1 - l)) else c
}

private const val FLOAT = "hover"
private fun colorOf(hex: String) = Color(android.graphics.Color.parseColor(hex))

// ---------------- Effects and tools ----------------

private const val FRAMES = 40

@Composable
private fun ToolRow(s: EffectSession) {
  val context = LocalContext.current
  var strips by remember { mutableStateOf(emptyMap<String, ImageBitmap>()) }
  var frame by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) {
    strips = withContext(Dispatchers.IO) {
      s.effects.associate { e -> e.id to context.assets.open("${EffectLibrary.DIR}/thumbs/${e.id}.webp").use(BitmapFactory::decodeStream).asImageBitmap() }
    }
    while (true) {
      delay(100)
      frame = (frame + 1) % FRAMES
    }
  }
  // The tools stay in place; only the effects scroll.
  Row(Modifier.padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { s.effects.forEach { e ->
      Chip(s, e, e.id !in s.broken) {
        Canvas(Modifier.fillMaxSize()) {
          strips[e.id]?.let { drawImage(it, IntOffset(frame * it.height, 0), IntSize(it.height, it.height), dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
        }
      }
    } }
    Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 44.dp).background(Color(0xFF34363D)))
    Chip(s, EffectSession.ERASER) { EraserIcon() }
    Chip(s, EffectSession.MOTION) { Icon(Icons.Default.Speed, null) }
    if (s.advanced) Chip(s, EffectSession.OUTLINE) { Icon(Icons.Default.PersonOutline, null) }
  }
}

@Composable
private fun Chip(s: EffectSession, m: EffectInfo, enabled: Boolean = true, picture: @Composable () -> Unit) {
  val on = s.fx == m.id
  val tool = m.dials.isEmpty()
  Column(
    Modifier.width(if (tool) 54.dp else 66.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled) { s.choose(m.id) }.semantics { selected = on }.padding(vertical = 3.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      Modifier.size(if (tool) 48.dp else 56.dp, 56.dp).background(if (on) Color.White else Color.Transparent, RoundedCornerShape(18.dp)).padding(2.5.dp)
        .background(DockColor, RoundedCornerShape(16.dp)).padding(2.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0A0C)),
      contentAlignment = Alignment.Center,
    ) { picture() }
    Text(m.name, Modifier.padding(top = 4.dp), style = TextStyle(fontSize = 12.5.sp, textAlign = TextAlign.Center), color = if (on) Color.White else if (enabled) Color(0xFFCFD0D6) else Raised, maxLines = 1)
  }
}

@Composable
private fun EraserIcon() = Canvas(Modifier.size(26.dp)) {
  rotate(-40f) {
    val h = size.height * 0.46f
    val at = Offset(size.width * 0.04f, (size.height - h) / 2)
    drawRoundRect(Color.White, at, Size(size.width * 0.92f, h), CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
    drawRect(Color.White, at, Size(size.width * 0.36f, h))
  }
}

// ---------------- An effect ----------------

@Composable
private fun ArrowDock(s: EffectSession, m: EffectInfo) {
  val tone = toneOf(s)
  val mates = s.mates.size
  Bar(
    left = {
      if (s.chosen == null || s.chosen?.area != null) WayToggle(s)
      if (s.chosen != null && mates > 1) Pill(if (s.all) "Changing all $mates" else "Change all $mates", s.all, tone) { s.all = !s.all }
      m.styles.forEach { t ->
        Pill(t.name, s.current.dials == t.dials && s.current.colors == t.colors, tone) {
          if (s.chosen != null) s.checkpoint()
          s.change { it.copy(dials = t.dials, colors = t.colors) }
        }
      }
    },
    right = {
      if (s.chosen != null) {
        Act(Icons.Default.SwapHoriz, "Turn round", s::flip)
        if (s.chosen?.area == null) Act(Icons.Default.ContentCopy, "Copy", s::twin)
        Act(Icons.Default.DeleteOutline, "Delete", s::deleteChosen)
      } else if (s.arrows.isNotEmpty() || s.strokes.isNotEmpty()) Act(Icons.Default.DeleteOutline, "Clear everything", s::clear)
    },
  )
  if (s.chosen == null) {
    if (s.way == Way.BRUSH) Ruler(Prop("Brush size", 8f..90f, home = 34f, text = { "Brush ${((it - 8) / 82 * 100).roundToInt()}" }, get = { s.brushSize }) { s.brushSize = it }, tone, {}, {})
    return
  }
  val props = propsOf(s, m)
  val p = props.firstOrNull { it.name == s.prop } ?: props.first()
  PropStrip(props, p, tone) { s.prop = it }
  key(p.name, s.selected) {
    if (p.colour) Colours(s, m) else Setter(p, tone, onStart = { s.checkpoint(); s.tuning = true }, onDone = { s.tuning = false })
  }
}

@Composable
private fun WayToggle(s: EffectSession) = Row(Modifier.background(Raised, CircleShape)) {
  for ((way, icon, name) in listOf(Triple(Way.PATH, Icons.Default.Gesture, "Path"), Triple(Way.BRUSH, Icons.Default.Brush, "Brush"))) {
    val on = s.way == way
    Box(
      Modifier.size(44.dp, 38.dp).clip(CircleShape).background(if (on) Color.White else Color.Transparent).clickable { s.way = way }.semantics { contentDescription = name; selected = on },
      contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(20.dp), tint = if (on) Color.Black else Quiet) }
  }
}

/** One thing that can be changed. [options] are picked by name, everything else sits on the ruler. */
private class Prop(
  val name: String, val range: ClosedFloatingPointRange<Float> = 0f..1f, val step: Float? = null, val options: List<String>? = null,
  val home: Float? = null, val main: Boolean = false, val colour: Boolean = false, val text: ((Float) -> String)? = null,
  val get: () -> Float = { 0f }, val set: (Float) -> Unit = {},
)

private val MODES = listOf(ArrowMode.along to "Along the path", ArrowMode.row to "Rise from it", ArrowMode.sides to "Both sides", ArrowMode.burst to "All around")
private val DIRECTIONS = listOf("right", "down right", "down", "down left", "left", "up left", "up", "up right")

/** Simple mode shows the main ones; Advanced shows all. Speed lives in the Motion tool only. */
private fun propsOf(s: EffectSession, m: EffectInfo): List<Prop> {
  val a = s.current
  val c = a.shape
  val out = ArrayList<Prop>()
  fun shape(name: String, range: ClosedFloatingPointRange<Float>, value: (ArrowShape) -> Float, step: Float? = null, main: Boolean = false, text: ((Float) -> String)? = null, set: (ArrowShape, Float) -> ArrowShape) {
    out += Prop(name, range, step, home = value(m.shape), main = main, text = text, get = { value(s.current.shape) }) { v -> s.change { it.copy(shape = set(it.shape, v)) } }
  }
  fun flag(name: String, off: String, on: String, value: (ArrowShape) -> Int, set: (ArrowShape, Int) -> ArrowShape) {
    out += Prop(name, options = listOf(off, on), get = { value(s.current.shape).toFloat() }) { v -> s.change { it.copy(shape = set(it.shape, v.roundToInt())) } }
  }
  val free = !m.isField && !m.usesOutline && a.area == null
  if (m.id != FLOAT) shape("Size", 0.3f..2.5f, { it.size }, main = true, text = { "${(it / m.shape.size * 100).roundToInt()}%" }) { x, v -> x.copy(size = v) }
  if (m.id != FLOAT) {
    out += Prop("Colour", colour = true, main = true)
    shape("Dark to bright", -1f..1f, { it.tone }, main = true, text = { v -> (v * 100).roundToInt().let { if (it < 0) "Dark ${-it}" else if (it > 0) "Bright $it" else "As it is" } }) { x, v -> x.copy(tone = if (abs(v) < 0.02f) 0f else v) }
  }
  shape("Strength", 0f..(if (m.isField) 2f else 1.5f), { it.gain }, main = true, text = { "${(it * 100).roundToInt()}%" }) { x, v -> x.copy(gain = v) }
  if (free) shape("Strands", 1f..12f, { it.n }, step = 1f, main = true) { x, v -> x.copy(n = v) }
  if (free && s.advanced) {
    out += Prop("Direction", options = MODES.map { it.second }, get = { MODES.indexOfFirst { it.first == s.current.shape.mode }.toFloat() }) { v -> s.setMode(MODES[v.roundToInt()].first) }
    if (m.nofat == 0) shape("Lean to fat", 0.35f..3f, { it.fat }) { x, v -> x.copy(fat = v) }
    if (c.mode == ArrowMode.row) shape("Rises to", -180f..180f, { it.angle }, step = 5f, text = { DIRECTIONS[Math.floorMod((it / 45f).roundToInt(), 8)] }) { x, v -> x.copy(angle = v) }
    if (c.mode == ArrowMode.along && c.n > 1f) {
      shape("Side by side", 0f..2f, { it.side }) { x, v -> x.copy(side = v) }
      shape("Fan out", 0f..1.5f, { it.fan }) { x, v -> x.copy(fan = v) }
    }
    if (c.n > 1f) shape("Unevenness", 0f..1f, { it.vary }) { x, v -> x.copy(vary = v) }
  }
  m.dials.forEachIndexed { i, d ->
    if (d.name != "Speed") out += Prop(d.name, d.min..d.max, d.step, d.labels, d.value, d.main != 0, get = { s.current.dials[i] }) { v ->
      s.change { it.copy(dials = it.dials.toMutableList().also { l -> l[i] = v }) }
    }
  }
  if (s.advanced) {
    if (!m.isField) shape("Start later", 0f..1f, { it.start }) { x, v -> x.copy(start = v) }
    if (s.outline != null && !m.isField && m.id != FLOAT) flag("Behind the person", "In front", "Behind", { it.behind }) { x, v -> x.copy(behind = v) }
    flag("Affect other effects", "Only the photo", "Other effects too", { it.over }) { x, v -> x.copy(over = v) }
  }
  return if (s.advanced) out else out.filter { it.main }
}

@Composable
private fun Colours(s: EffectSession, m: EffectInfo) {
  var picking by remember { mutableIntStateOf(-1) }
  val a = s.current
  Row(Modifier.height(70.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Pill("From the photo", false, Color.White) { s.colorsFromPhoto() }
    Box(
      Modifier.size(44.dp).clip(CircleShape).background(if (s.dropping) Color.White else Raised).clickable { s.dropping = !s.dropping }.semantics { contentDescription = "Pick a colour in the photo"; selected = s.dropping },
      contentAlignment = Alignment.Center,
    ) { Icon(Icons.Default.Colorize, null, Modifier.size(20.dp), tint = if (s.dropping) Color.Black else Color.White) }
    listOf("Core", "Middle", "Edge").forEachIndexed { i, n ->
      Box(Modifier.size(44.dp).background(Color.White, CircleShape).padding(2.5.dp).clip(CircleShape).background(colorOf(a.colors[i])).clickable { picking = i }.semantics { contentDescription = "$n colour" })
    }
    Box(Modifier.size(1.dp, 40.dp).background(Color(0xFF34363D)))
    m.palettes.forEachIndexed { i, p ->
      Canvas(
        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).clickable { s.checkpoint(); s.change { it.copy(colors = p) } }
          .semantics { contentDescription = "Colour set ${i + 1}"; selected = a.colors == p },
      ) { p.forEachIndexed { k, c -> drawRect(colorOf(c), Offset(0f, size.height * k / 3), Size(size.width, size.height / 3 + 1)) } }
    }
  }
  if (picking >= 0) ColorPickerDialog(android.graphics.Color.parseColor(a.colors[picking]), onDismiss = { picking = -1 }, onPick = { c ->
    s.checkpoint()
    val at = picking
    s.change { it.copy(colors = it.colors.toMutableList().also { l -> l[at] = "#%06x".format(c and 0xFFFFFF) }) }
    picking = -1
  })
}

// ---------------- Tools ----------------

@Composable
private fun EraserDock(s: EffectSession) {
  val e = s.eraser
  val used = s.arrows.map { it.fx }.distinct()
  Bar(
    left = {
      Pill("Erase", !e.back, Color.White) { s.eraser = e.copy(back = false) }
      Pill("Bring back", e.back, Color.White) { s.eraser = e.copy(back = true) }
    },
    right = { if (s.strokes.isNotEmpty()) Act(Icons.Default.DeleteOutline, "Clear the eraser", s::clearEraser) },
  )
  val props = buildList {
    add(Prop("Brush size", 5f..60f, home = 26f, main = true, text = { "Brush ${((it - 5) / 55 * 100).roundToInt()}" }, get = { s.eraser.size }) { s.eraser = s.eraser.copy(size = it) })
    if (s.advanced) {
      add(Prop("Soft edge", home = 0.3f, get = { s.eraser.soft }) { s.eraser = s.eraser.copy(soft = it) })
      add(Prop("Sticks to", options = listOf("Everything", "Similar colours"), get = { if (s.eraser.similar) 1f else 0f }) { s.eraser = s.eraser.copy(similar = it > 0.5f) })
      if (used.size > 1) add(Prop("Works on", options = listOf("Every effect") + used.map { id -> s.effects.first { it.id == id }.name }, get = { (used.indexOf(s.eraser.fx) + 1).toFloat() }) {
        s.eraser = s.eraser.copy(fx = used.getOrNull(it.roundToInt() - 1) ?: EraserStroke.EVERY)
      })
    }
  }
  ToolProps(props, s)
}

private val SPEEDS = listOf(0.5f, 1f, 2f, 3f, 4f)

@Composable
private fun MotionDock(s: EffectSession) {
  val used = s.arrows.map { it.fx }.distinct()
  Bar(
    left = {
      Pill("Everything", s.motionFor == Motion.EVERYTHING, Color.White) { s.aim(-1) }
      if (used.size > 1) used.forEach { id -> Pill(s.effects.first { it.id == id }.name, s.motionFor == id, Color.White) { s.aim(-1); s.motionFor = id } }
      if (s.motionFor == EffectSession.THIS_ARROW) Pill("This one", true, Color.White) {}
      else if (s.arrows.size > 1) Text("or tap one", Modifier.padding(start = 6.dp), style = Label, color = Quiet)
    },
    right = { if (!s.motionNow.isEmpty) Act(Icons.Default.Restore, "Back to normal") { s.checkpoint(); s.changeMotion { Motion() } } },
  )
  // What counts now, wherever it was set: the closest setting wins.
  val like = s.arrows.getOrNull(s.aimed) ?: s.current.copy(fx = s.motionFor, motion = null)
  fun plan() = MotionPlan(s.motion).let { p -> s.arrows.getOrNull(s.aimed)?.let { p to it } ?: (p to like) }
  fun share(name: String, now: (MotionPlan, EffectArrow) -> Float, set: (Motion, Float) -> Motion) =
    Prop(name, home = 0f, get = { plan().let { now(it.first, it.second) } }) { v -> s.changeMotion { set(it, if (v < 0.02f) 0f else v) } }
  val length = Prop("Loop length", options = Motion.LENGTHS.map { "$it s" }, get = { Motion.LENGTHS.indexOf(MotionPlan(s.motion).seconds(s.arrows)).toFloat() }) { v ->
    s.changeMotion { it.copy(length = Motion.LENGTHS[v.roundToInt()]) }
  }
  val props = listOfNotNull(
    length.takeIf { s.motionFor == Motion.EVERYTHING },
    Prop("Speed", 0f..4f, options = listOf("Half", "Normal", "2 times", "3 times", "4 times"), get = { SPEEDS.indexOf(plan().let { it.first.speed(it.second) }).toFloat() }) { v ->
      s.changeMotion { it.copy(speed = SPEEDS[v.roundToInt()]) }
    },
    share("Pulse", MotionPlan::pulse) { m, v -> m.copy(pulse = v) },
    share("Soft ending", MotionPlan::fade) { m, v -> m.copy(fade = v) },
    if (s.arrows.size > 1 && s.motionFor != EffectSession.THIS_ARROW) share("Take turns", MotionPlan::turns) { m, v -> m.copy(turns = v) } else null,
  )
  ToolProps(props, s, undoable = true)
}

@Composable
private fun ToolProps(props: List<Prop>, s: EffectSession, undoable: Boolean = false) {
  val p = props.firstOrNull { it.name == s.prop } ?: props.first()
  if (props.size > 1) PropStrip(props, p, Color.White) { s.prop = it }
  key(p.name, s.motionFor, s.aimed) { Setter(p, Color.White, onStart = { if (undoable) s.checkpoint() }, onDone = {}) }
}

@Composable
private fun OutlineDock(drawing: EffectDrawing, s: EffectSession) = Bar(
  left = {
    Pill("Find the person", false, Color.White) { drawing.findOutline(s) }
    Text(if (s.outline == null) "or draw a loop round them" else "Outlined", Modifier.padding(start = 6.dp), style = Label, color = Quiet)
  },
  right = { if (s.outline != null) Act(Icons.Default.DeleteOutline, "Remove the outline") { s.checkpoint(); s.useOutline(null) } },
)

// ---------------- Parts ----------------

@Composable
private fun Bar(left: @Composable () -> Unit, right: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
  Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { left() }
  right()
}

@Composable
private fun Pill(text: String, on: Boolean, tone: Color, onClick: () -> Unit) = Box(
  Modifier.height(38.dp).clip(CircleShape).background(if (on) tone else Raised).clickable(onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp),
  contentAlignment = Alignment.Center,
) { Text(text, style = Label, color = if (on) Color(0xFF111111) else Color(0xFFE9E9EE), maxLines = 1) }

@Composable
private fun Act(icon: ImageVector, label: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(44.dp)) { Icon(icon, label, tint = Color(0xFFCFD0D6)) }

@Composable
private fun PropStrip(props: List<Prop>, chosen: Prop, tone: Color, pick: (String) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
  props.forEach { p ->
    val on = p.name == chosen.name
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable { pick(p.name) }.semantics { selected = on }.padding(horizontal = 12.dp).width(IntrinsicSize.Max), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) { Text(p.name, style = Label, color = if (on) Color.White else Quiet, maxLines = 1) }
      // How far each one is turned up shows under its name, without opening it.
      val level = if (p.options != null || p.colour) (if (on) 1f else 0f) else ((p.get() - p.range.start) / (p.range.endInclusive - p.range.start)).coerceIn(0f, 1f)
      Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFF34363D), CircleShape)) {
        Box(Modifier.fillMaxWidth(level).height(3.dp).background(if (on) tone else Color(0xFF7D7F8A), CircleShape))
      }
    }
  }
}

@Composable
private fun Setter(p: Prop, tone: Color, onStart: () -> Unit, onDone: () -> Unit) {
  if (p.options == null) return Ruler(p, tone, onStart, onDone)
  Row(Modifier.height(70.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    p.options.forEachIndexed { i, name ->
      Pill(name, p.get().roundToInt() == i, tone) {
        onStart()
        p.set(i.toFloat())
        onDone()
      }
    }
  }
}

/** Drag it like a camera dial: the scale moves under a fixed needle. The dot marks the usual value; a double tap goes back to it. */
@Composable
private fun Ruler(p: Prop, tone: Color, onStart: () -> Unit, onDone: () -> Unit) {
  val haptics = LocalHapticFeedback.current
  val span = p.range.endInclusive - p.range.start
  val steps = p.step?.let { (span / it).roundToInt() } ?: 100
  var value by remember { mutableFloatStateOf(p.get()) }
  var free by remember { mutableFloatStateOf(value) }
  val now by rememberUpdatedState(p)
  fun go(v: Float) {
    free = v.coerceIn(p.range)
    val snapped = p.step?.let { p.range.start + ((free - p.range.start) / it).roundToInt() * it } ?: free
    if (snapped == value) return
    val before = (value - p.range.start) / span * steps / 10
    value = snapped
    if (p.step != null || before.toInt() != ((value - p.range.start) / span * steps / 10).toInt()) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    now.set(snapped)
  }
  fun shown(v: Float) = p.text?.invoke(v) ?: if (p.step != null) "${v.roundToInt()}" else "${((v - p.range.start) / span * 100).roundToInt()}"
  Box(
    Modifier.fillMaxWidth().height(70.dp).focusable()
      .semantics {
        contentDescription = p.name
        stateDescription = shown(value)
        progressBarRangeInfo = ProgressBarRangeInfo(value, p.range, if (p.step != null) steps - 1 else 0)
        setProgress { onStart(); go(it); onDone(); true }
      }
      .pointerInput(Unit) {
        val gap = (900f / steps).coerceIn(9f, 46f).dp.toPx()
        detectHorizontalDragGestures(onDragStart = { onStart(); free = value }, onDragEnd = onDone, onDragCancel = onDone) { change, by ->
          change.consume()
          go(free - by / gap * span / steps)
        }
      }
      .pointerInput(Unit) { detectTapGestures(onDoubleTap = { p.home?.let { onStart(); go(it); onDone() } }) },
  ) {
    Text(shown(value), Modifier.align(Alignment.TopCenter), style = Value)
    Canvas(Modifier.fillMaxSize()) {
      val gap = (900f / steps).coerceIn(9f, 46f).dp.toPx()
      val middle = size.width / 2
      val at = (value - p.range.start) / span * steps
      for (i in 0..steps) {
        val x = middle + (i - at) * gap
        if (x < 0 || x > size.width) continue
        val big = steps <= 24 || i % 10 == 0
        val h = (if (big) 22 else 12).dp.toPx()
        drawLine(Color.White.copy(alpha = (1 - abs(x - middle) / middle).coerceIn(0f, 1f)), Offset(x, size.height - 6.dp.toPx() - h), Offset(x, size.height - 6.dp.toPx()), 1.5.dp.toPx())
      }
      p.home?.let { drawCircle(Color.White, 2.5.dp.toPx(), Offset(middle + ((it - p.range.start) / span * steps - at) * gap, size.height - 36.dp.toPx())) }
      drawRoundRect(tone, Offset(middle - 2.dp.toPx(), size.height - 36.dp.toPx()), Size(4.dp.toPx(), 32.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
  }
}
