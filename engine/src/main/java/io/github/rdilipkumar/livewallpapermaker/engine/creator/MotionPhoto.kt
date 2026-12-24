package io.github.rdilipkumar.livewallpapermaker.engine.creator

import java.io.InputStream

/**
 * Motion photos (Google "MP" / Samsung motion photos) are a normal JPEG or HEIC with a short MP4 appended.
 * This finds where that MP4 starts, by looking for an MP4 "ftyp" box after the start of the file.
 */
object MotionPhoto {
  private val BRANDS = setOf("mp41", "mp42", "isom", "iso2", "iso4", "iso5", "iso6", "avc1", "M4V ", "3gp4", "3gp5", "qt  ")
  private const val FTYP = 0x66747970

  /** HEIC files start with their own ftyp box, so an MP4 can't start this early. */
  private const val FIRST_BOX_START = 12L
  private const val MIN_VIDEO_BYTES = 1024L

  /** Byte offset of the embedded video, or -1 when the photo has none. Reads the stream once, keeping almost nothing in memory. */
  fun findVideoOffset(input: InputStream): Long {
    var size = 0
    var type = 0
    var brand = 0
    var read = 0L
    var found = -1L
    val buf = ByteArray(64 * 1024)
    while (true) {
      val n = input.read(buf)
      if (n < 0) return -1
      if (found >= 0 && read + n - found > MIN_VIDEO_BYTES) return found
      for (i in 0 until n) {
        // The last 12 bytes as three big-endian numbers: a box's size, its type and its first field.
        size = (size shl 8) or (type ushr 24)
        type = (type shl 8) or (brand ushr 24)
        brand = (brand shl 8) or (buf[i].toInt() and 0xFF)
        val start = read + i + 1 - 12
        if (found < 0 && type == FTYP && start >= FIRST_BOX_START && size in 12..256 && text(brand) in BRANDS) found = start
      }
      read += n
      if (found >= 0 && read - found > MIN_VIDEO_BYTES) return found
    }
  }

  private fun text(v: Int) = String(CharArray(4) { (v ushr (24 - 8 * it) and 0xFF).toChar() })
}
