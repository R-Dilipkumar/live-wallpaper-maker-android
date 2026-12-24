package io.github.rdilipkumar.livewallpapermaker.ui.photo

import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.data.Thumbnails
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveArea
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.ui.JobRunner
import io.github.rdilipkumar.livewallpapermaker.ui.editor.ProjectEditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Opens the photo editor on a layer and puts the result back into the project. */
class PhotoEditing(
  private val scope: CoroutineScope,
  private val editor: ProjectEditor,
  private val jobs: JobRunner,
  private val storage: StorageLayout,
  private val cacheDir: File,
  private val say: (String) -> Unit,
) {
  private val _session = MutableStateFlow<PhotoEditSession?>(null)

  /** The photo being edited; while set, the photo editor shows instead of the main editor. */
  val session: StateFlow<PhotoEditSession?> = _session
  private val _saving = MutableStateFlow(false)
  val saving: StateFlow<Boolean> = _saving

  /** With [autoSplit] ("Make 3D"), the editor splits the photo into layers as soon as it opens. */
  fun open(layerId: String, autoSplit: Boolean = false) = open(layerId) { it.startWithAutoSplit = autoSplit }

  /** Opens the photo editor to paint the part of [layerId]'s photo that should move like [kind]. */
  fun paintLiveArea(layerId: String, kind: LiveKind, replaceIndex: Int? = null) = open(layerId) { it.startPainting(kind, replaceIndex) }

  private fun open(layerId: String, prepare: (PhotoEditSession) -> Unit) {
    val p = editor.project.value ?: return
    jobs.start("Preparing the photo editor") {
      _session.value = PhotoEditSession.open(p, layerId, storage.assetsDir, cacheDir).also(prepare)
    }
  }

  /** Leaves the photo editor; with [save], writes the new pictures and adds the new layers. */
  fun close(save: Boolean) {
    val s = session.value ?: return
    when {
      !save -> leave(s)
      s.areaMode == null -> saveAndLeave(s, "Couldn't save the photo") { savePhoto(s) }
      s.selectionEmpty -> say("Paint the part that should move first")
      else -> saveAndLeave(s, "Couldn't save that part") { saveLiveArea(s, s.areaMode!!) }
    }
  }

  private fun leave(s: PhotoEditSession) {
    _session.value = null
    s.cleanup()
  }

  /** On failure the editor stays open, so nothing painted is lost. */
  private fun saveAndLeave(s: PhotoEditSession, failure: String, block: suspend () -> Unit) {
    _saving.value = true
    scope.launch {
      try {
        block()
        leave(s)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, failure, e)
        say("$failure: ${e.message}")
      } catch (e: OutOfMemoryError) {
        Log.e(TAG, failure, e)
        say("$failure: the phone ran out of memory")
      } finally {
        _saving.value = false
      }
    }
  }

  /** Saves the painted part as a moving area of the layer. */
  private suspend fun saveLiveArea(s: PhotoEditSession, kind: LiveKind) {
    val name = withContext(Dispatchers.Default) { s.writeAreaMask(storage.assetsDir) }
    val area = LiveArea(
      kind = kind,
      maskFile = name,
      angleDeg = 270f,
      speed = if (kind == LiveKind.TWINKLE) 1.5f else 1f,
      amount = if (kind == LiveKind.FLOW) 0.45f else 0.5f,
    )
    editor.updateLayer(s.layerId, null) { l ->
      val old = s.areaReplace?.let(l.live::getOrNull)
      l.copy(
        live = if (old == null) (l.live + area).take(LiveArea.MAX)
        else l.live.map { if (it === old) area.copy(angleDeg = old.angleDeg, speed = old.speed, amount = old.amount) else it },
      )
    }
    editor.selectedLayerId.value = s.layerId
    say("It moves now. Change its speed and strength in the Motion tab.")
  }

  private suspend fun savePhoto(s: PhotoEditSession) {
    val (main, parts) = s.build(storage.assetsDir)
    withContext(Dispatchers.IO) {
      for (built in listOfNotNull(main) + parts.map { it.second }) {
        Thumbnails.write(storage, built.asset.id, built.bitmap)
        built.bitmap.recycle()
      }
    }
    apply(s, main?.asset, parts.map { (part, b) -> part.name to b.asset })
    say(
      if (parts.isEmpty()) "Photo updated"
      else "Added ${parts.size} new layer${if (parts.size == 1) "" else "s"}. Tilt or swipe the preview to see the depth.",
    )
  }

  /** Puts the edited picture into its layer and adds the new part layers above it, back to front. */
  private fun apply(s: PhotoEditSession, main: Asset?, parts: List<Pair<String, Asset>>) {
    val p = editor.project.value ?: return
    val old = p.scenes.flatMap { it.layers }.firstOrNull { it.id == s.layerId } ?: return
    val edited = old.copy(assetId = main?.id ?: old.assetId)
    val layer = when (s.background) {
      BackgroundChoice.KEEP -> edited
      BackgroundChoice.BLUR -> edited.copy(effects = edited.effects.copy(blur = maxOf(edited.effects.blur, 0.35f)))
      BackgroundChoice.DIM -> edited.copy(effects = edited.effects.copy(brightness = minOf(edited.effects.brightness, -0.25f)))
      BackgroundChoice.HIDE -> edited.copy(visible = false)
    }
    val m = old.motion
    val newLayers = parts.mapIndexed { i, (name, asset) ->
      val rank = i + 1
      val motion = if (s.autoDepth) m.copy(
        tiltDepth = (m.tiltDepth + 0.03f * rank).coerceIn(-0.2f, 0.2f),
        swipeDepth = (m.swipeDepth + 0.025f * rank).coerceIn(-0.3f, 0.3f),
      ) else m
      val base = Layer(
        id = Ids.new("l"), name = name.ifBlank { "Part" }, assetId = asset.id, fit = old.fit, transform = old.transform,
        effects = old.effects.copy(blur = 0f, vignette = 0f), motion = motion, mask = old.mask, maskFeather = old.maskFeather,
        edges = old.edges,
      )
      // Deeper layers grow a little to hide their edges; shrink them back so everything lines up at rest.
      val scale = old.transform.scale * Geometry.overscan(old) / Geometry.overscan(base)
      base.copy(transform = old.transform.copy(scale = scale))
    }
    editor.edit(null) { q ->
      q.copy(
        assets = q.assets + listOfNotNull(main) + parts.map { it.second },
        scenes = q.scenes.map { sc ->
          val i = sc.layers.indexOfFirst { it.id == old.id }
          if (i < 0) sc else sc.copy(layers = sc.layers.toMutableList().apply { set(i, layer); addAll(i + 1, newLayers) })
        },
      )
    }
    editor.selectedLayerId.value = newLayers.lastOrNull()?.id ?: layer.id
  }

  private companion object {
    const val TAG = "LwmPhoto"
  }
}
