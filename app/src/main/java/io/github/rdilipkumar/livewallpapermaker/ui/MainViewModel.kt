package io.github.rdilipkumar.livewallpapermaker.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.rdilipkumar.livewallpapermaker.data.DepthPhotoMaker
import io.github.rdilipkumar.livewallpapermaker.data.GalleryExporter
import io.github.rdilipkumar.livewallpapermaker.data.MediaImporter
import io.github.rdilipkumar.livewallpapermaker.data.ProjectRepository
import io.github.rdilipkumar.livewallpapermaker.data.ProjectSummary
import io.github.rdilipkumar.livewallpapermaker.data.Template
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.data.safeFileName
import io.github.rdilipkumar.livewallpapermaker.engine.creator.ExportOptions
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.ui.editor.MediaActions
import io.github.rdilipkumar.livewallpapermaker.ui.editor.PickKind
import io.github.rdilipkumar.livewallpapermaker.ui.editor.PickRequest
import io.github.rdilipkumar.livewallpapermaker.ui.editor.ProjectEditor
import io.github.rdilipkumar.livewallpapermaker.ui.effects.EffectDrawing
import io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditing
import kotlinx.coroutines.CancellationException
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
import java.io.IOException

sealed interface Screen {
  data object Home : Screen
  data class Editor(val projectId: String) : Screen
}

data class ShareRequest(val uri: Uri, val mime: String)

