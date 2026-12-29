package io.github.rdilipkumar.livewallpapermaker.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.model.ActiveWallpaper
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.NewerFormatException
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.ProjectJson
import io.github.rdilipkumar.livewallpapermaker.engine.model.SavedFile
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.valueOrNull
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ProjectSummary(
  val id: String,
  val name: String,
  val updatedAt: Long,
  val poster: File?,
  val scenes: Int,
  val layers: Int,
  /** Why the project can't be opened, or null when it is fine. */
  val problem: String? = null,
)

/** Projects and media live in the app's private files folder (see [StorageLayout]). */
class ProjectRepository(root: File) {
  constructor(context: Context) : this(context.filesDir)

  val storage = StorageLayout(root)

  private fun projectDirs(): List<File> = storage.projectsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()

  /** Every project, newest first. One that can't be read is listed too, with its [ProjectSummary.problem]. */
  fun list(): List<ProjectSummary> = projectDirs().mapNotNull { dir ->
    val poster = File(dir, "poster.jpg").takeIf { it.exists() }
    when (val saved = ProjectJson.readProject(File(dir, "project.json"))) {
      is SavedFile.Ok -> saved.value.let { p ->
        ProjectSummary(p.id, p.name, p.updatedAt, poster, p.scenes.size, p.scenes.sumOf { it.layers.size })
      }
      is SavedFile.Unreadable -> ProjectSummary(dir.name, "Damaged wallpaper", saved.file.lastModified(), poster, 0, 0, reason(saved))
      SavedFile.Missing -> null
    }
  }.sortedByDescending { it.updatedAt }

  private fun reason(saved: SavedFile.Unreadable): String =
    if (saved.cause is NewerFormatException) "Made with a newer version of the app" else "Its file is damaged"

  /** Null when there is no such project. Throws when there is one but it can't be read. */
  fun load(id: String): Project? = when (val saved = ProjectJson.readProject(storage.projectFile(id))) {
    is SavedFile.Ok -> saved.value
    is SavedFile.Unreadable -> throw IOException(reason(saved), saved.cause)
    SavedFile.Missing -> null
  }

  fun save(project: Project, touch: Boolean = true): Project {
    val p = if (touch) project.copy(updatedAt = System.currentTimeMillis()) else project
    ProjectJson.writeAtomic(storage.projectFile(p.id), ProjectJson.encode(p))
    return p
  }

  fun duplicate(id: String): Project? {
    val p = load(id) ?: return null
    val now = System.currentTimeMillis()
    val copy = save(p.copy(id = Ids.new("p"), name = p.name + " (copy)", createdAt = now))
    storage.posterFile(id).takeIf { it.exists() }?.copyTo(storage.posterFile(copy.id), overwrite = true)
    return copy
  }

  fun delete(id: String) {
    storage.projectDir(id).deleteRecursively()
    gcAssets()
  }

  fun activeProjectId(): String? = ProjectJson.readActive(storage.activeFile).valueOrNull()?.project?.id

  /** Hands the project to the wallpaper process, which watches the active file: the poster must be there before it. */
  fun apply(project: Project) {
    val saved = save(pruneUnusedAssets(project))
    val poster = storage.posterFile(saved.id)
    if (poster.exists()) poster.copyTo(storage.activePoster, overwrite = true) else storage.activePoster.delete()
    ProjectJson.writeAtomic(storage.activeFile, ProjectJson.encodeActive(ActiveWallpaper(saved, System.currentTimeMillis())))
  }

