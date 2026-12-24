package io.github.rdilipkumar.livewallpapermaker.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import io.github.rdilipkumar.livewallpapermaker.engine.creator.ExportOptions
import io.github.rdilipkumar.livewallpapermaker.engine.creator.SceneExporter
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Renders a scene to a video or GIF and saves it in the phone's gallery. */
class GalleryExporter(private val context: Context, private val storage: StorageLayout) {
  /** GL work stays on one thread (EGL contexts belong to a thread). */
  private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "lwm-export") }.asCoroutineDispatcher()

  suspend fun export(project: Project, sceneId: String, options: ExportOptions, onProgress: (Float) -> Unit): Uri {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val tmp = File(dir, "export-${System.nanoTime()}." + if (options.gif) "gif" else "mp4")
    try {
      val ctx = currentCoroutineContext()
      withContext(dispatcher) {
        SceneExporter.export(context, storage, project, sceneId, options, tmp, isCancelled = { !ctx.isActive }, onProgress = onProgress)
      }
      return withContext(Dispatchers.IO) { saveToGallery(tmp, options.gif, project.name) }
    } finally {
      tmp.delete()
    }
  }

  private fun saveToGallery(file: File, gif: Boolean, name: String): Uri {
    val resolver = context.contentResolver
    val clean = safeFileName(name).ifEmpty { "Wallpaper" }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val values = ContentValues().apply {
      put(MediaStore.MediaColumns.DISPLAY_NAME, "$clean $stamp." + if (gif) "gif" else "mp4")
      put(MediaStore.MediaColumns.MIME_TYPE, if (gif) "image/gif" else "video/mp4")
      put(MediaStore.MediaColumns.RELATIVE_PATH, (if (gif) "Pictures" else "Movies") + "/Live Wallpaper Maker")
      put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val collection =
      if (gif) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
      else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val uri = resolver.insert(collection, values) ?: throw IOException("Couldn't save to the gallery")
    try {
      val out = resolver.openOutputStream(uri) ?: throw IOException("Couldn't write the file")
      out.use { o -> file.inputStream().use { it.copyTo(o) } }
      val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
      if (resolver.update(uri, done, null, null) == 0) throw IOException("The gallery didn't accept the file")
      return uri
    } catch (e: Exception) {
      resolver.delete(uri, null, null)
      throw e
    }
  }
}

/** [name] with only characters every file system takes. */
fun safeFileName(name: String): String = name.replace(Regex("[^A-Za-z0-9 _-]"), "").replace(Regex("\\s+"), " ").trim()
