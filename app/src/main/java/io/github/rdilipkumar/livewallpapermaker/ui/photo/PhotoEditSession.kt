package io.github.rdilipkumar.livewallpapermaker.ui.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.rdilipkumar.livewallpapermaker.data.CutoutTool
import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.engine.creator.MaskOps
import io.github.rdilipkumar.livewallpapermaker.engine.creator.Resample
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.PhotoEdit
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskFile
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskRect
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.Masks
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class PeTab(val label: String) { CROP("Crop"), ERASE("Erase"), SELECT("Select"), EDGES("Edges"), LAYERS("New layers") }

enum class PeTool { PAN, CROP, ERASE, RESTORE, MAGIC_ERASE, SEL_BRUSH, SEL_LASSO, SEL_WAND, SEL_AUTO }

/** What happens to this layer (what's left after taking parts out). */
enum class BackgroundChoice(val label: String) { KEEP("Keep"), BLUR("Blur"), DIM("Darken"), HIDE("Hide") }

/** Turn, mirror and crop (fractions of the turned picture). */
data class Geo(val rotation: Int = 0, val flipH: Boolean = false, val l: Float = 0f, val t: Float = 0f, val r: Float = 1f, val b: Float = 1f) {
  val isDefault: Boolean get() = rotation == 0 && !flipH && l <= 0f && t <= 0f && r >= 1f && b >= 1f
}

/** A part taken out into its own layer. Its files are written as soon as it's made, so it costs no memory. */
class NewPart(val id: String, name: String, val maskFile: File, val pixelsFile: File?, val thumb: ImageBitmap) {
  var name by mutableStateOf(name)
}

/**
 * Everything the photo editor works on, at the photo's own size:
 * [pixels] (the photo plus any filled-in areas), [keep] (what shows in this layer) and [sel] (the current choice).
 * Brush work runs on the main thread (it's quick); bigger jobs run in the background while [busy] is set.
 */