  fun savePoster(id: String, bitmap: Bitmap) {
    val w = 360
    val h = (bitmap.height * w.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
    small.saveTo(storage.posterFile(id), Bitmap.CompressFormat.JPEG, 85)
    if (small !== bitmap) small.recycle()
  }

  /**
   * Every asset file still used by a project or by the live wallpaper (including thumbnails and sources), or null
   * when that can't be known because one of them can't be read.
   */
  private fun referencedFiles(): Set<String>? {
    val saved = projectDirs().map { ProjectJson.readProject(File(it, "project.json")) }
    val active = ProjectJson.readActive(storage.activeFile)
    val unreadable = (saved + active).filterIsInstance<SavedFile.Unreadable>()
    if (unreadable.isNotEmpty()) {
      unreadable.forEach { Log.e(TAG, "Can't read ${it.file.path}, so no media is cleaned up", it.cause) }
      return null
    }
    val projects = saved.mapNotNull { it.valueOrNull() } + listOfNotNull(active.valueOrNull()?.project)
    return projects.flatMapTo(HashSet()) { p -> p.assets.flatMap(::filesOf) + liveMasks(p) }
  }

  private fun filesOf(a: Asset): List<String> =
    listOf(a.file, thumbName(a.id)) + listOfNotNull(a.prep?.sourceFile) + a.editFiles

  private fun liveMasks(p: Project): List<String> = p.scenes.flatMap { s -> s.layers.flatMap { l -> l.live.map { it.maskFile } } }.distinct()

  /** Deletes media no project uses. Files younger than a few minutes are kept (an import may be running). */
  fun gcAssets() {
    val keep = referencedFiles() ?: return
    val cutoff = System.currentTimeMillis() - 10 * 60_000L
    storage.assetsDir.listFiles()?.forEach { f ->
      if (f.name !in keep && f.lastModified() < cutoff && !f.delete()) Log.w(TAG, "Could not delete unused ${f.name}")
    }
  }

  /** Assets referenced by the project are copied with it; unused ones are dropped. */
  fun pruneUnusedAssets(project: Project): Project {
    val direct = project.scenes.flatMap { s -> s.layers.flatMap { listOfNotNull(it.assetId, it.text?.fontAsset) } }.toSet()
    // Edited photos keep their untouched original, so they can be edited again.
    val sources = project.assets.filter { it.id in direct }.mapNotNull { it.sourceAssetId }
    val used = direct + sources
    return project.copy(assets = project.assets.filter { it.id in used })
  }

  // ---------------- Sharing (.lwm = zip of project.json + media) ----------------

  /** Throws, naming the layer, rather than sharing a wallpaper with a hole in it. */
  fun export(id: String, out: OutputStream) {
    val p = load(id) ?: throw IOException("this wallpaper no longer exists")
    missingMedia(p).firstOrNull()?.let { throw IOException("the media of \"$it\" is missing. Replace or delete that layer first") }
    val clean = pruneUnusedAssets(p).let { q -> q.copy(assets = q.assets.map(::withoutLocalExtras)) }
    // An original that is gone only means the photo can't be edited again; the picture itself is complete.
    val assets = clean.assets.filter { File(storage.assetsDir, it.file).exists() }
    val names = liveMasks(clean) + assets.flatMap { listOf(it.file) + it.editFiles }
    ZipOutputStream(out.buffered()).use { zip ->
      zip.add("project.json") { it.write(ProjectJson.encode(clean.copy(assets = assets)).toByteArray()) }
      storage.posterFile(id).takeIf { it.exists() }?.let { zip.addFile("poster.jpg", it) }
      for (name in names.distinct()) zip.addFile("assets/$name", File(storage.assetsDir, name))
    }
  }

  /** The uncut source stays private, and a photo whose edit files are gone is shared as a plain picture. */
  private fun withoutLocalExtras(a: Asset): Asset = a.copy(
    prep = a.prep?.copy(sourceFile = null),
    edit = a.edit?.takeIf { e -> e.files.all { File(storage.assetsDir, it).exists() } },
    effects = a.effects?.takeIf { e -> e.outlineFile == null || File(storage.assetsDir, e.outlineFile!!).exists() },
  )

  private fun ZipOutputStream.add(name: String, write: (OutputStream) -> Unit) {
    putNextEntry(ZipEntry(name))
    write(this)
    closeEntry()
  }

  private fun ZipOutputStream.addFile(name: String, file: File) = add(name) { out -> file.inputStream().use { it.copyTo(out) } }

  /** Names of the layers that show a file which isn't there. */
  fun missingMedia(p: Project): List<String> = p.scenes.flatMap { it.layers }.filter { l ->
    val needed = listOfNotNull(l.assetId, l.text?.fontAsset).map { p.asset(it)?.file } + l.live.map { it.maskFile }
    needed.any { it == null || !File(storage.assetsDir, it).exists() }
  }.map { it.name }

  /** Reads a shared project. Only plain file names are accepted, so a zip cannot write outside our folders. */
  fun import(input: InputStream): Project {
    var project: Project? = null
    val staging = File(storage.root, "import-" + System.nanoTime()).apply { mkdirs() }
    try {
      ZipInputStream(input.buffered()).use { zip ->
        var total = 0L
        while (true) {
          val e = zip.nextEntry ?: break
          if (e.isDirectory) continue
          val name = e.name
          when {
            name == "project.json" -> {
              val file = File(staging, "project.json")
              copyLimited(zip, file, MAX_PROJECT_BYTES)
              project = ProjectJson.decode(file.readText())
            }
            name == "poster.jpg" -> total += copyLimited(zip, File(staging, "poster.jpg"))
            name.startsWith("assets/") -> {
              val file = name.removePrefix("assets/")
              if (!SAFE_NAME.matches(file)) continue
              total += copyLimited(zip, File(staging, file))
            }
          }
          if (total > MAX_IMPORT_BYTES) throw IOException("This file is too large to import")
        }
      }
      val p = project ?: throw IOException("Not a Live Wallpaper Maker project")
      val now = System.currentTimeMillis()
      // Photo-editor files with odd names are dropped (the picture itself still works, it just can't be re-edited).
      val assets = p.assets.filter { SAFE_NAME.matches(it.file) }.map { a ->
        if (a.editFiles.any { !SAFE_NAME.matches(it) }) a.copy(edit = null, effects = null) else a
      }
      // Moving areas with odd file names are dropped (the photo still shows, it just doesn't move there).
      val scenes = p.scenes.map { s -> s.copy(layers = s.layers.map { l -> l.copy(live = l.live.filter { SAFE_NAME.matches(it.maskFile) }) }) }
      val imported = p.copy(id = Ids.new("p"), createdAt = now, updatedAt = now, assets = assets, scenes = scenes)
      storage.assetsDir.mkdirs()
      for (name in liveMasks(imported) + imported.assets.flatMap { listOf(it.file) + it.editFiles }) {
        val src = File(staging, name)
        val dst = File(storage.assetsDir, name)
        if (src.exists() && !dst.exists()) src.copyTo(dst)
      }
      save(imported, touch = false)
      File(staging, "poster.jpg").takeIf { it.exists() }?.copyTo(storage.posterFile(imported.id), overwrite = true)
      return imported
    } finally {
      staging.deleteRecursively()
    }
  }

  private fun copyLimited(input: InputStream, out: File, limit: Long = MAX_IMPORT_BYTES): Long {
    var n = 0L
    out.outputStream().use { o ->
      val buf = ByteArray(64 * 1024)
      while (true) {
        val r = input.read(buf)
        if (r < 0) break
        n += r
        if (n > limit) throw IOException("This file is too large to import")
        o.write(buf, 0, r)
      }
    }
    return n
  }

  companion object {
    private val SAFE_NAME = Regex("^[A-Za-z0-9_-][A-Za-z0-9._-]{0,119}$")
    private const val MAX_IMPORT_BYTES = 1_500_000_000L
    private const val MAX_PROJECT_BYTES = 20_000_000L
    private const val TAG = "LwmProjects"
    fun thumbName(assetId: String) = "$assetId-thumb.jpg"
  }
}