/**
 * The app's screens and saved projects. Editing itself lives in [editor], importing in [media], the photo editor
 * in [photos], and long jobs run through [jobs].
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {
  val repo = ProjectRepository(app)

  /** One thread at a time for saved files, so an autosave and a final save never write over each other. */
  private val storageDispatcher = Dispatchers.IO.limitedParallelism(1)

  private val _screen = MutableStateFlow<Screen>(Screen.Home)
  val screen: StateFlow<Screen> = _screen
  private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
  val projects: StateFlow<List<ProjectSummary>> = _projects
  private val _activeId = MutableStateFlow<String?>(null)
  val activeId: StateFlow<String?> = _activeId
  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val messages: SharedFlow<String> = _messages

  val jobs = JobRunner(viewModelScope, ::say)
  val editor = ProjectEditor(::say, SystemClock::uptimeMillis, onChanged = {
    untouchedNewId = null
    scheduleSave()
  })
  val media = MediaActions(viewModelScope, editor, jobs, MediaImporter(app, repo), DepthPhotoMaker(app, repo), repo.storage, ::say)
  val photos = PhotoEditing(viewModelScope, editor, jobs, repo.storage, app.cacheDir, ::say)
  val effects = EffectDrawing(app, repo, jobs, ::say, { editor.project.value }) { p ->
    refresh()
    open(p)
  }
  private val gallery = GalleryExporter(app, repo.storage)
  private var saveJob: Job? = null

  init {
    refresh()
    withStorage("Couldn't clean up unused media") { repo.gcAssets() }
  }

  fun say(text: String) {
    _messages.tryEmit(text)
  }

  /** Runs [block] on the storage thread; a failure is logged and shown as "[failure]: reason". */
  private fun withStorage(failure: String, block: suspend () -> Unit): Job = viewModelScope.launch(storageDispatcher) {
    try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e(TAG, failure, e)
      say("$failure: ${e.message}")
    }
  }

  fun refresh() {
    withStorage("Couldn't read your wallpapers") { loadList() }
  }

  private fun loadList() {
    _projects.value = repo.list()
    _activeId.value = repo.activeProjectId()
  }

  /** Show every setting (true) or only the main ones (false, the default). Remembered between launches. */
  private val uiPrefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
  private val _allOptions = MutableStateFlow(uiPrefs.getBoolean("allOptions", false))
  val allOptions: StateFlow<Boolean> = _allOptions

  fun setAllOptions(v: Boolean) {
    _allOptions.value = v
    uiPrefs.edit().putBoolean("allOptions", v).apply()
  }

  // ---------------- Home ----------------

  /**
   * A wallpaper just made from a template and not changed yet. It isn't saved until it's edited or applied,
   * so opening a template and going back doesn't leave a copy behind.
   */
  @Volatile private var untouchedNewId: String? = null

  fun createFromTemplate(t: Template) {
    val now = System.currentTimeMillis()
    val p = t.build().copy(createdAt = now, updatedAt = now)
    open(p)
    untouchedNewId = p.id
    // The 3D photo template starts by asking for the photo.
    if (t.id == Templates.DEPTH_PHOTO_ID) media.pickRequest.value = PickRequest(PickKind.DEPTH_PHOTO, null)
  }

  fun openProject(id: String) {
    withStorage("That wallpaper could not be opened") {
      val p = repo.load(id) ?: throw IOException("it no longer exists")
      withContext(Dispatchers.Main) { open(p) }
    }
  }

  private fun open(p: Project) {
    untouchedNewId = null
    editor.open(p)
    _screen.value = Screen.Editor(p.id)
  }

  fun closeEditor() {
    val p = editor.project.value
    saveJob?.cancel()
    jobs.cancel()
    media.pendingClip.value = null
    if (p != null) {
      val untouched = p.id == untouchedNewId
      untouchedNewId = null
      withStorage("Couldn't save \"${p.name}\"") {
        // Never changed: drop it instead of keeping an unused copy of the template.
        if (untouched) repo.delete(p.id) else repo.save(repo.pruneUnusedAssets(p))
        loadList()
      }
    }
    editor.close()
    _screen.value = Screen.Home
  }

  fun duplicate(id: String) = withStorage("Couldn't copy it") {
    repo.duplicate(id)
    loadList()
  }

  fun delete(id: String) = withStorage("Couldn't delete it") {
    if (id == repo.activeProjectId()) say("This is your live wallpaper. It keeps playing; only the editable copy is deleted.")
    repo.delete(id)
    loadList()
  }

  /** Writes a `.lwm` into the cache for the share sheet; null (after saying why) if it can't be made. */
  suspend fun exportForShare(id: String): File? = withContext(storageDispatcher) {
    val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() }
    var file: File? = null
    try {
      val name = safeFileName(repo.load(id)?.name.orEmpty()).ifEmpty { "wallpaper" }
      File(dir, "$name.lwm").also { f ->
        file = f
        f.outputStream().use { repo.export(id, it) }
      }
    } catch (e: IOException) {
      Log.e(TAG, "Sharing $id failed", e)
      file?.delete()
      say("Could not share it: ${e.message}")
      null
    }
  }

  fun importProject(uri: Uri) = withStorage("This wallpaper file can't be used") {
    val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: throw IOException("Android can't open it")
    val p = input.use(repo::import)
    val missing = repo.missingMedia(p)
    loadList()
    withContext(Dispatchers.Main) { open(p) }
    say(
      if (missing.isEmpty()) "Imported \"${p.name}\""
      else "Imported \"${p.name}\", but the file was incomplete: no media for ${missing.joinToString { "\"$it\"" }}",
    )
  }

  // ---------------- Saving ----------------

  private fun scheduleSave() {
    saveJob?.cancel()
    saveJob = withStorage("Couldn't save your changes") {
      delay(600)
      editor.project.value?.let { repo.save(it) }
    }
  }

  /** Saves and hands the project to the wallpaper. False (after saying why) if that failed. */
  suspend fun apply(poster: Bitmap?): Boolean {
    val p = editor.project.value ?: return false
    untouchedNewId = null
    return withContext(storageDispatcher) {
      try {
        if (poster != null) repo.savePoster(p.id, poster)
        repo.apply(p)
        _activeId.value = p.id
        true
      } catch (e: IOException) {
        Log.e(TAG, "Applying ${p.id} failed", e)
        say("Couldn't apply the wallpaper: ${e.message}")
        false
      }
    }
  }

  fun savePoster(poster: Bitmap) {
    val id = editor.project.value?.id ?: return
    if (id == untouchedNewId) return
    withStorage("Couldn't save the preview picture") { repo.savePoster(id, poster) }
  }

  // ---------------- Export ----------------

  /** Set after an export; the editor opens the share sheet for it. */
  val shareRequest = MutableStateFlow<ShareRequest?>(null)

  /** Renders [sceneId] to a video or GIF, saves it to the gallery and offers to share it. */
  fun exportScene(sceneId: String, options: ExportOptions) {
    val p = editor.project.value ?: return
    val label = "Making the ${if (options.gif) "GIF" else "video"}"
    jobs.start(label, failure = { "Export failed, nothing was saved: ${it.message}" }) { progress ->
      val uri = gallery.export(p, sceneId, options) { progress.show(label, it) }
      say(if (options.gif) "Saved to Pictures/Live Wallpaper Maker" else "Saved to Movies/Live Wallpaper Maker")
      shareRequest.value = ShareRequest(uri, if (options.gif) "image/gif" else "video/mp4")
    }
  }

  private companion object {
    const val TAG = "LwmApp"
  }
}
