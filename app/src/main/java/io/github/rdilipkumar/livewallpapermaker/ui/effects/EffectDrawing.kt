package io.github.rdilipkumar.livewallpapermaker.ui.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import io.github.rdilipkumar.livewallpapermaker.data.CutoutTool
import io.github.rdilipkumar.livewallpapermaker.data.CutoutUnavailable
import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.data.ProjectRepository
import io.github.rdilipkumar.livewallpapermaker.data.Thumbnails
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectLibrary
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectLoopMaker
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectMaps
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectPicture
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectScene
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserMap
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserPhoto
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserStroke
import io.github.rdilipkumar.livewallpapermaker.engine.effects.MotionPlan
import io.github.rdilipkumar.livewallpapermaker.engine.effects.OutlineMap
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Pt
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.EdgeMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskFile
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import io.github.rdilipkumar.livewallpapermaker.ui.JobRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Opens a photo to draw effects on, and turns the result into a wallpaper project. */
class EffectDrawing(
  private val context: Context,
  private val repo: ProjectRepository,
  private val jobs: JobRunner,
  private val say: (String) -> Unit,
  /** The project open in the editor, which may be newer than its file. */
  private val openProject: () -> Project?,
  /** A loop is saved in this project; the app opens it. */
  private val onSaved: (Project) -> Unit,
) {
  private val _session = MutableStateFlow<EffectSession?>(null)
  val session: StateFlow<EffectSession?> = _session

  /** GL work stays on one thread (EGL contexts belong to a thread). */
  private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "lwm-effects") }.asCoroutineDispatcher()
  private val effects by lazy { EffectLibrary.load(context.assets) }

  fun open(uri: Uri, label: String = "Photo") = jobs.start("Opening the photo", failure = { "This photo could not be opened: ${it.message}" }) {
    _session.value = withContext(Dispatchers.IO) {
      val photo = decode(ImageDecoder.createSource(context.contentResolver, uri))
      EffectSession(photo, EraserPhoto.of(photo), label, effects, null)
    }
  }

  /** Opens the arrows a loop was made from, to change them. */
  fun reopen(project: Project, layer: Layer) {
    val scene = project.asset(layer.assetId)?.effects ?: return
    val source = project.asset(scene.sourceId) ?: return say("The photo this was drawn on is gone, so it can't be changed")
    jobs.start("Opening the photo", failure = { "This can't be changed any more: ${it.message}" }) {
      _session.value = withContext(Dispatchers.IO) {
        val photo = decode(ImageDecoder.createSource(repo.storage.assetFile(source)))
        val mask = scene.outlineFile?.let { MaskFile.read(File(repo.storage.assetsDir, it)) }
        val outline = when {
          mask != null -> OutlineMap.from(mask.third, mask.first, mask.second)?.let { Outline(it, null, mask) }
          scene.outlineStrokes != null -> outlineFrom(scene.outlineStrokes!!, EraserPhoto.of(photo))
          else -> scene.loop?.let { outlineFrom(it, photo) }
        }
        EffectSession(photo, EraserPhoto.of(photo), source.label, effects, EffectTarget(project.id, layer.id, source)).apply { restore(scene.arrows, outline, scene.eraser, scene.motion) }
      }
    }
  }

  fun close() {
    jobs.cancel()
    _session.value = null
  }

  private fun decode(source: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
    val w = info.size.width
    val h = info.size.height
    val s = min(1f, min(SHORT_SIDE / min(w, h).toFloat(), LONG_SIDE / max(w, h).toFloat()))
    if (s < 1f) decoder.setTargetSize(max(2, (w * s).roundToInt()), max(2, (h * s).roundToInt()))
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
  }.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }

  /** A loop drawn around the person or object. */
  fun outlineFrom(loop: List<Pt>, photo: Bitmap): Outline? {
    val w = OutlineMap.WIDTH
    val h = max(1, w * photo.height / photo.width)
    val k = min(w, h).toFloat()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
    var soft = loop
    repeat(2) {
      soft = soft.mapIndexed { i, p ->
        val a = soft[(i + soft.size - 1) % soft.size]
        val b = soft[(i + 1) % soft.size]
        Pt((a.x + 2 * p.x + b.x) / 4, (a.y + 2 * p.y + b.y) / 4)
      }
    }
    val path = Path().apply {
      soft.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * k, p.y * k) else lineTo(p.x * k, p.y * k) }
      close()
    }
    Canvas(bmp).drawPath(path, Paint().apply { color = Color.WHITE; isAntiAlias = true })
    val bytes = ByteArray(bmp.rowBytes * h)
    bmp.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(bytes))
    val mask = ByteArray(w * h) { bytes[it / w * bmp.rowBytes + it % w] }
    bmp.recycle()
    return OutlineMap.from(mask, w, h)?.let { Outline(it, loop, null) }
  }

  /** A person or object painted with the brush. */
  fun outlineFrom(strokes: List<EraserStroke>, photo: EraserPhoto): Outline? {
    val m = EraserMap.of(strokes, photo)
    val mask = ByteArray(m.w * m.h) { ((1 - m.stays(it % m.w, it / m.w)) * 255).roundToInt().toByte() }
    return OutlineMap.from(mask, m.w, m.h)?.let { Outline(it, null, null, strokes) }
  }

  /** Finds the person or object with the phone's own cut-out tool. The photo stays on the phone. */
  fun findOutline(s: EffectSession) = jobs.start("Finding the person", failure = {
    if (it is CutoutUnavailable) "${it.message}. Draw a loop around the person instead" else "That didn't work: ${it.message}"
  }) { progress ->
    val w = s.photo.width
    val h = s.photo.height
    val pixels = withContext(Dispatchers.Default) { IntArray(w * h).also { s.photo.getPixels(it, 0, w, 0, 0, w, h) } }
    val found = CutoutTool.findSubjects(context, pixels, w, h, progress::show)
    if (found.isEmpty()) return@start say("No person or object was found. Draw a loop around it instead")
    val outline = withContext(Dispatchers.Default) {
      val mw = OutlineMap.WIDTH
      val mh = max(1, mw * h / w)
      val mask = ByteArray(mw * mh) { i ->
        val at = min(h - 1, (i / mw) * h / mh) * w + min(w - 1, (i % mw) * w / mw)
        found.maxOf { it.mask[at].toInt() and 0xFF }.toByte()
      }
      OutlineMap.from(mask, mw, mh)?.let { Outline(it, null, Triple(mw, mh, mask)) }
    } ?: return@start say("No clear outline was found. Draw a loop around it instead")
    s.checkpoint()
    s.useOutline(outline)
    say("Outlined. Aura hugs it, and effects can go behind it")
  }

  fun save(s: EffectSession) {
    if (s.arrows.none { it.fx in s.effects.map { e -> e.id } }) return say("Draw an arrow first")
    val label = "Making your loop"
    jobs.start(label, failure = { "Nothing was saved: ${it.message}" }) { progress ->
      val id = Ids.new("a")
      val out = File(repo.storage.assetsDir, "$id.mp4")
      out.parentFile?.mkdirs()
      val ctx = currentCoroutineContext()
      val made = withContext(dispatcher) {
        val picture = EffectPicture(s.photo, s.outline?.map, EffectMaps.of(s.arrows, s.strokes, s.eraserPhoto, s.maps), MotionPlan(s.motion))
        EffectLoopMaker.make(context.assets, s.effects, picture, s.arrows, out, isCancelled = { !ctx.isActive }) { progress.show(label, it) }
      }
      val project = withContext(Dispatchers.IO) { store(s, id, made) }
      _session.value = null
      onSaved(project)
      say("Your loop is ready. Tap Apply to use it as your wallpaper")
    }
  }

  private fun store(s: EffectSession, id: String, made: EffectLoopMaker.Result): Project {
    val dir = repo.storage.assetsDir
    val source = s.target?.source ?: Ids.new("a").let { photoId ->
      s.photo.saveTo(File(dir, "$photoId.jpg"), Bitmap.CompressFormat.JPEG, 95)
      Thumbnails.write(repo.storage, photoId, s.photo)
      Asset(photoId, AssetKind.IMAGE, "$photoId.jpg", s.photo.width, s.photo.height, label = s.label)
    }
    Thumbnails.write(repo.storage, id, made.poster)
    val maskName = s.outline?.mask?.let { (w, h, mask) -> "$id.mask".also { MaskFile.write(File(dir, it), w, h, mask) } }
    val loop = Asset(
      id, AssetKind.VIDEO, "$id.mp4", made.width, made.height, made.durationMs, label = s.label,
      effects = EffectScene(source.id, s.arrows, s.outline?.loop, maskName, s.strokes, s.outline?.strokes, s.motion),
    )
    val old = s.target?.let { t -> openProject()?.takeIf { it.id == t.projectId } ?: repo.load(t.projectId) ?: throw IOException("the wallpaper was deleted") }
    val now = System.currentTimeMillis()
    val project = if (old != null) old.copy(
      assets = old.assets + loop,
      scenes = old.scenes.map { sc -> sc.copy(layers = sc.layers.map { if (it.id == s.target.layerId) it.copy(assetId = id) else it }) },
    ) else Project(
      Ids.new("p"), name = "Photo with ${s.arrows.map { a -> s.infoOf(a).name.lowercase() }.distinct().take(2).joinToString(" and ")}",
      assets = listOf(source, loop), createdAt = now, updatedAt = now,
      scenes = listOf(Scene(Ids.new("s"), layers = listOf(Layer(Ids.new("l"), name = s.label.take(24), assetId = id, edges = EdgeMode.MIRROR)))),
    )
    val saved = repo.save(project.copy(settings = project.settings.copy(fpsCap = max(project.settings.fpsCap, EffectLoopMaker.FPS))))
    repo.savePoster(saved.id, made.poster)
    made.poster.recycle()
    return saved
  }

  private companion object {
    const val SHORT_SIDE = 1080
    const val LONG_SIDE = 2400
  }
}
