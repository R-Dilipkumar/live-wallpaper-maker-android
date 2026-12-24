package io.github.rdilipkumar.livewallpapermaker.ui.editor

import android.net.Uri
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.data.CutoutUnavailable
import io.github.rdilipkumar.livewallpapermaker.data.DepthPhotoMaker
import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.data.MediaImporter
import io.github.rdilipkumar.livewallpapermaker.data.NoSubjectFound
import io.github.rdilipkumar.livewallpapermaker.data.PickedMedia
import io.github.rdilipkumar.livewallpapermaker.engine.creator.BakeOptions
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.Crop
import io.github.rdilipkumar.livewallpapermaker.engine.model.EdgeMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Fit
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transform
import io.github.rdilipkumar.livewallpapermaker.ui.JobRunner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** A picked video/GIF waiting for the user to choose trim and loop options. */
data class PendingClip(val media: PickedMedia?, val targetLayerId: String?, val reprepare: Asset? = null)

enum class PickKind { MEDIA, DEPTH_PHOTO }

data class PickRequest(val kind: PickKind, val targetLayerId: String?)

/** Brings photos, videos, GIFs, 3D photos and fonts into the project being edited. */
class MediaActions(
  private val scope: CoroutineScope,
  private val editor: ProjectEditor,
  private val jobs: JobRunner,
  private val importer: MediaImporter,
  private val depthMaker: DepthPhotoMaker,
  val storage: StorageLayout,
  private val say: (String) -> Unit,
) {
  val pendingClip = MutableStateFlow<PendingClip?>(null)

  /** The editor watches this and opens the matching picker (used to start the 3D photo template). */
  val pickRequest = MutableStateFlow<PickRequest?>(null)

  /** A photo, GIF or video was picked for [targetLayerId] (null = new layer). */
  fun onPicked(uri: Uri, targetLayerId: String?) {
    scope.launch {
      try {
        when (val media = importer.inspect(uri)) {
          is PickedMedia.Image -> jobs.start("Preparing ${media.label}") { attach(importer.importImage(media.uri, media.label), targetLayerId) }
          else -> pendingClip.value = PendingClip(media, targetLayerId)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e("LwmImport", "Could not use the picked file", e)
        say(e.message ?: "This file could not be used")
      }
    }
  }

  /** Makes a 3D photo from [uri] and adds its layers (background, optional clock, subject) to the current scene. */
  fun makeDepthPhoto(uri: Uri, withClock: Boolean = true) {
    val sceneId = editor.currentScene?.id ?: return
    jobs.start("Preparing 3D photo") { progress ->
      val label = withContext(Dispatchers.IO) { importer.displayName(uri) }
      try {
        val photo = depthMaker.make(uri, label, progress::show)
        editor.addLayers(DepthPhotoMaker.layers(photo, withClock), listOf(photo.background, photo.subject, photo.original), sceneId)
        say("3D photo ready. Tilt your phone or move the slider to see the depth.")
      } catch (e: CutoutUnavailable) {
        addCard(uri, label, withClock, sceneId, progress, e)
      } catch (e: NoSubjectFound) {
        addCard(uri, label, withClock, sceneId, progress, e)
      }
    }
  }

  /** Plan B that works everywhere: a floating photo card. */
  private suspend fun addCard(uri: Uri, label: String, withClock: Boolean, sceneId: String, progress: JobRunner.Progress, reason: IOException) {
    Log.w("LwmImport", "No cut-out for $label, making a card instead", reason)
    progress.show("Making a 3D card", 0.8f)
    val asset = importer.importImage(uri, label)
    val layers = DepthPhotoMaker.cardLayers(asset, withClock)
    editor.addLayers(layers, listOf(asset), sceneId, select = layers[1])
    say("${reason.message}, so you got a floating 3D card instead. Tilt to see it.")
  }

  /** A transparent GIF kept as an animated sticker. */
  fun startSticker(pending: PendingClip) {
    val gif = pending.media as? PickedMedia.Gif ?: return
    pendingClip.value = null
    jobs.start("Preparing ${gif.label}") { attach(importer.importSticker(gif), pending.targetLayerId, fit = Fit.CONTAIN, scale = 0.5f) }
  }

  /** For a motion photo: use the picture instead of its video. */
  fun useStill(pending: PendingClip) {
    val still = (pending.media as? PickedMedia.Video)?.stillUri ?: return
    pendingClip.value = null
    jobs.start("Preparing Photo") { attach(importer.importImage(still, "Photo"), pending.targetLayerId) }
  }

  fun importFont(uri: Uri, layerId: String) = jobs.start("Preparing font") {
    val asset = importer.importFont(uri)
    editor.edit(null) { p ->
      p.copy(
        assets = p.assets + asset,
        scenes = p.scenes.map { s ->
          s.copy(layers = s.layers.map { l -> if (l.id == layerId) l.copy(text = (l.text ?: TextSpec()).copy(fontAsset = asset.id)) else l })
        },
      )
    }
    say("Font \"${asset.label}\" added")
  }

  fun requestReprepare(layer: Layer) {
    val asset = editor.project.value?.asset(layer.assetId) ?: return
    if (asset.prep?.sourceFile == null) say("This clip can't be changed; add it again to pick new options")
    else pendingClip.value = PendingClip(null, layer.id, asset)
  }

  /** [fit] is how a newly added clip fills the screen. */
  fun startClip(pending: PendingClip, options: BakeOptions, fit: Fit) {
    pendingClip.value = null
    val label = "Preparing ${pending.media?.label ?: pending.reprepare?.label ?: "clip"}"
    jobs.start(label) { progress ->
      val onProgress = { p: Float -> progress.show(label, p) }
      val asset =
        if (pending.reprepare != null) importer.reprepare(pending.reprepare, options, onProgress)
        else importer.importClip(pending.media!!, options, onProgress)
      val again = pending.reprepare != null
      attach(asset, pending.targetLayerId, fit = fit.takeIf { !again }, keepCrop = again, needsFps = if (options.smooth && asset.prep?.fromGif == false) 60 else 0)
    }
  }

  /**
   * Puts [asset] into the layer (or a new layer on top of the current scene). [needsFps]: the wallpaper must draw at
   * least this often to show every frame of it.
   */
  private fun attach(
    asset: Asset, targetLayerId: String?, fit: Fit? = null, scale: Float? = null, keepCrop: Boolean = false, needsFps: Int = 0,
  ) {
    val p = editor.project.value ?: return
    fun showEveryFrame(q: Project) = if (q.settings.fpsCap >= needsFps) q else q.copy(settings = q.settings.copy(fpsCap = needsFps))
    if (targetLayerId == null || p.scenes.none { s -> s.layers.any { it.id == targetLayerId } }) {
      val layer = Layer(
        id = Ids.new("l"),
        name = asset.label.substringBeforeLast('.').take(24).ifEmpty { "Media" },
        assetId = asset.id,
        fit = fit ?: Fit.COVER,
        transform = Transform(scale = scale ?: 1f),
        edges = EdgeMode.MIRROR,
      )
      return editor.addLayers(listOf(layer), listOf(asset), alsoChange = ::showEveryFrame)
    }
    editor.edit(null) { q ->
      showEveryFrame(q).copy(
        assets = q.assets + asset,
        scenes = q.scenes.map { s ->
          s.copy(
            layers = s.layers.map { l ->
              if (l.id != targetLayerId) l
              else l.copy(assetId = asset.id, type = LayerType.MEDIA, fit = fit ?: l.fit, crop = if (keepCrop) l.crop else Crop())
            },
          )
        },
      )
    }
    editor.selectedLayerId.value = targetLayerId
  }
}
