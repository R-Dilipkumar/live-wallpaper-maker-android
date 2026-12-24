package io.github.rdilipkumar.livewallpapermaker.engine.pixels

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** Masks on disk: a small header and the bytes, deflate-compressed. */
object MaskFile {
  private const val MAGIC = 0x4C574D4B // "LWMK"

  fun write(file: File, w: Int, h: Int, mask: ByteArray) {
    require(mask.size == w * h)
    file.parentFile?.mkdirs()
    val tmp = File(file.path + ".tmp")
    DataOutputStream(DeflaterOutputStream(tmp.outputStream().buffered())).use { out ->
      out.writeInt(MAGIC)
      out.writeInt(w)
      out.writeInt(h)
      out.write(mask)
    }
    if (!tmp.renameTo(file)) {
      file.delete()
      if (!tmp.renameTo(file)) throw IOException("Could not save ${file.name}")
    }
  }

  /** Returns (w, h, mask). */
  fun read(file: File): Triple<Int, Int, ByteArray> =
    DataInputStream(InflaterInputStream(file.inputStream().buffered())).use { input ->
      if (input.readInt() != MAGIC) throw IOException("Not a mask file")
      val w = input.readInt()
      val h = input.readInt()
      if (w !in 1..16384 || h !in 1..16384) throw IOException("Bad mask size")
      val m = ByteArray(w * h)
      input.readFully(m)
      Triple(w, h, m)
    }
}
