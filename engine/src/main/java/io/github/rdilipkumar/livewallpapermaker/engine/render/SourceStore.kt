package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.content.Context
import android.os.Handler
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import java.io.File

/** Creates and frees textures/decoders for the scenes on screen. Drawing thread only; [loader] does the slow parts. */
internal class SourceStore(
  private val context: Context,
  private val storage: StorageLayout,
  private val glHandler: Handler,
  private val loader: SourceLoader,
  private val onVideoFrame: () -> Unit,
) {
  /** A playing video and how fast its clock runs. */
  class Video(val source: VideoSource, var speed: Float)

  private val images = HashMap<String, ImageSource>() // by asset id
  private val videos = HashMap<String, Video>() // by VideoSharing key ("sceneId/...")
  private val videoOfLayer = HashMap<String, String>() // "sceneId/layerId" to VideoSharing key
  private val stickers = HashMap<String, StickerSource>() // by "sceneId/assetId"
  private val texts = HashMap<String, TextSource>() // by "sceneId/layerId"
  private val lives = HashMap<String, LiveMap>() // by "sceneId/layerId"
  var screenW = 1080
  var screenH = 1920

  /** Pictures are loaded at up to this many times the screen size (less saves memory and battery). */
  var imageScale = 1.5f
  private var videosStopped = false
  private var project: Project? = null

  private fun key(scene: Scene, layer: Layer) = "${scene.id}/${layer.id}"
  private fun stickerKey(sceneId: String, assetId: String) = "$sceneId/$assetId"

  /** File of a FONT asset, for text layers using a font the user added. */
  private val fontFile: (String) -> File? = { id ->
    project?.asset(id)?.takeIf { it.kind == AssetKind.FONT }?.let { storage.assetFile(it) }
  }

  fun media(scene: Scene, layer: Layer, asset: Asset): FrameSource? = when (asset.kind) {
    AssetKind.IMAGE -> images[asset.id]
    AssetKind.VIDEO -> videos[videoOfLayer[key(scene, layer)]]?.source
    AssetKind.STICKER -> stickers[stickerKey(scene.id, asset.id)]
    AssetKind.FONT -> null
  }

  fun text(scene: Scene, layer: Layer): TextSource? = texts[key(scene, layer)]

  fun live(scene: Scene, layer: Layer): LiveMap? = if (layer.live.isEmpty()) null else lives[key(scene, layer)]

  /** Makes sure every source the scene needs exists, and starts its videos. */
  fun prepare(scene: Scene, project: Project) {
    this.project = project
    prepareVideos(scene, project)
    for (layer in scene.layers) {
      if (!layer.visible) continue
      when (layer.type) {
        LayerType.MEDIA -> {
          prepareLive(scene, layer)
          prepareMedia(scene, project.asset(layer.assetId) ?: continue)
        }
        LayerType.TEXT -> prepareText(scene, layer)
        else -> Unit
      }
    }
  }

  private fun prepareVideos(scene: Scene, project: Project) {
    videoOfLayer.keys.removeAll { it.startsWith("${scene.id}/") }
    for (use in VideoSharing.plan(scene, project)) {
      val file = mediaFile(project.asset(use.assetId)!!) ?: continue
      videoOfLayer["${scene.id}/${use.layerId}"] = use.key
      val v = videos.getOrPut(use.key) { Video(VideoSource(file, glHandler, loader, onVideoFrame), use.speed) }
      if (v.speed != use.speed) {
        v.speed = use.speed
        v.source.clockJumped()
      }
      if (!videosStopped) v.source.start()
    }
  }

  private fun prepareLive(scene: Scene, layer: Layer) {
    if (layer.live.isEmpty()) return
    val k = key(scene, layer)
    if (lives[k]?.signature == LiveMap.signatureOf(layer.live)) return
    lives.remove(k)?.release()
    lives[k] = LiveMap(storage.assetsDir, layer.live, loader)
  }

  private fun prepareMedia(scene: Scene, asset: Asset) {
    when (asset.kind) {
      AssetKind.IMAGE -> if (asset.id !in images) {
        val maxSide = maxOf(1280, (maxOf(screenW, screenH) * imageScale).toInt()).coerceAtMost(4096)
        images[asset.id] = ImageSource(mediaFile(asset) ?: return, maxSide, loader)
      }
      AssetKind.STICKER -> {
        val k = stickerKey(scene.id, asset.id)
        if (k !in stickers) stickers[k] = StickerSource(mediaFile(asset) ?: return, asset.sticker ?: return, loader)
      }
      AssetKind.VIDEO, AssetKind.FONT -> Unit
    }
  }

  private fun prepareText(scene: Scene, layer: Layer) {
    val spec = layer.text ?: TextSpec()
    val t = texts.getOrPut(key(scene, layer)) { TextSource(context, spec, screenH, fontFile) }
    t.update(spec, screenH)
    t.refresh(System.currentTimeMillis())
  }

  private fun mediaFile(asset: Asset): File? {
    val file = storage.assetFile(asset)
    if (file.exists()) return file
    Log.w(TAG, "Media file ${file.name} is missing")
    return null
  }

  /** Frees everything not used by [scenes]. */
  fun retainOnly(scenes: Collection<Scene>, project: Project) {
    val keepImages = HashSet<String>()
    val keepVideos = HashSet<String>()
    val keepStickers = HashSet<String>()
    val keepTexts = HashSet<String>()
    val keepLives = HashSet<String>()
    for (s in scenes) {
      VideoSharing.plan(s, project).mapTo(keepVideos) { it.key }
      for (l in s.layers) {
        if (!l.visible) continue
        if (l.live.isNotEmpty()) keepLives += key(s, l)
        when (l.type) {
          LayerType.MEDIA -> project.asset(l.assetId)?.let { a ->
            if (a.kind == AssetKind.IMAGE) keepImages += a.id
            if (a.kind == AssetKind.STICKER) keepStickers += stickerKey(s.id, a.id)
          }
          LayerType.TEXT -> keepTexts += key(s, l)
          else -> Unit
        }
      }
    }
    images.freeAllBut(keepImages) { it.release() }
    videos.freeAllBut(keepVideos) { it.source.release() }
    stickers.freeAllBut(keepStickers) { it.release() }
    texts.freeAllBut(keepTexts) { it.release() }
    lives.freeAllBut(keepLives) { it.release() }
    videoOfLayer.values.removeAll { it !in videos }
  }

  private fun <T> HashMap<String, T>.freeAllBut(keep: Set<String>, free: (T) -> Unit) {
    keys.filter { it !in keep }.forEach { k -> remove(k)?.let(free) }
  }

  /** True when everything the scene shows has loaded, or won't load for now. */
  fun sceneSettled(scene: Scene, project: Project): Boolean = scene.layers.all { l ->
    if (!l.visible || l.type != LayerType.MEDIA) return@all true
    val asset = project.asset(l.assetId) ?: return@all true
    media(scene, l, asset)?.settled != false && live(scene, l)?.settled != false
  }

  /** Media of the scene with nothing to show for it: the file is missing or could not be loaded. */
  fun unusable(scene: Scene, project: Project): List<Layer> = scene.layers.filter { l ->
    if (!l.visible || l.type != LayerType.MEDIA) return@filter false
    val asset = project.asset(l.assetId) ?: return@filter false
    val source = media(scene, l, asset) ?: return@filter true
    val works = if (source is VideoSource) source.running else source.ready
    !works || live(scene, l)?.let { it.texture == 0 } == true
  }

  /** Advances all running videos. [sceneTimeUs] gives each scene's local time (null = it waits). */
  fun tickVideos(sceneTimeUs: (String) -> Long?) {
    for ((key, v) in videos) {
      val t = sceneTimeUs(key.substringBefore('/')) ?: continue
      v.source.tick((t * v.speed).toLong())
    }
  }

  fun latchVideos(): Boolean {
    var any = false
    for (v in videos.values) if (v.source.latch()) any = true
    return any
  }

  fun refreshTexts(nowMs: Long, sceneIds: Set<String>, force: Boolean = false): Boolean {
    var changed = false
    for ((key, t) in texts) if (key.substringBefore('/') in sceneIds && t.refresh(nowMs, force)) changed = true
    return changed
  }

  fun hasClockText(sceneId: String): Boolean =
    texts.any { (k, t) -> k.startsWith("$sceneId/") && t.hasClockTokens }

  /** Frees the decoders while hidden; the last picture stays in each texture. */
  fun stopVideos() {
    videosStopped = true
    videos.values.forEach { it.source.stop() }
  }

  /** Hidden for a while: see [VideoSource.park]. */
  fun parkVideos() {
    videosStopped = true
    videos.values.forEach { it.source.park() }
  }

  fun finishParking() = videos.values.forEach { it.source.finishParking() }

  fun startVideos() {
    videosStopped = false
    videos.values.forEach { it.source.restart() }
  }

  fun releaseAll() {
    retainOnly(emptyList(), project ?: return)
    videoOfLayer.clear()
  }

  /** Every running video, for offline export (which drives decoding itself). */
  fun allVideos(): Collection<Video> = videos.values

  private companion object {
    const val TAG = "LwmSources"
  }
}
