package io.github.rdilipkumar.livewallpapermaker.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rdilipkumar.livewallpapermaker.data.CutoutUnavailable
import io.github.rdilipkumar.livewallpapermaker.data.DepthPhotoMaker
import io.github.rdilipkumar.livewallpapermaker.data.NoSubjectFound
import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.engine.model.Fit
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transform
import io.github.rdilipkumar.livewallpapermaker.data.MediaImporter
import io.github.rdilipkumar.livewallpapermaker.data.PickedMedia
import io.github.rdilipkumar.livewallpapermaker.data.ProjectRepository
import io.github.rdilipkumar.livewallpapermaker.data.ProjectSummary
import io.github.rdilipkumar.livewallpapermaker.data.Template
import io.github.rdilipkumar.livewallpapermaker.engine.creator.BakeOptions
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.PlaybackSettings
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneSwitching
import io.github.rdilipkumar.livewallpapermaker.engine.creator.ExportOptions
import io.github.rdilipkumar.livewallpapermaker.engine.creator.SceneExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
  data object Home : Screen
  data class Editor(val projectId: String) : Screen
}

/** A picked video/GIF waiting for the user to choose trim and loop options. */
data class PendingClip(val media: PickedMedia?, val targetLayerId: String?, val reprepare: Asset? = null)

/** [label] is the full status line shown above the progress bar. */
data class ImportJob(val label: String, val progress: Float)

enum class PickKind { MEDIA, DEPTH_PHOTO }

data class ShareRequest(val uri: Uri, val mime: String)

data class PickRequest(val kind: PickKind, val targetLayerId: String?)

class MainViewModel(app: Application) : AndroidViewModel(app) {
  val repo = ProjectRepository(app)
  val importer = MediaImporter(app, repo)

  private val _screen = MutableStateFlow<Screen>(Screen.Home)
  val screen: StateFlow<Screen> = _screen
  private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
  val projects: StateFlow<List<ProjectSummary>> = _projects
  private val _activeId = MutableStateFlow<String?>(null)
  val activeId: StateFlow<String?> = _activeId
  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val messages: SharedFlow<String> = _messages

  // ---- Editor state ----
  private val _project = MutableStateFlow<Project?>(null)
  val project: StateFlow<Project?> = _project
  val selectedSceneId = MutableStateFlow<String?>(null)
  val selectedLayerId = MutableStateFlow<String?>(null)
  private val _canUndo = MutableStateFlow(false)
  val canUndo: StateFlow<Boolean> = _canUndo
  private val _canRedo = MutableStateFlow(false)
  val canRedo: StateFlow<Boolean> = _canRedo
  val pendingClip = MutableStateFlow<PendingClip?>(null)
  private val _importJob = MutableStateFlow<ImportJob?>(null)
  val importJob: StateFlow<ImportJob?> = _importJob
  private var importRunner: Job? = null

  private val undoStack = ArrayDeque<Project>()
  private val redoStack = ArrayDeque<Project>()
  private var lastEditKey: String? = null
  private var lastEditAt = 0L
  private var saveJob: Job? = null

  init {
    refresh()
    viewModelScope.launch(Dispatchers.IO) { runCatching { repo.gcAssets() } }
  }

  fun say(text: String) {
    _messages.tryEmit(text)
  }

  fun refresh() {
    viewModelScope.launch(Dispatchers.IO) {
      _projects.value = repo.list()
      _activeId.value = repo.activeProjectId()
    }
  }

  /** Show every setting (true) or only the main ones (false, the default). Remembered between launches. */
  private val uiPrefs = app.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
  val allOptions = MutableStateFlow(uiPrefs.getBoolean("allOptions", false))

  fun setAllOptions(v: Boolean) {
    allOptions.value = v
    uiPrefs.edit().putBoolean("allOptions", v).apply()
  }

  // ---------------- Home ----------------

  /**
   * A wallpaper just made from a template and not changed yet. It isn't saved until it's edited or applied,
   * so opening a template and going back doesn't leave a copy behind.
   */
  private var untouchedNewId: String? = null

