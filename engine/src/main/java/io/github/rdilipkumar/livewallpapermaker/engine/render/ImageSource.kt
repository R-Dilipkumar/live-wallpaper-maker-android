package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.StickerInfo
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class ImageSource(file: File, maxDim: Int, loader: SourceLoader) : FrameSource {
  override val oes = false
  override val texMatrix: FloatArray = Gl.FLIP_V
  override var texture = 0; private set
  override var width = 1; private set
  override var height = 1; private set
  override val frameCounter = 1L
  override val ready get() = texture != 0
  override var settled = false; private set
  private var released = false

  init {
    loader.load({ decode(file, maxDim) }) { result ->
      settled = true
      val bmp = result.getOrElse {
        Log.e("LwmImage", "Could not load ${file.name}", it)
        return@load
      }
      if (!released) {
        width = bmp.width
        height = bmp.height
        texture = Gl.uploadBitmap(bmp)
      }
      bmp.recycle()
    }
  }

  override fun release() {
    released = true
    Gl.deleteTexture(texture)
    texture = 0
  }

  private companion object {
    fun decode(file: File, maxDim: Int): Bitmap =
      ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        val s = min(1f, maxDim.toFloat() / max(w, h))
        if (s < 1f) decoder.setTargetSize(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      }
  }
}

/** An animated transparent sticker: one sheet texture, the visible frame chosen by time. */
internal class StickerSource(file: File, private val info: StickerInfo, loader: SourceLoader) : FrameSource {
  override val oes = false
  override val texMatrix: FloatArray = FloatArray(16)
  override var texture = 0; private set
  override val width = info.frameW
  override val height = info.frameH
  override var frameCounter = 0L; private set
  override val ready get() = texture != 0
  override var settled = false; private set
  private var released = false
  private var sheetW = 1
  private var sheetH = 1
  private var frame = -1

  init {
    loader.load({ BitmapFactory.decodeFile(file.path) ?: throw IOException("Not a picture: ${file.name}") }) { result ->
      settled = true
      val bmp = result.getOrElse {
        Log.e("LwmSticker", "Could not load ${file.name}", it)
        return@load
      }
      if (!released) {
        sheetW = bmp.width
        sheetH = bmp.height
        texture = Gl.createTexture()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        frame = -1
        setTime(0)
      }
      bmp.recycle()
    }
  }

  /** Picks the frame showing at [ms]; returns true if it changed. */
  fun setTime(ms: Long): Boolean {
    val delays = info.delays.ifEmpty { listOf(100) }
    var t = Math.floorMod(ms, info.totalMs.toLong()).toInt()
    var index = 0
    while (index < delays.size - 1 && t >= delays[index]) {
      t -= delays[index]
      index++
    }
    if (index == frame) return false
    frame = index
    val col = index % info.cols
    val row = index / info.cols
    val x0 = info.pad + col * (info.frameW + info.pad)
    val y0 = info.pad + row * (info.frameH + info.pad)
    Matrix.setIdentityM(texMatrix, 0)
    texMatrix[0] = info.frameW.toFloat() / sheetW
    texMatrix[5] = -info.frameH.toFloat() / sheetH
    texMatrix[12] = x0.toFloat() / sheetW
    texMatrix[13] = (y0 + info.frameH).toFloat() / sheetH
    frameCounter++
    return true
  }

  override fun release() {
    released = true
    Gl.deleteTexture(texture)
    texture = 0
  }
}
