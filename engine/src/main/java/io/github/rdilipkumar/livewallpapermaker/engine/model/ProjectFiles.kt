package io.github.rdilipkumar.livewallpapermaker.engine.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What the wallpaper is showing right now: a snapshot of a project taken when the user tapped Apply. */
@Serializable
data class ActiveWallpaper(val project: Project, val appliedAt: Long = 0)

/** A saved file that isn't there is normal; one that is there but can't be read means someone's work is at risk. */
sealed interface SavedFile<out T> {
  data class Ok<T>(val value: T) : SavedFile<T>
  data object Missing : SavedFile<Nothing>
  data class Unreadable(val file: File, val cause: Exception) : SavedFile<Nothing>
}

fun <T> SavedFile<T>.valueOrNull(): T? = (this as? SavedFile.Ok)?.value

/** The project was saved by a newer version of the app; opening it here would lose what this version doesn't know. */
class NewerFormatException(version: Int) : IOException("Made with a newer version of the app (format $version)")

/** Brings projects saved by older versions up to date. */
internal object ProjectFormat {
  fun upgrade(p: Project): Project {
    if (p.formatVersion > Project.CURRENT_FORMAT) throw NewerFormatException(p.formatVersion)
    var q = p
    if (q.formatVersion < 2) q = q.copy(scenes = q.scenes.map { s -> s.copy(layers = s.layers.map(::spinDirection)) })
    return q.copy(formatVersion = Project.CURRENT_FORMAT)
  }

  /** Format 1 kept the direction of Spin in its "amount": under half meant the other way round. */
  private fun spinDirection(l: Layer): Layer =
    if (l.motion.preset == MotionPreset.SPIN && l.motion.presetAmount < 0.5f) l.copy(motion = l.motion.copy(presetReverse = true)) else l
}

object ProjectJson {
  val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    coerceInputValues = true
    explicitNulls = false
  }

  fun encode(project: Project): String = json.encodeToString(Project.serializer(), project)
  fun decode(text: String): Project = ProjectFormat.upgrade(json.decodeFromString(Project.serializer(), text))

  fun encodeActive(active: ActiveWallpaper): String = json.encodeToString(ActiveWallpaper.serializer(), active)
  fun decodeActive(text: String): ActiveWallpaper =
    json.decodeFromString(ActiveWallpaper.serializer(), text).let { it.copy(project = ProjectFormat.upgrade(it.project)) }

  fun readProject(file: File): SavedFile<Project> = read(file, ::decode)
  fun readActive(file: File): SavedFile<ActiveWallpaper> = read(file, ::decodeActive)

  private fun <T> read(file: File, decode: (String) -> T): SavedFile<T> {
    if (!file.exists()) return SavedFile.Missing
    return try {
      SavedFile.Ok(decode(file.readText()))
    } catch (e: IOException) {
      SavedFile.Unreadable(file, e)
    } catch (e: IllegalArgumentException) { // SerializationException is one of these
      SavedFile.Unreadable(file, e)
    }
  }

  /** Writes to a temp file, flushes it to disk and renames it, so neither a reader nor a power cut sees half a file. */
  fun writeAtomic(file: File, text: String) {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".tmp")
    FileOutputStream(tmp).use { out ->
      out.write(text.toByteArray())
      out.fd.sync()
    }
    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
  }
}

/** File layout shared by the editor and the wallpaper process (both use the app's files folder). */
class StorageLayout(val root: File) {
  val assetsDir: File get() = File(root, "assets")
  val projectsDir: File get() = File(root, "projects")
  val activeFile: File get() = File(root, ACTIVE_NAME)
  val activePoster: File get() = File(root, "active-poster.jpg")

  fun assetFile(asset: Asset): File = File(assetsDir, asset.file)
  fun projectDir(id: String): File = File(projectsDir, id)
  fun projectFile(id: String): File = File(projectDir(id), "project.json")
  fun posterFile(id: String): File = File(projectDir(id), "poster.jpg")

  companion object {
    const val ACTIVE_NAME = "active.json"
  }
}