  fun createFromTemplate(t: Template) {
    viewModelScope.launch(Dispatchers.Default) {
      val now = System.currentTimeMillis()
      val p = t.build().copy(createdAt = now, updatedAt = now)
      withContext(Dispatchers.Main) {
        open(p)
        untouchedNewId = p.id
        // The 3D photo template starts by asking for the photo.
        if (t.id == Templates.DEPTH_PHOTO_ID) pickRequest.value = PickRequest(PickKind.DEPTH_PHOTO, null)
      }
    }
  }

  fun openProject(id: String) {
    viewModelScope.launch(Dispatchers.IO) {
      val p = repo.load(id)
      withContext(Dispatchers.Main) {
        if (p == null) say("That wallpaper could not be opened") else open(p)
      }
    }
  }

  private fun open(p: Project) {
    untouchedNewId = null
    undoStack.clear()
    redoStack.clear()
    updateUndoFlags()
    _project.value = p
    selectedSceneId.value = p.scenes.firstOrNull()?.id
    selectedLayerId.value = p.scenes.firstOrNull()?.layers?.lastOrNull()?.id
    _screen.value = Screen.Editor(p.id)
  }

  fun closeEditor() {
    val p = _project.value
    saveJob?.cancel()
    importRunner?.cancel()
    pendingClip.value = null
    if (p != null) {
      val untouched = p.id == untouchedNewId
      untouchedNewId = null
      viewModelScope.launch(Dispatchers.IO) {
        // Never changed: drop it instead of keeping an unused copy of the template.
        if (untouched) repo.delete(p.id) else repo.save(repo.pruneUnusedAssets(p))
        refresh()
      }
    }
    _project.value = null
    _screen.value = Screen.Home
  }

  fun duplicate(id: String) = viewModelScope.launch(Dispatchers.IO) {
    repo.duplicate(id)
    refresh()
  }

  fun delete(id: String) = viewModelScope.launch(Dispatchers.IO) {
    if (id == repo.activeProjectId()) {
      say("This is your live wallpaper. It keeps playing; only the editable copy is deleted.")
    }
    repo.delete(id)
    refresh()
  }

  fun exportTo(id: String, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
    try {
      getApplication<Application>().contentResolver.openOutputStream(uri)?.use { repo.export(id, it) }
      say("Saved")
    } catch (e: Exception) {
      say("Could not save: ${e.message}")
    }
  }

