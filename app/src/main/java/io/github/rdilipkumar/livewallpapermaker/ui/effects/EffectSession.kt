package io.github.rdilipkumar.livewallpapermaker.ui.effects

import android.graphics.Bitmap
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowMode
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowPath
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowPaths
import io.github.rdilipkumar.livewallpapermaker.engine.effects.ArrowShape
import io.github.rdilipkumar.livewallpapermaker.engine.effects.BrushedArea
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectArrow
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectInfo
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectMaps
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectPicture
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserPhoto
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserStroke
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Motion
import io.github.rdilipkumar.livewallpapermaker.engine.effects.MotionPlan
import io.github.rdilipkumar.livewallpapermaker.engine.effects.OutlineMap
import io.github.rdilipkumar.livewallpapermaker.engine.effects.PhotoColors
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Pt
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import kotlin.random.Random

/** PATH: the effect follows the drawn line. BRUSH: it fills what is painted and stays inside. */
enum class Way { PATH, BRUSH }

/** Where the finished loop goes when a wallpaper's effects are being changed again. */
data class EffectTarget(val projectId: String, val layerId: String, val source: Asset)

/** The person's outline: a hand-drawn [loop], or a mask from the cut-out tool (kept to be saved with the project). */
class Outline(val map: OutlineMap, val loop: List<Pt>?, val mask: Triple<Int, Int, ByteArray>?, val strokes: List<EraserStroke>? = null)

/** How the eraser is set; [size] is its radius in dp, so zooming in makes it finer. */
data class EraserBrush(val back: Boolean = false, val size: Float = 26f, val soft: Float = 0.3f, val similar: Boolean = false, val fx: String = EraserStroke.EVERY)