class PhotoEditSession private constructor(
  val layerId: String,
  val source: Asset,
  val original: Asset,
  val w: Int,
  val h: Int,
  var pixels: IntArray,
  var keep: ByteArray,
  private var pixelsEdited: Boolean,
  geo: Geo,
  private val workDir: File,
  private val sourceFile: File,
) {
  var sel = ByteArray(w * h)

  // ---- UI state ----
  var tab by mutableStateOf(PeTab.ERASE)
  var tool by mutableStateOf(PeTool.ERASE)
  var brushSize by mutableFloatStateOf(26f) // dp on screen
  var softness by mutableFloatStateOf(0.35f)
  var tolerance by mutableFloatStateOf(0.12f)
  var connected by mutableStateOf(true)
  var selAdd by mutableStateOf(true)
  var ghost by mutableStateOf(true)
  var geo by mutableStateOf(geo)
  var aspect by mutableStateOf<Float?>(null)
  val parts = mutableStateListOf<NewPart>()
  var autoDepth by mutableStateOf(true)
  var background by mutableStateOf(BackgroundChoice.KEEP)
  var busy by mutableStateOf<String?>(null)
  var found by mutableStateOf<List<CutoutTool.Found>>(emptyList())
  var selectionEmpty by mutableStateOf(true)
  var mainChanged by mutableStateOf(false)
  var canUndo by mutableStateOf(false)
  var canRedo by mutableStateOf(false)

  /** Goes up whenever a preview picture changes, so the canvas redraws. */
  var version by mutableIntStateOf(0)

  // ---- Previews (at most PREVIEW_SIDE, so drawing and updating stay fast) ----
  private val ps = min(1f, PREVIEW_SIDE.toFloat() / max(w, h))
  val pw = max(1, (w * ps).roundToInt())
  val ph = max(1, (h * ps).roundToInt())
  private val photoBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
  private val keepBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ALPHA_8)
  private val selBmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ALPHA_8)
  private val keepBuf = ByteArray(keepBmp.rowBytes * ph)
  private val selBuf = ByteArray(selBmp.rowBytes * ph)
  val photo: ImageBitmap = photoBmp.asImageBitmap()
  val keepImage: ImageBitmap = keepBmp.asImageBitmap()
  val selImage: ImageBitmap = selBmp.asImageBitmap()

  init {
    refreshPhoto()
    refreshMask(keep, keepBmp, keepBuf, null)
    refreshMask(sel, selBmp, selBuf, null)
  }

  /** Anything to save: a change to this layer or new layers. */
  val hasChanges: Boolean get() = if (areaMode != null) !selectionEmpty else mainChanged || parts.isNotEmpty()

  fun refreshPhoto() {
    photoBmp.setPixels(Resample.down(pixels, w, h, pw, ph), 0, pw, 0, 0, pw, ph)
    version++
  }

  private fun refreshMask(m: ByteArray, bmp: Bitmap, buf: ByteArray, rect: MaskRect?) {
    val stride = bmp.rowBytes
    val x0 = if (rect == null) 0 else max(0, (rect.l * ps).toInt() - 1)
    val x1 = if (rect == null) pw else min(pw, (rect.r * ps).toInt() + 2)
    val y0 = if (rect == null) 0 else max(0, (rect.t * ps).toInt() - 1)
    val y1 = if (rect == null) ph else min(ph, (rect.b * ps).toInt() + 2)
    for (y in y0 until y1) {
      val sy = min(h - 1, ((y + 0.5f) / ps).toInt())
      for (x in x0 until x1) {
        val sx = min(w - 1, ((x + 0.5f) / ps).toInt())
        buf[y * stride + x] = m[sy * w + sx]
      }
    }
    bmp.copyPixelsFromBuffer(ByteBuffer.wrap(buf))
    version++
  }

  fun refreshKeep(rect: MaskRect? = null) = refreshMask(keep, keepBmp, keepBuf, rect)
  fun refreshSel(rect: MaskRect? = null) {
    refreshMask(sel, selBmp, selBuf, rect)
    if (rect == null) selectionEmpty = MaskOps.isEmpty(sel)
  }

  // ---------------- Undo ----------------

  private class Snap(
    val keep: ByteArray?, val sel: ByteArray?, val pixels: IntArray?,
    val pixelsEdited: Boolean, val geo: Geo, val parts: List<NewPart>, val mainChanged: Boolean,
  ) {
    val bytes: Long = (keep?.size ?: 0).toLong() + (sel?.size ?: 0) + (pixels?.size ?: 0) * 4L
  }

  private val undo = ArrayDeque<Snap>()
  private val redo = ArrayDeque<Snap>()

  private fun snap(keep: Boolean, sel: Boolean, pixels: Boolean) = Snap(
    if (keep) this.keep.copyOf() else null, if (sel) this.sel.copyOf() else null, if (pixels) this.pixels.copyOf() else null,
    pixelsEdited, geo, parts.toList(), mainChanged,
  )

  /** Remembers the current state before a change, for Undo. */
  fun checkpoint(keep: Boolean = false, sel: Boolean = false, pixels: Boolean = false) {
    undo.addLast(snap(keep, sel, pixels))
    redo.clear()
    var total = undo.sumOf { it.bytes }
    while (undo.size > 1 && total > UNDO_BYTES) total -= undo.removeFirst().bytes
    canUndo = true
    canRedo = false
  }

  private fun restore(s: Snap) {
    s.keep?.let { keep = it; refreshKeep() }
    s.sel?.let { sel = it; refreshSel() }
    s.pixels?.let { pixels = it; refreshPhoto() }
    pixelsEdited = s.pixelsEdited
    geo = s.geo
    parts.clear(); parts.addAll(s.parts)
    mainChanged = s.mainChanged
  }

  fun undo() {
    val s = undo.removeLastOrNull() ?: return
    redo.addLast(snap(s.keep != null, s.sel != null, s.pixels != null))
    restore(s)
    canUndo = undo.isNotEmpty(); canRedo = true
  }

  fun redo() {
    val s = redo.removeLastOrNull() ?: return
    undo.addLast(snap(s.keep != null, s.sel != null, s.pixels != null))
    restore(s)
    canUndo = true; canRedo = redo.isNotEmpty()
  }

  // ---------------- Brushes and lasso (main thread) ----------------

  private var strokeX = 0f
  private var strokeY = 0f
  private var strokeTool = PeTool.PAN

  /** [radius] is in photo pixels. */
  fun beginStroke(t: PeTool, x: Float, y: Float, radius: Float) {
    strokeTool = t
    checkpoint(keep = t == PeTool.ERASE || t == PeTool.RESTORE, sel = t == PeTool.SEL_BRUSH)
    strokeX = x; strokeY = y
    paint(x, y, x, y, radius)
  }

  fun strokeTo(x: Float, y: Float, radius: Float) {
    paint(strokeX, strokeY, x, y, radius)
    strokeX = x; strokeY = y
  }

  fun endStroke() {
    if (strokeTool == PeTool.SEL_BRUSH) selectionEmpty = MaskOps.isEmpty(sel)
    strokeTool = PeTool.PAN
  }

  private fun paint(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float) {
    val r = MaskRect()
    val hard = 1f - softness
    when (strokeTool) {
      PeTool.ERASE -> { MaskOps.line(keep, w, h, x0, y0, x1, y1, radius, hard, add = false, changed = r); mainChanged = true; refreshKeep(r) }
      PeTool.RESTORE -> { MaskOps.line(keep, w, h, x0, y0, x1, y1, radius, hard, add = true, changed = r); mainChanged = true; refreshKeep(r) }
      PeTool.SEL_BRUSH -> { MaskOps.line(sel, w, h, x0, y0, x1, y1, radius, hard, add = selAdd, changed = r); refreshSel(r) }
      else -> Unit
    }
  }

  /** Fills the drawn loop ([pts] in photo pixels) into the choice. */
  fun lasso(pts: FloatArray) {
    if (pts.size < 6) return
    checkpoint(sel = true)
    val r = MaskRect()
    MaskOps.polygon(sel, w, h, pts, add = selAdd, changed = r)
    refreshSel()
  }

  // ---------------- Background jobs ----------------

  private suspend fun <T> work(label: String, block: suspend () -> T): T {
    busy = label
    try {
      return withContext(Dispatchers.Default) { block() }
    } finally {
      busy = null
    }
  }

  /** Magic wand / magic erase at photo pixel ([x], [y]). */
  suspend fun wandAt(x: Int, y: Int, erase: Boolean) {
    val picked = work("Finding that colour") { MaskOps.wand(pixels, w, h, x, y, tolerance, connected) }
    if (erase) {
      checkpoint(keep = true)
      MaskOps.subtract(keep, picked)
      mainChanged = true
      refreshKeep()
    } else {
      checkpoint(sel = true)
      if (selAdd) MaskOps.union(sel, picked) else MaskOps.subtract(sel, picked)
      refreshSel()
    }
  }

  suspend fun findSubjects(context: Context) {
    found = work("Looking for people, animals and things") {
      CutoutTool.findSubjects(context, pixels, w, h, onStatus = { s, _ -> busy = s })
    }
  }

  /** Adds (or with Remove mode, takes away) a found subject to the choice. */
  fun useFound(f: CutoutTool.Found) {
    checkpoint(sel = true)
    if (selAdd) MaskOps.union(sel, f.mask) else MaskOps.subtract(sel, f.mask)
    refreshSel()
  }

  /** The found subject under photo pixel ([x], [y]), if any. */
  fun foundAt(x: Int, y: Int): CutoutTool.Found? =
    if (x !in 0 until w || y !in 0 until h) null else found.firstOrNull { MaskOps.v(it.mask, y * w + x) > 127 }

  fun selectAll() { checkpoint(sel = true); sel.fill(255.toByte()); refreshSel() }
  fun selectNone() { checkpoint(sel = true); sel.fill(0); refreshSel() }
  fun invertSelection() { checkpoint(sel = true); MaskOps.invert(sel); refreshSel() }

  /** Chooses exactly what shows in this layer now (handy before "new layer"). */
  fun selectVisible() { checkpoint(sel = true); keep.copyInto(sel); refreshSel() }

  fun eraseSelection() {
    checkpoint(keep = true)
    MaskOps.subtract(keep, sel)
    mainChanged = true
    refreshKeep()
  }

  fun keepOnlySelection() {
    checkpoint(keep = true)
    MaskOps.intersect(keep, sel)
    mainChanged = true
    refreshKeep()
  }

  fun restoreSelection() {
    checkpoint(keep = true)
    MaskOps.union(keep, sel)
    mainChanged = true
    refreshKeep()
  }

  suspend fun fillSelection() {
    checkpoint(pixels = true)
    work("Filling from the surroundings") {
      MaskOps.fillHole(pixels, w, h, MaskOps.growShrink(sel, w, h, max(2f, max(w, h) / 400f)))
    }
    pixelsEdited = true
    mainChanged = true
    refreshPhoto()
  }

  fun colourSelection(color: Int) {
    checkpoint(pixels = true)
    MaskOps.fillColor(pixels, sel, color)
    pixelsEdited = true
    mainChanged = true
    refreshPhoto()
  }

  /**
   * Copies the chosen part (as far as it shows in this layer) into a new layer. With [takeOut], the gap it
   * leaves in this layer is filled from the surroundings, so there's no double when the layers move apart.
   */
  suspend fun newLayerFromSelection(name: String, takeOut: Boolean): Boolean {
    val partMask = sel.copyOf().also { MaskOps.intersect(it, keep) }
    if (MaskOps.isEmpty(partMask, 20)) return false
    checkpoint(sel = true, pixels = takeOut)
    val id = Ids.new("part")
    val part = work("Making the new layer") {
      workDir.mkdirs()
      val maskFile = File(workDir, "$id.mask")
      MaskFile.write(maskFile, w, h, partMask)
      val pxFile = if (pixelsEdited) File(workDir, "$id-px.jpg").also { f -> writeJpeg(f, pixels, w, h) } else null
      NewPart(id, name, maskFile, pxFile, thumbOf(pixels, partMask))
    }
    // The newest part goes in front of the list (front-most layer first).
    parts.add(0, part)
    if (takeOut) {
      work("Filling the gap") {
        MaskOps.fillHole(pixels, w, h, MaskOps.growShrink(partMask, w, h, max(2f, max(w, h) / 300f)))
      }
      pixelsEdited = true
      mainChanged = true
      refreshPhoto()
    }
    sel.fill(0)
    refreshSel()
    return true
  }

  fun movePart(part: NewPart, towardsFront: Boolean) {
    val i = parts.indexOf(part)
    val j = if (towardsFront) i - 1 else i + 1
    if (i < 0 || j !in parts.indices) return
    checkpoint()
    parts.add(j, parts.removeAt(i))
  }

  fun removePart(part: NewPart) {
    checkpoint()
    parts.remove(part)
  }

  /** Set when the editor is only used to paint a moving part (no other changes are saved). */
  var areaMode by mutableStateOf<LiveKind?>(null)
    private set
  var areaReplace: Int? = null
    private set

  fun startPainting(kind: LiveKind, replace: Int?) {
    areaMode = kind
    areaReplace = replace
    tab = PeTab.SELECT
    tool = PeTool.SEL_BRUSH
    selAdd = true
  }

  /** Writes the painted part as a mask shaped like the finished picture (turned and cropped the same way). */
  fun writeAreaMask(assetsDir: File): String {
    val g = geo
    val (out, ow, oh) = MaskOps.compose(IntArray(w * h), sel, w, h, g.rotation, g.flipH, g.l, g.t, g.r, g.b)
    val mask = ByteArray(ow * oh) { (out[it] ushr 24).toByte() }
    // A soft edge so the moving part blends into the still picture.
    val soft = MaskOps.blur(mask, ow, oh, max(2f, max(ow, oh) / 250f))
    val name = Ids.new("live") + ".mask"
    MaskFile.write(File(assetsDir, name), ow, oh, soft)
    return name
  }

  /** Set when the editor was opened with "Make 3D": it splits the photo as soon as it opens. */
  var startWithAutoSplit = false

  /**
   * One tap: every person, animal or thing the cut-out tool finds becomes its own layer, and the background
   * behind them is filled in. Works on the whole photo, so a crop doesn't matter. Returns how many layers were made.
   */
  suspend fun autoSplit(context: Context): Int {
    if (found.isEmpty()) findSubjects(context)
    // Lower in the picture usually means nearer, so those are made last and end up in front.
    var n = 0
    found.sortedBy { it.bottom }.forEachIndexed { i, f ->
      f.mask.copyInto(sel)
      refreshSel()
      if (newLayerFromSelection("Subject ${i + 1}", takeOut = true)) n++
    }
    return n
  }

  // ---- Edges ----

  private suspend fun edge(label: String, f: (ByteArray) -> ByteArray) {
    checkpoint(keep = true)
    val out = work(label) { f(keep) }
    keep = out
    mainChanged = true
    refreshKeep()
  }

  suspend fun feather(px: Float) = edge("Softening the edges") { MaskOps.blur(it, w, h, px) }
  suspend fun growShrink(px: Float) = edge(if (px > 0) "Moving the edge out" else "Moving the edge in") { MaskOps.growShrink(it, w, h, px) }
  suspend fun smoothEdges() = edge("Smoothing the edges") { MaskOps.smooth(it, w, h, max(1.5f, max(w, h) / 900f)) }
  suspend fun snapEdges() = edge("Snapping to the picture") { MaskOps.snapToPicture(pixels, it, w, h, radiusPx = max(4f, max(w, h) / 220f)) }

  suspend fun cleanEdgeColours() {
    checkpoint(pixels = true)
    work("Cleaning the edge colours") { MaskOps.cleanEdgeColours(pixels, keep, w, h, reach = min(60, max(12, max(w, h) / 80))) }
    pixelsEdited = true
    mainChanged = true
    refreshPhoto()
  }

  fun restoreAll() {
    checkpoint(keep = true)
    keep.fill(255.toByte())
    mainChanged = true
    refreshKeep()
  }

  // ---- Crop and turn ----

  val turnedW: Int get() = if (geo.rotation % 180 == 0) w else h
  val turnedH: Int get() = if (geo.rotation % 180 == 0) h else w

  fun setCrop(l: Float, t: Float, r: Float, b: Float, record: Boolean) {
    if (record) checkpoint()
    geo = geo.copy(l = l.coerceIn(0f, 1f), t = t.coerceIn(0f, 1f), r = r.coerceIn(0f, 1f), b = b.coerceIn(0f, 1f))
    mainChanged = true
  }

  /** Turns a quarter clockwise (or back); the crop frame turns with the picture. */
  fun turn(clockwise: Boolean) {
    checkpoint()
    val g = geo
    // The mirror is applied after turning, so on a mirrored photo the turn goes the other way inside.
    val delta = if (clockwise != g.flipH) 90 else 270
    geo = if (clockwise) Geo((g.rotation + delta) % 360, g.flipH, 1f - g.b, g.l, 1f - g.t, g.r)
    else Geo((g.rotation + delta) % 360, g.flipH, g.t, 1f - g.r, g.b, 1f - g.l)
    applyAspect()
    mainChanged = true
  }

  fun mirror() {
    checkpoint()
    val g = geo
    geo = g.copy(flipH = !g.flipH, l = 1f - g.r, r = 1f - g.l)
    mainChanged = true
  }

  fun resetGeo() {
    checkpoint()
    geo = Geo()
    aspect = null
    mainChanged = true
  }

  /** Fits the biggest frame of the chosen shape ([aspect] = width / height) in the middle of the current one. */
  fun applyAspect() {
    val a = aspect ?: return
    val g = geo
    val cw = (g.r - g.l) * turnedW
    val ch = (g.b - g.t) * turnedH
    var nw = cw
    var nh = cw / a
    if (nh > ch) { nh = ch; nw = ch * a }
    val cx = (g.l + g.r) / 2f * turnedW
    val cy = (g.t + g.b) / 2f * turnedH
    geo = g.copy(l = (cx - nw / 2) / turnedW, r = (cx + nw / 2) / turnedW, t = (cy - nh / 2) / turnedH, b = (cy + nh / 2) / turnedH)
  }

  // ---------------- Saving ----------------

  /** A finished picture written into the asset folder. */
  class Built(val asset: Asset, val bitmap: Bitmap)

  /** Builds this layer's new picture (or null if it didn't change) and one per new part. Runs in the background. */
  suspend fun build(assetsDir: File): Pair<Built?, List<Pair<NewPart, Built>>> = work("Saving") {
    assetsDir.mkdirs()
    val g = geo
    val main = if (mainChanged) {
      val id = Ids.new("a")
      val maskName = if (MaskOps.isFull(keep)) null else "$id.mask"
      maskName?.let { MaskFile.write(File(assetsDir, it), w, h, keep) }
      val pxName = if (pixelsEdited) "$id-px.jpg".also { writeJpeg(File(assetsDir, it), pixels, w, h) } else null
      writeResult(
        assetsDir, id, pixels, if (maskName == null) null else keep, g, original.label,
        PhotoEdit(source.id, pxName, maskName, g.rotation, g.flipH, g.l, g.t, g.r, g.b),
      )
    } else null
    var sourcePixels: IntArray? = null
    val built = parts.reversed().map { part ->
      val id = Ids.new("a")
      val (mw, mh, mask) = MaskFile.read(part.maskFile)
      val partMask = if (mw == w && mh == h) mask else Masks.resize(mask, mw, mh, w, h)
      val px = if (part.pixelsFile != null) decodePixels(part.pixelsFile, w, h) else sourcePixels ?: decodePixels(sourceFile, w, h).also { sourcePixels = it }
      val maskName = "$id.mask"
      part.maskFile.copyTo(File(assetsDir, maskName), overwrite = true)
      val pxName = part.pixelsFile?.let { f -> "$id-px.jpg".also { f.copyTo(File(assetsDir, it), overwrite = true) } }
      part to writeResult(assetsDir, id, px, partMask, g, part.name, PhotoEdit(source.id, pxName, maskName, g.rotation, g.flipH, g.l, g.t, g.r, g.b))
    }
    main to built
  }

  private fun writeResult(dir: File, id: String, px: IntArray, mask: ByteArray?, g: Geo, label: String, edit: PhotoEdit): Built {
    val (out, ow, oh) = MaskOps.compose(px, mask, w, h, g.rotation, g.flipH, g.l, g.t, g.r, g.b)
    val alpha = mask != null && out.any { (it ushr 24) < 255 }
    val bmp = Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
    val name = if (alpha) "$id.png" else "$id.jpg"
    bmp.saveTo(File(dir, name), if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (alpha) 100 else 93)
    return Built(Asset(id, AssetKind.IMAGE, name, ow, oh, hasAlpha = alpha, label = label, edit = edit), bmp)
  }

  /** A small picture of just the part (its own box), on the app's dark grey. */
  private fun thumbOf(px: IntArray, mask: ByteArray): ImageBitmap {
    val b = Masks.bounds(mask, w, h, 20) ?: MaskRect(0, 0, w, h)
    val bw = b.r - b.l
    val bh = b.b - b.t
    val s = min(1f, 160f / max(bw, bh))
    val tw = max(1, (bw * s).roundToInt())
    val th = max(1, (bh * s).roundToInt())
    val out = IntArray(tw * th)
    for (y in 0 until th) for (x in 0 until tw) {
      val i = (b.t + min(bh - 1, ((y + 0.5f) / s).toInt())) * w + b.l + min(bw - 1, ((x + 0.5f) / s).toInt())
      out[y * tw + x] = MaskOps.mix(0xFF2A2E3A.toInt(), px[i], MaskOps.v(mask, i) / 255f) or 0xFF000000.toInt()
    }
    return Bitmap.createBitmap(out, tw, th, Bitmap.Config.ARGB_8888).asImageBitmap()
  }

  /** A see-through preview of a mask (for showing found subjects). */
  fun maskPreview(m: ByteArray): ImageBitmap {
    val bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ALPHA_8)
    val stride = bmp.rowBytes
    val buf = ByteArray(stride * ph)
    for (y in 0 until ph) {
      val sy = min(h - 1, ((y + 0.5f) / ps).toInt())
      for (x in 0 until pw) buf[y * stride + x] = m[sy * w + min(w - 1, ((x + 0.5f) / ps).toInt())]
    }
    bmp.copyPixelsFromBuffer(ByteBuffer.wrap(buf))
    return bmp.asImageBitmap()
  }

  /** Drops the last checkpoint and goes back to it, without offering Redo (a stroke cut short by a second finger). */
  fun cancelStroke() {
    val s = undo.removeLastOrNull() ?: return
    restore(s)
    canUndo = undo.isNotEmpty()
    strokeTool = PeTool.PAN
  }

  /** Deletes the editor's scratch files. */
  fun cleanup() {
    workDir.deleteRecursively()
  }

  companion object {
    const val PREVIEW_SIDE = 1400
    const val MAX_SIDE = 2560

    /** Undo steps hold whole pictures: at most 140 MB, and never more than a quarter of what this phone gives the app. */
    val UNDO_BYTES = min(140L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 4)

    private fun writeJpeg(f: File, px: IntArray, w: Int, h: Int) {
      val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      bmp.setPixels(px, 0, w, 0, 0, w, h)
      try {
        bmp.saveTo(f, Bitmap.CompressFormat.JPEG, 96)
      } finally {
        bmp.recycle()
      }
    }

    /** Decodes a picture file to opaque ARGB at exactly w x h. */
    fun decodePixels(file: File, w: Int, h: Int): IntArray {
      val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
        if (info.size.width != w || info.size.height != h) d.setTargetSize(w, h)
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      }
      val out = IntArray(w * h)
      bmp.getPixels(out, 0, w, 0, 0, w, h)
      bmp.recycle()
      for (i in out.indices) out[i] = out[i] or 0xFF000000.toInt()
      return out
    }

    /**
     * Opens the photo of [layerId]'s asset for editing. An asset made earlier by the editor opens from its
     * untouched original with the same changes, so nothing is lost.
     */
    suspend fun open(project: Project, layerId: String, assetsDir: File, cacheDir: File): PhotoEditSession = withContext(Dispatchers.IO) {
      val layer = project.scenes.flatMap { it.layers }.firstOrNull { it.id == layerId } ?: throw IOException("That layer is gone")
      val asset = project.asset(layer.assetId)?.takeIf { it.kind == AssetKind.IMAGE } ?: throw IOException("Only photos can be edited here")
      val edit = asset.edit
      val src = edit?.sourceId?.let { project.asset(it) }?.takeIf { File(assetsDir, it.file).exists() }
      val workDir = File(cacheDir, "photo-edit").apply { deleteRecursively(); mkdirs() }
      if (edit != null && src != null) {
        val srcFile = File(assetsDir, src.file)
        val (w, h) = decodeSize(srcFile)
        val pxFile = edit.pixelsFile?.let { File(assetsDir, it) }?.takeIf { it.exists() }
        val pixels = decodePixels(pxFile ?: srcFile, w, h)
        val keep = edit.maskFile?.let { File(assetsDir, it) }?.takeIf { it.exists() }?.let { f ->
          val (mw, mh, m) = MaskFile.read(f)
          if (mw == w && mh == h) m else Masks.resize(m, mw, mh, w, h)
        } ?: ByteArray(w * h) { 255.toByte() }
        PhotoEditSession(
          layerId, src, asset, w, h, pixels, keep, pxFile != null,
          Geo(edit.rotation, edit.flipH, edit.cropLeft, edit.cropTop, edit.cropRight, edit.cropBottom), workDir, srcFile,
        )
      } else {
        // A plain photo (or a see-through PNG): its own transparency becomes what shows.
        val file = File(assetsDir, asset.file)
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
          val s = min(1f, MAX_SIDE.toFloat() / max(info.size.width, info.size.height))
          if (s < 1f) d.setTargetSize(max(1, (info.size.width * s).roundToInt()), max(1, (info.size.height * s).roundToInt()))
          d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val w = bmp.width
        val h = bmp.height
        val raw = IntArray(w * h)
        bmp.getPixels(raw, 0, w, 0, 0, w, h)
        bmp.recycle()
        val keep = ByteArray(w * h) { (raw[it] ushr 24).toByte() }
        val pixels = IntArray(w * h) { raw[it] or 0xFF000000.toInt() }
        PhotoEditSession(layerId, asset, asset, w, h, pixels, keep, false, Geo(), workDir, file)
      }
    }

    private fun decodeSize(f: File): Pair<Int, Int> {
      val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(f.path, o)
      if (o.outWidth <= 0) throw IOException("This photo can't be opened")
      val s = min(1f, MAX_SIDE.toFloat() / max(o.outWidth, o.outHeight))
      return max(1, (o.outWidth * s).roundToInt()) to max(1, (o.outHeight * s).roundToInt())
    }
  }
}