  /** Writes an export into the cache for the share sheet. */
  suspend fun exportForShare(id: String): File? = withContext(Dispatchers.IO) {
    runCatching {
      val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
      dir.listFiles()?.forEach { it.delete() }
      val name = (repo.load(id)?.name ?: "wallpaper").replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "wallpaper" }
      val file = File(dir, "$name.lwm")
      file.outputStream().use { repo.export(id, it) }
      file
    }.onFailure { say("Could not export: ${it.message}") }.getOrNull()
  }

  fun importProject(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
    try {
      val p = getApplication<Application>().contentResolver.openInputStream(uri)?.use { repo.import(it) }
        ?: throw IllegalStateException("Can't open the file")
      refresh()
      withContext(Dispatchers.Main) { open(p) }
      say("Imported \"${p.name}\"")
    } catch (e: Exception) {
      say("Not a valid wallpaper file (${e.message})")
    }
  }

  // ---------------- Editing ----------------

  val currentScene: Scene?
    get() {
      val p = _project.value ?: return null
      return p.scenes.firstOrNull { it.id == selectedSceneId.value } ?: p.scenes.firstOrNull()
    }

  val currentLayer: Layer?
    get() = currentScene?.layers?.firstOrNull { it.id == selectedLayerId.value }

  /**
   * Applies a change. Edits with the same [key] within a moment (a slider drag, a pinch) count as one undo step.
   */
  fun edit(key: String?, change: (Project) -> Project) {
    val p = _project.value ?: return
    val updated = change(p)
    if (updated == p) return
    val now = SystemClock.uptimeMillis()
    val merge = key != null && key == lastEditKey && now - lastEditAt < 900
    if (!merge) {
      undoStack.addLast(p)
      if (undoStack.size > 80) undoStack.removeFirst()
      redoStack.clear()
    }
    lastEditKey = key
    lastEditAt = now
    untouchedNewId = null
    _project.value = updated
    updateUndoFlags()
    scheduleSave()
  }

  fun undo() {
    val p = _project.value ?: return
    val prev = undoStack.removeLastOrNull() ?: return
    redoStack.addLast(p)
    _project.value = prev
    lastEditKey = null
    fixSelection()
    updateUndoFlags()
    scheduleSave()
  }

  fun redo() {
    val p = _project.value ?: return
    val next = redoStack.removeLastOrNull() ?: return
    undoStack.addLast(p)
    _project.value = next
    lastEditKey = null
    fixSelection()
    updateUndoFlags()
    scheduleSave()
  }

  private fun fixSelection() {
    val p = _project.value ?: return
    if (p.scenes.none { it.id == selectedSceneId.value }) selectedSceneId.value = p.scenes.firstOrNull()?.id
    if (currentScene?.layers?.none { it.id == selectedLayerId.value } == true) selectedLayerId.value = null
  }

  private fun updateUndoFlags() {
    _canUndo.value = undoStack.isNotEmpty()
    _canRedo.value = redoStack.isNotEmpty()
  }

  private fun scheduleSave() {
    saveJob?.cancel()
    saveJob = viewModelScope.launch(Dispatchers.IO) {
      delay(600)
      _project.value?.let { repo.save(it) }
    }
  }

  fun rename(name: String) = edit("rename") { it.copy(name = name.take(60)) }

  fun updateScene(sceneId: String, key: String?, f: (Scene) -> Scene) = edit(key?.let { "$sceneId/$it" }) { p ->
    p.copy(scenes = p.scenes.map { if (it.id == sceneId) f(it) else it })
  }

  fun updateLayer(layerId: String, key: String?, f: (Layer) -> Layer) = edit(key?.let { "$layerId/$it" }) { p ->
    p.copy(scenes = p.scenes.map { s -> s.copy(layers = s.layers.map { if (it.id == layerId) f(it) else it }) })
  }

  fun updateSwitching(key: String, f: (SceneSwitching) -> SceneSwitching) = edit("switch/$key") { it.copy(switching = f(it.switching)) }

  fun updateSettings(key: String, f: (PlaybackSettings) -> PlaybackSettings) = edit("settings/$key") { it.copy(settings = f(it.settings)) }

  /** Adds [layer] just above the layer [targetId] (in that layer's scene). */
  fun addLayerAbove(targetId: String, layer: Layer) {
    val scene = _project.value?.scenes?.firstOrNull { s -> s.layers.any { it.id == targetId } } ?: return addLayer(layer)
    updateScene(scene.id, null) { s ->
      val i = s.layers.indexOfFirst { it.id == targetId }
      s.copy(layers = s.layers.toMutableList().apply { add(i + 1, layer) })
    }
    selectedLayerId.value = layer.id
  }

  fun addLayer(layer: Layer) {
    val scene = currentScene ?: return
    updateScene(scene.id, null) { it.copy(layers = it.layers + layer) }
    selectedLayerId.value = layer.id
    val videos = (currentScene?.layers ?: emptyList()).count { l -> _project.value?.asset(l.assetId)?.kind?.name == "VIDEO" }
    if (videos > 2) say("Tip: more than 2 videos in one scene can be too much for some phones")
  }

  fun deleteLayer(layerId: String) {
    val scene = currentScene ?: return
    updateScene(scene.id, null) { it.copy(layers = it.layers.filter { l -> l.id != layerId }) }
    if (selectedLayerId.value == layerId) selectedLayerId.value = currentScene?.layers?.lastOrNull()?.id
  }

  fun duplicateLayer(layerId: String) {
    val scene = currentScene ?: return
    val i = scene.layers.indexOfFirst { it.id == layerId }
    if (i < 0) return
    val copy = scene.layers[i].copy(id = Ids.new("l"), name = scene.layers[i].name + " copy")
    updateScene(scene.id, null) { s -> s.copy(layers = s.layers.toMutableList().apply { add(i + 1, copy) }) }
    selectedLayerId.value = copy.id
  }

  /** [up] = towards the front. */
  fun moveLayer(layerId: String, up: Boolean) {
    val scene = currentScene ?: return
    val i = scene.layers.indexOfFirst { it.id == layerId }
    val j = if (up) i + 1 else i - 1
    if (i < 0 || j !in scene.layers.indices) return
    updateScene(scene.id, null) { s -> s.copy(layers = s.layers.toMutableList().apply { add(j, removeAt(i)) }) }
  }

  fun addScene(copyOf: Scene? = null) {
    val p = _project.value ?: return
    val scene = copyOf?.copy(
      id = Ids.new("s"),
      name = copyOf.name + " copy",
      layers = copyOf.layers.map { it.copy(id = Ids.new("l")) },
    ) ?: Scene(id = Ids.new("s"), name = "Scene ${p.scenes.size + 1}")
    edit(null) { it.copy(scenes = it.scenes + scene) }
    selectedSceneId.value = scene.id
    selectedLayerId.value = scene.layers.lastOrNull()?.id
  }

  fun deleteScene(sceneId: String) {
    val p = _project.value ?: return
    if (p.scenes.size <= 1) {
      say("A wallpaper needs at least one scene")
      return
    }
    edit(null) { it.copy(scenes = it.scenes.filter { s -> s.id != sceneId }) }
    if (selectedSceneId.value == sceneId) selectedSceneId.value = _project.value?.scenes?.firstOrNull()?.id
    fixSelection()
  }

  fun moveScene(sceneId: String, forward: Boolean) = edit(null) { p ->
    val i = p.scenes.indexOfFirst { it.id == sceneId }
    val j = if (forward) i + 1 else i - 1
    if (i < 0 || j !in p.scenes.indices) p else p.copy(scenes = p.scenes.toMutableList().apply { add(j, removeAt(i)) })
  }

  // ---------------- Media ----------------

  /** A photo, GIF or video was picked for [targetLayerId] (null = new layer). */
  fun onMediaPicked(uri: Uri, targetLayerId: String?) {
    viewModelScope.launch {
      try {
        when (val media = importer.inspect(uri)) {
          is PickedMedia.Image -> runImport(media.label) {
            val asset = importer.importImage(media.uri, media.label)
            attach(asset, targetLayerId)
          }
          else -> pendingClip.value = PendingClip(media, targetLayerId)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        say(e.message ?: "This file could not be used")
      }
    }
  }

  /** The editor watches this and opens the matching picker (used to start the 3D photo template). */
  val pickRequest = MutableStateFlow<PickRequest?>(null)

  private val depthMaker = DepthPhotoMaker(app, repo)

  /** Makes a 3D photo from [uri] and adds its layers (background, optional clock, subject) to the current scene. */
  fun makeDepthPhoto(uri: Uri, withClock: Boolean = true) {
    runImport("3D photo") {
      val label = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
          ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
      }.getOrNull()?.takeIf { n -> !n.substringBeforeLast('.').all { it.isDigit() } } ?: "Photo"
      val scene = currentScene ?: return@runImport
      try {
        val photo = depthMaker.make(uri, label) { status, p -> _importJob.value = ImportJob(status, p) }
        val layers = DepthPhotoMaker.layers(photo, withClock)
        edit(null) { it.copy(assets = it.assets + photo.background + photo.subject + photo.original) }
        updateScene(scene.id, null) { it.copy(layers = it.layers + layers) }
        selectedLayerId.value = layers.last().id
        say("3D photo ready. Tilt your phone or move the slider to see the depth.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // Plan B that works everywhere: a floating photo card.
        val reason = when (e) {
          is CutoutUnavailable, is NoSubjectFound -> e.message
          else -> "The cut-out tool isn't working on this phone"
        }
        _importJob.value = ImportJob("Making a 3D card", 0.8f)
        val asset = importer.importImage(uri, label)
        val layers = DepthPhotoMaker.cardLayers(asset, withClock)
        edit(null) { it.copy(assets = it.assets + asset) }
        updateScene(scene.id, null) { it.copy(layers = it.layers + layers) }
        selectedLayerId.value = layers[1].id
        say("$reason, so you got a floating 3D card instead. Tilt to see it.")
      }
    }
  }

  /** A transparent GIF kept as an animated sticker. */
  fun startSticker(pending: PendingClip) {
    val gif = pending.media as? PickedMedia.Gif ?: return
    pendingClip.value = null
    runImport(gif.label) {
      val asset = importer.importSticker(gif)
      attach(asset, pending.targetLayerId, fit = Fit.CONTAIN, scale = 0.5f)
    }
  }

  /** For a motion photo: use the picture instead of its video. */
  fun useStill(pending: PendingClip) {
    val still = (pending.media as? PickedMedia.Video)?.stillUri ?: return
    pendingClip.value = null
    runImport("Photo") {
      attach(importer.importImage(still, "Photo"), pending.targetLayerId)
    }
  }

  fun importFont(uri: Uri, layerId: String) {
    runImport("font") {
      val asset = importer.importFont(uri)
      edit(null) { it.copy(assets = it.assets + asset) }
      updateLayer(layerId, null) { l -> l.copy(text = (l.text ?: TextSpec()).copy(fontAsset = asset.id)) }
      say("Font \"${asset.label}\" added")
    }
  }

  fun requestReprepare(layer: Layer) {
    val asset = _project.value?.asset(layer.assetId) ?: return
    if (asset.prep?.sourceFile == null) {
      say("This clip can't be changed; add it again to pick new options")
      return
    }
    pendingClip.value = PendingClip(null, layer.id, asset)
  }

  fun startClip(pending: PendingClip, options: BakeOptions) {
    pendingClip.value = null
    val label = pending.media?.label ?: pending.reprepare?.label ?: "clip"
    runImport(label) {
      val text = "Preparing $label"
      val asset = if (pending.reprepare != null) {
        importer.reprepare(pending.reprepare, options) { p -> _importJob.value = ImportJob(text, p) }
      } else {
        importer.importClip(pending.media!!, options) { p -> _importJob.value = ImportJob(text, p) }
      }
      attach(asset, pending.targetLayerId)
    }
  }

  private fun runImport(label: String, block: suspend () -> Unit) {
    importRunner?.cancel()
    _importJob.value = ImportJob("Preparing $label", 0f)
    importRunner = viewModelScope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        say("Cancelled")
      } catch (e: Exception) {
        say(e.message ?: "Import failed")
      } finally {
        _importJob.value = null
      }
    }
  }

  fun cancelImport() {
    importRunner?.cancel()
  }

  /** Puts [asset] into the layer (or a new layer on top of the current scene). */
  private fun attach(asset: Asset, targetLayerId: String?, fit: Fit? = null, scale: Float? = null) {
    val p = _project.value ?: return
    val target = targetLayerId?.let { id -> p.scenes.flatMap { it.layers }.firstOrNull { it.id == id } }
    if (target != null) {
      edit(null) { q ->
        q.copy(
          assets = q.assets + asset,
          scenes = q.scenes.map { s ->
            s.copy(layers = s.layers.map { l -> if (l.id == target.id) l.copy(assetId = asset.id, type = LayerType.MEDIA, fit = fit ?: l.fit) else l })
          },
        )
      }
      selectedLayerId.value = target.id
    } else {
      val layer = Layer(
        id = Ids.new("l"),
        name = asset.label.substringBeforeLast('.').take(24).ifEmpty { "Media" },
        assetId = asset.id,
        fit = fit ?: Fit.COVER,
        transform = Transform(scale = scale ?: 1f),
        edges = io.github.rdilipkumar.livewallpapermaker.engine.model.EdgeMode.MIRROR,
      )
      edit(null) { it.copy(assets = it.assets + asset) }
      addLayer(layer)
    }
  }

  // ---------------- Photo editor ----------------

  /** The photo being edited; while set, the photo editor shows instead of the main editor. */
  val photoSession = MutableStateFlow<io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession?>(null)
  val photoSaving = MutableStateFlow(false)

  /** With [autoSplit] ("Make 3D"), the editor splits the photo into layers as soon as it opens. */
  fun openPhotoEditor(layerId: String, autoSplit: Boolean = false) {
    val p = _project.value ?: return
    runImport("the photo editor") {
      photoSession.value = io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession.open(
        p, layerId, repo.storage.assetsDir, getApplication<Application>().cacheDir,
      ).also { it.startWithAutoSplit = autoSplit }
    }
  }

  /** Opens the photo editor to paint the part of [layerId]'s photo that should move like [kind]. */
  fun paintLiveArea(layerId: String, kind: io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind, replaceIndex: Int? = null) {
    val p = _project.value ?: return
    runImport("the photo editor") {
      photoSession.value = io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession.open(
        p, layerId, repo.storage.assetsDir, getApplication<Application>().cacheDir,
      ).also { it.startPainting(kind, replaceIndex) }
    }
  }

  /** Saves the painted part as a moving area of the layer. */
  private fun finishLiveArea(s: io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession) {
    val kind = s.areaMode ?: return
    if (s.selectionEmpty) {
      say("Paint the part that should move first")
      return
    }
    photoSaving.value = true
    viewModelScope.launch {
      try {
        val name = withContext(Dispatchers.Default) { s.writeAreaMask(repo.storage.assetsDir) }
        val area = io.github.rdilipkumar.livewallpapermaker.engine.model.LiveArea(
          kind = kind, maskFile = name,
          angleDeg = 270f,
          speed = if (kind == io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind.TWINKLE) 1.5f else 1f,
          amount = if (kind == io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind.FLOW) 0.45f else 0.5f,
        )
        val replace = s.areaReplace
        updateLayer(s.layerId, null) { l ->
          val live = if (replace != null && replace in l.live.indices) l.live.toMutableList().also { it[replace] = area.copy(angleDeg = it[replace].angleDeg, speed = it[replace].speed, amount = it[replace].amount) }
          else (l.live + area).take(io.github.rdilipkumar.livewallpapermaker.engine.model.LiveArea.MAX)
          l.copy(live = live)
        }
        selectedLayerId.value = s.layerId
        photoSession.value = null
        s.cleanup()
        say("It moves now. Change its speed and strength in the Motion tab.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        say("Couldn't save that part: ${e.message}")
      } finally {
        photoSaving.value = false
      }
    }
  }

  /** Leaves the photo editor; with [save], writes the new pictures and adds the new layers. */
  fun closePhotoEditor(save: Boolean) {
    val s = photoSession.value ?: return
    if (save && s.areaMode != null) return finishLiveArea(s)
    if (!save) {
      photoSession.value = null
      s.cleanup()
      return
    }
    photoSaving.value = true
    viewModelScope.launch {
      try {
        val (main, parts) = s.build(repo.storage.assetsDir)
        withContext(Dispatchers.IO) {
          main?.let { importer.writeThumb(it.asset.id, it.bitmap); it.bitmap.recycle() }
          parts.forEach { (_, b) -> importer.writeThumb(b.asset.id, b.bitmap); b.bitmap.recycle() }
        }
        applyPhotoEdit(s, main?.asset, parts.map { (part, b) -> part.name to b.asset })
        photoSession.value = null
        s.cleanup()
        say(if (parts.isEmpty()) "Photo updated" else "Added ${parts.size} new layer${if (parts.size == 1) "" else "s"}. Tilt or swipe the preview to see the depth.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        say("Couldn't save the photo: ${e.message}")
      } finally {
        photoSaving.value = false
      }
    }
  }

  /** Puts the edited picture into its layer and adds the new part layers above it, back to front. */
  private fun applyPhotoEdit(s: io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession, main: Asset?, parts: List<Pair<String, Asset>>) {
    val p = _project.value ?: return
    val old = p.scenes.flatMap { it.layers }.firstOrNull { it.id == s.layerId } ?: return
    var layer = old.copy(assetId = main?.id ?: old.assetId)
    layer = when (s.background) {
      io.github.rdilipkumar.livewallpapermaker.ui.photo.BackgroundChoice.KEEP -> layer
      io.github.rdilipkumar.livewallpapermaker.ui.photo.BackgroundChoice.BLUR -> layer.copy(effects = layer.effects.copy(blur = maxOf(layer.effects.blur, 0.35f)))
      io.github.rdilipkumar.livewallpapermaker.ui.photo.BackgroundChoice.DIM -> layer.copy(effects = layer.effects.copy(brightness = minOf(layer.effects.brightness, -0.25f)))
      io.github.rdilipkumar.livewallpapermaker.ui.photo.BackgroundChoice.HIDE -> layer.copy(visible = false)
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
      val scale = old.transform.scale * io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry.overscan(old) /
        io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry.overscan(base)
      base.copy(transform = old.transform.copy(scale = scale))
    }
    edit(null) { q ->
      q.copy(
        assets = q.assets + listOfNotNull(main) + parts.map { it.second },
        scenes = q.scenes.map { sc ->
          val i = sc.layers.indexOfFirst { it.id == old.id }
          if (i < 0) sc else sc.copy(layers = sc.layers.toMutableList().apply { set(i, layer); addAll(i + 1, newLayers) })
        },
      )
    }
    selectedLayerId.value = newLayers.lastOrNull()?.id ?: layer.id
  }

  // ---------------- Export ----------------

  /** Set after an export; the editor opens the share sheet for it. */
  val shareRequest = MutableStateFlow<ShareRequest?>(null)
  private val exportDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "lwm-export") }.asCoroutineDispatcher()

  /** Renders [sceneId] to a video or GIF, saves it to the gallery and offers to share it. */
  fun exportScene(sceneId: String, options: ExportOptions) {
    val p = _project.value ?: return
    importRunner?.cancel()
    val what = if (options.gif) "GIF" else "video"
    _importJob.value = ImportJob("Making the $what", 0f)
    importRunner = viewModelScope.launch {
      val app = getApplication<Application>()
      val tmp = File(File(app.cacheDir, "exports").apply { mkdirs() }, "export-${System.nanoTime()}." + if (options.gif) "gif" else "mp4")
      try {
        val ctx = currentCoroutineContext()
        withContext(exportDispatcher) {
          SceneExporter.export(app, repo.storage, p, sceneId, options, tmp, isCancelled = { !ctx.isActive }) { f ->
            _importJob.value = ImportJob("Making the $what", f)
          }
        }
        val uri = withContext(Dispatchers.IO) { saveToGallery(tmp, options.gif, p.name) }
        say(if (options.gif) "Saved to Pictures/Live Wallpaper Maker" else "Saved to Movies/Live Wallpaper Maker")
        shareRequest.value = ShareRequest(uri, if (options.gif) "image/gif" else "video/mp4")
      } catch (e: CancellationException) {
        say("Cancelled")
      } catch (e: Exception) {
        say("Export failed: ${e.message}")
      } finally {
        tmp.delete()
        _importJob.value = null
      }
    }
  }

  private fun saveToGallery(file: File, gif: Boolean, name: String): Uri {
    val resolver = getApplication<Application>().contentResolver
    val clean = name.replace(Regex("[^A-Za-z0-9 _-]"), "").replace(Regex("\\s+"), " ").trim().ifEmpty { "Wallpaper" }
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
    val values = android.content.ContentValues().apply {
      put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "$clean $stamp." + if (gif) "gif" else "mp4")
      put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if (gif) "image/gif" else "video/mp4")
      put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, (if (gif) "Pictures" else "Movies") + "/Live Wallpaper Maker")
      put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val collection = if (gif) {
      android.provider.MediaStore.Images.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
    } else {
      android.provider.MediaStore.Video.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
    val uri = resolver.insert(collection, values) ?: throw java.io.IOException("Couldn't save to the gallery")
    try {
      resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: throw java.io.IOException("Couldn't write the file")
      values.clear()
      values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
      return uri
    } catch (e: Exception) {
      resolver.delete(uri, null, null)
      throw e
    }
  }

  // ---------------- Apply ----------------

  /** Saves and hands the project to the wallpaper. */
  suspend fun apply(poster: Bitmap?): Project? {
    val p = _project.value ?: return null
    untouchedNewId = null
    return withContext(Dispatchers.IO) {
      val clean = repo.pruneUnusedAssets(p)
      if (poster != null) runCatching { repo.savePoster(clean.id, poster) }
      repo.apply(clean)
      _activeId.value = clean.id
      clean
    }
  }

  fun savePoster(poster: Bitmap) {
    val id = _project.value?.id ?: return
    if (id == untouchedNewId) return
    viewModelScope.launch(Dispatchers.IO) { runCatching { repo.savePoster(id, poster) } }
  }
}