/** One photo with arrows on it. All state lives on the main thread. */
class EffectSession(
  val photo: Bitmap, val eraserPhoto: EraserPhoto, val label: String, val effects: List<EffectInfo>, val target: EffectTarget?,
) {
  private data class Snap(val arrows: List<EffectArrow>, val selected: Int, val outline: Outline?, val strokes: List<EraserStroke>, val motion: Map<String, Motion>)

  var arrows by mutableStateOf(emptyList<EffectArrow>())
    private set
  var selected by mutableIntStateOf(-1)
    private set
  var outline by mutableStateOf<Outline?>(null)
    private set
  var fx by mutableStateOf(effects.first().id)
    private set
  /** The property on the ruler, by name. */
  var prop by mutableStateOf("")
  var advanced by mutableStateOf(false)
  private val ways = mutableStateMapOf<String, Way>()
  var way: Way
    get() = ways[fx] ?: if (info.way == "brush") Way.BRUSH else Way.PATH
    set(v) {
      ways[fx] = v
      if (v == Way.PATH) selected = -1
    }

  /** Radius of the area brush in dp. */
  var brushSize by mutableFloatStateOf(34f)
  var motion by mutableStateOf(emptyMap<String, Motion>())
    private set

  /** Who the Motion tool changes: everything, an effect, or [THIS_ARROW] ([aimed]). */
  var motionFor by mutableStateOf(Motion.EVERYTHING)
  var aimed by mutableIntStateOf(-1)
    private set
  var all by mutableStateOf(false)
  var showArrows by mutableStateOf(true)
  var strokes by mutableStateOf(emptyList<EraserStroke>())
    private set
  var eraser by mutableStateOf(EraserBrush())

  /** Worked out in the background from [strokes] and the brushed areas. */
  var maps by mutableStateOf(EffectMaps.NONE)

  /** 1 = the whole picture. [pan] is in pixels and only counts while zoomed in. */
  var zoom by mutableFloatStateOf(1f)
  var pan by mutableStateOf(Offset.Zero)

  /** A dial is being dragged: the arrows hide so the effect is clear to see. */
  var tuning by mutableStateOf(false)
  var broken by mutableStateOf(emptySet<String>())
  private val undo = ArrayDeque<Snap>()
  var canUndo by mutableStateOf(false)
    private set

  /** What the next arrow of each effect looks like. */
  private val brushes = mutableStateMapOf<String, EffectArrow>()
  private val infos = (effects + ERASER + MOTION + OUTLINE).associateBy { it.id }

  val picture by derivedStateOf { EffectPicture(photo, outline?.map, maps, MotionPlan(motion)) }
  val info: EffectInfo get() = infos.getValue(fx)
  val chosen: EffectArrow? get() = arrows.getOrNull(selected)
  val mates: List<Int> get() = arrows.indices.filter { arrows[it].fx == fx }

  /** The arrow the dials show: the chosen one, or the next one to be drawn. */
  val current: EffectArrow get() = chosen ?: brush(fx)
  val hasChanges: Boolean get() = canUndo

  fun infoOf(a: EffectArrow): EffectInfo = infos.getValue(a.fx)
  private fun brush(id: String) = brushes[id] ?: infos.getValue(id).newArrow(emptyList(), 0f)

  fun restore(list: List<EffectArrow>, old: Outline?, rubbed: List<EraserStroke>, moves: Map<String, Motion>) {
    strokes = rubbed
    motion = moves
    // An effect this version doesn't have is left out rather than breaking the screen.
    arrows = list.filter { it.fx in infos }
    outline = old
    arrows.firstOrNull()?.let { fx = it.fx }
  }

  fun checkpoint() {
    undo.addLast(Snap(arrows, selected, outline, strokes, motion))
    if (undo.size > 60) undo.removeFirst()
    canUndo = true
  }

  fun undo() {
    val s = undo.removeLastOrNull() ?: return
    arrows = s.arrows
    outline = s.outline
    strokes = s.strokes
    motion = s.motion
    canUndo = undo.isNotEmpty()
    select(s.selected)
  }

  fun dropCheckpoint() {
    undo.removeLastOrNull()
    canUndo = undo.isNotEmpty()
  }

  fun select(i: Int) {
    dropping = false
    if (i != selected) all = false
    selected = if (i in arrows.indices) i else -1
    chosen?.let { fx = it.fx }
  }

  fun choose(id: String) {
    fx = id
    selected = -1
    aimed = -1
    motionFor = Motion.EVERYTHING
    all = false
  }

  /** A new arrow under the finger; returns its place. */
  fun begin(from: Pt, to: Pt): Int {
    arrows = arrows + brush(fx).copy(raw = listOf(from, to), seed = Random.nextFloat() * 100f)
    selected = -1
    return arrows.lastIndex
  }

  fun setRaw(i: Int, raw: List<Pt>) = replace(i) { it.copy(raw = raw) }

  fun setSize(i: Int, value: Float) = replace(i) {
    it.copy(shape = if (usesSize(it)) it.shape.copy(size = value.coerceIn(0.35f, 2.5f)) else it.shape.copy(fat = value.coerceIn(0.35f, 3f)))
  }

  /** The side grip sets the size where "lean to fat" has no meaning. */
  fun usesSize(a: EffectArrow): Boolean = infoOf(a).let { it.isField || it.nofat != 0 }

  private fun replace(i: Int, change: (EffectArrow) -> EffectArrow) {
    if (i in arrows.indices) arrows = arrows.toMutableList().also { it[i] = change(it[i]) }
  }

  fun removeAt(i: Int) {
    if (i in arrows.indices) arrows = arrows.toMutableList().also { it.removeAt(i) }
    if (selected >= arrows.size) selected = -1
  }

  /** Changes only the chosen arrow, or every arrow of the effect once "All" is tapped. The next arrow drawn starts the same way. */
  fun change(edit: (EffectArrow) -> EffectArrow) {
    if (chosen != null) {
      val on = if (all) mates.toSet() else setOf(selected)
      arrows = arrows.mapIndexed { i, a -> if (i in on) edit(a) else a }
    }
    brushes[fx] = edit(brush(fx))
  }

  /**
   * A short bolt that starts on another one becomes its side bolt: it grows from it, looks like it and strikes with it.
   * True when [i] became one.
   */
  fun joinBolt(i: Int): Boolean {
    val a = arrows.getOrNull(i)?.takeIf { it.fx == LIGHTNING && it.area == null } ?: return false
    val start = a.raw.first()
    val len = pathOf(a).len
    val main = arrows.filterIndexed { k, b -> k != i && b.fx == LIGHTNING && b.area == null && pathOf(b).len > len * 1.25f }
      .minByOrNull { ArrowPaths.distance(pathOf(it), start) }?.takeIf { ArrowPaths.distance(pathOf(it), start) < 0.07f } ?: return false
    val on = pathOf(main).pts.minBy { kotlin.math.hypot(it.x - start.x, it.y - start.y) }
    val branches = infoOf(a).dials.indexOfFirst { it.name == "Branches" }
    replace(i) {
      it.copy(
        raw = listOf(on) + a.raw.drop(1), colors = main.colors, motion = main.motion, shape = main.shape.copy(n = 1f),
        dials = main.dials.mapIndexed { k, v -> if (k == branches) kotlin.math.min(v, 2f) else v },
        seed = kotlin.math.floor(main.seed) + 0.05f + Random.nextFloat() * 0.9f,
      )
    }
    return true
  }

  /** One more brush stroke: it adds to the chosen area, or starts a new one. */
  fun paint(stroke: EraserStroke) {
    checkpoint()
    val old = chosen?.area
    val all = old?.strokes.orEmpty() + stroke
    val area = BrushedArea("area-" + java.util.UUID.randomUUID().toString().take(8), all)
    if (old != null) return replace(selected) { it.copy(area = area) }
    val left = all.minOf { s -> s.pts.minOf { it.x } - s.size }
    val right = all.maxOf { s -> s.pts.maxOf { it.x } + s.size }
    val top = all.minOf { s -> s.pts.minOf { it.y } - s.size }
    val bottom = all.maxOf { s -> s.pts.maxOf { it.y } + s.size }
    val g = Math.toRadians(info.dir.toDouble())
    val l = (kotlin.math.max(right - left, bottom - top) * 0.3f).coerceIn(0.07f, 0.22f)
    val x = kotlin.math.cos(g).toFloat() * l
    val y = kotlin.math.sin(g).toFloat() * l
    val mx = (left + right) / 2
    val my = (top + bottom) / 2
    arrows = arrows + brush(fx).copy(raw = listOf(Pt(mx - x, my - y), Pt(mx + x, my + y)), seed = Random.nextFloat() * 100f, area = area)
    select(arrows.lastIndex)
  }

  /** The next tap on the photo picks a colour. */
  var dropping by mutableStateOf(false)

  fun colorsFromPhoto() = chosen?.let {
    checkpoint()
    val found = PhotoColors.under(photo, pathOf(it))
    change { a -> a.copy(colors = found) }
  }

  fun pickColorAt(p: Pt) {
    dropping = false
    val side = kotlin.math.min(photo.width, photo.height)
    val x = (p.x * side).toInt().coerceIn(0, photo.width - 1)
    val y = (p.y * side).toInt().coerceIn(0, photo.height - 1)
    val found = PhotoColors.around(photo.getPixel(x, y))
    checkpoint()
    change { it.copy(colors = found) }
  }

  /** The Motion tool: an arrow on the picture was tapped, or none. */
  fun aim(i: Int) {
    aimed = i
    motionFor = if (i in arrows.indices) THIS_ARROW else Motion.EVERYTHING
  }

  val motionNow: Motion get() = (if (motionFor == THIS_ARROW) arrows.getOrNull(aimed)?.motion else motion[motionFor]) ?: Motion()

  fun changeMotion(edit: (Motion) -> Motion) {
    val m = edit(motionNow)
    if (motionFor == THIS_ARROW) replace(aimed) { it.copy(motion = m.takeUnless(Motion::isEmpty)) }
    else motion = if (m.isEmpty) motion - motionFor else motion + (motionFor to m)
  }

  fun setMode(mode: ArrowMode) = change { a ->
    val n = when {
      mode == ArrowMode.along && a.shape.mode != ArrowMode.along -> 1f
      mode != ArrowMode.along && a.shape.n < 2f -> if (mode == ArrowMode.burst) 6f else 7f
      else -> a.shape.n
    }
    a.copy(shape = a.shape.copy(mode = mode, n = n))
  }

  fun reset() {
    checkpoint()
    val d = info
    change { it.copy(dials = d.dials.map { x -> x.value }, colors = d.colors, shape = d.shape) }
  }

  fun flip() {
    checkpoint()
    setRaw(selected, chosen!!.raw.reversed())
  }

  fun twin() {
    val a = chosen ?: return
    checkpoint()
    arrows = arrows + a.copy(raw = a.raw.map { Pt(it.x + 0.06f, it.y + 0.04f) }, seed = Random.nextFloat() * 100f)
    select(arrows.lastIndex)
  }

  fun deleteChosen() {
    if (chosen == null) return
    checkpoint()
    removeAt(selected)
    selected = -1
  }

  fun clear() {
    if (arrows.isEmpty() && outline == null && strokes.isEmpty()) return
    checkpoint()
    arrows = emptyList()
    strokes = emptyList()
    motion = emptyMap()
    outline = null
    selected = -1
  }

  fun rub(stroke: EraserStroke) {
    checkpoint()
    strokes = strokes + stroke
  }

  fun clearEraser() {
    checkpoint()
    strokes = emptyList()
  }

  val isTool: Boolean get() = fx == ERASER_ID || fx == MOTION_ID || fx == OUTLINE_ID

  fun useOutline(o: Outline?) {
    outline = o
  }

  private var pathCache = HashMap<List<Pt>, ArrowPath>()
  fun pathOf(a: EffectArrow): ArrowPath {
    if (pathCache.size > 200) pathCache = HashMap()
    return pathCache.getOrPut(a.raw) { ArrowPaths.path(a.raw) }
  }

  companion object {
    const val OUTLINE_ID = "outline"
    const val ERASER_ID = "eraser"
    val OUTLINE = EffectInfo(OUTLINE_ID, "Outline", shape = ArrowShape())
    val ERASER = EffectInfo(ERASER_ID, "Eraser")
    const val MOTION_ID = "motion"
    val MOTION = EffectInfo(MOTION_ID, "Motion")
    const val THIS_ARROW = "arrow"
    private const val LIGHTNING = "lightning"
  }
}
