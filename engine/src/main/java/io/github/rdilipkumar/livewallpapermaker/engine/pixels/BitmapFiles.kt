package io.github.rdilipkumar.livewallpapermaker.engine.pixels

import android.graphics.Bitmap
import java.io.File
import java.io.IOException

/** Saves the picture, or throws: a half-written or refused picture never ends up at [file]. */
fun Bitmap.saveTo(file: File, format: Bitmap.CompressFormat, quality: Int) {
  file.parentFile?.mkdirs()
  val tmp = File(file.parentFile, file.name + ".tmp")
  try {
    val written = tmp.outputStream().use { compress(format, quality, it) }
    if (!written) throw IOException("Android could not write the picture ${file.name}")
    if (!tmp.renameTo(file)) throw IOException("Could not save ${file.name}")
  } catch (e: Throwable) {
    tmp.delete()
    throw e
  }
}
