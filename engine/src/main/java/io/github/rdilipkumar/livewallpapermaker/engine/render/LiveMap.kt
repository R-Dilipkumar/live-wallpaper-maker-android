package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.opengl.GLES30
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveArea
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskFile
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.Masks
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The painted moving areas of one layer, packed into one small texture (one area per colour channel),
 * plus each area's sway pivot (top middle of the area, in texture coordinates with v up).
 */
internal class LiveMap(dir: File, val areas: List<LiveArea>, loader: SourceLoader) {
  private class Packed(val width: Int, val height: Int, val pixels: ByteBuffer, val count: Int, val anchors: FloatArray)

  val signature: String = signatureOf(areas)
  var texture = 0; private set
  var count = 0; private set
  val anchors = FloatArray(16)
  var settled = false; private set
  private var released = false

  init {
    loader.load({ pack(dir, areas.take(LiveArea.MAX)) }) { result ->
      settled = true
      result.onSuccess { if (!released) upload(it) }
        .onFailure { Log.e("LwmLive", "Could not load moving areas $signature", it) }
    }
  }

  private fun upload(p: Packed) {
    p.anchors.copyInto(anchors)
    texture = Gl.createTexture()
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
    GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, p.width, p.height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, p.pixels)
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
    count = p.count
  }

  fun release() {
    released = true
    Gl.deleteTexture(texture)
    texture = 0
    count = 0
  }

  companion object {
    private const val MAX_SIDE = 640

    fun signatureOf(areas: List<LiveArea>): String = areas.joinToString("|") { it.maskFile }

    /** Masks are smooth shapes: a small texture is plenty and costs little memory. */
    private fun pack(dir: File, areas: List<LiveArea>): Packed {
      val masks = areas.map { a ->
        try {
          MaskFile.read(File(dir, a.maskFile))
        } catch (e: IOException) {
          Log.e("LwmLive", "Could not read the moving area ${a.maskFile}", e)
          null
        }
      }
      val (w0, h0, _) = masks.firstNotNullOfOrNull { it } ?: throw IOException("None of the moving areas could be read")
      val s = min(1f, MAX_SIDE.toFloat() / max(w0, h0))
      val tw = max(1, (w0 * s).roundToInt())
      val th = max(1, (h0 * s).roundToInt())
      // An unreadable area stays empty, so the others keep their own channel.
      val small = masks.map { it?.let { (w, h, m) -> Masks.resize(m, w, h, tw, th) } ?: ByteArray(tw * th) }
      val pixels = ByteBuffer.allocateDirect(tw * th * 4)
      for (i in 0 until tw * th) for (c in 0 until 4) pixels.put(if (c < small.size) small[c][i] else 0)
      pixels.rewind()
      val anchors = FloatArray(16)
      small.forEachIndexed { k, m ->
        val b = Masks.bounds(m, tw, th, 40)
        anchors[k * 4] = if (b == null) 0.5f else (b.l + b.r) / 2f / tw
        anchors[k * 4 + 1] = if (b == null) 1f else 1f - b.t.toFloat() / th
      }
      return Packed(tw, th, pixels, small.size, anchors)
    }
  }
}
