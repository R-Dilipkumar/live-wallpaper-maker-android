package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.creator.VideoEncoder
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.min

/** Turns arrows on a photo into one exact loop. Blocking; run it on a worker thread. */
object EffectLoopMaker {
  const val FPS = 60
  private const val MAX_SHORT_SIDE = 1080

  class Result(val width: Int, val height: Int, val durationMs: Long, val poster: Bitmap)

  fun make(
    assets: AssetManager, effects: List<EffectInfo>, picture: EffectPicture, arrows: List<EffectArrow>, out: File,
    isCancelled: () -> Boolean = { false }, onProgress: (Float) -> Unit = {},
  ): Result {
    var best: Result? = null
    var smallest = Double.MAX_VALUE
    val next = File(out.path + ".try")
    try {
      for ((i, q) in TRIES.withIndex()) {
        val calm = if (q.grain == 0) picture else picture.withPhoto(FineGrain.soften(picture.photo, q.grain))
        val made = VideoEncoder.withWarmUp { makeOnce(assets, effects, calm, arrows, next, q, isCancelled) { onProgress((i + it) / (i + 1)) } }
        val jump = made.jumpIn(next)
        Log.i(TAG, "The seam jumps by %.2f of 255 with grain up to %d smoothed, %d KB".format(jump, q.grain, next.length() / 1024))
        if (jump < smallest) {
          smallest = jump
          best = made.result
          Files.move(next.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        if (jump <= INVISIBLE) break
      }
      return checkNotNull(best)
    } catch (t: Throwable) {
      out.delete()
      throw t
    } finally {
      next.delete()
    }
  }

  /** The finished file, with the first and last picture as they were drawn. */
  private class Made(val result: Result, private val first: Bitmap, private val last: Bitmap) {
    /**
     * How much places that stand still between the last and the first drawn picture change in the saved [file]. Encoders lose
     * a photo's fine grain during a loop and get it back at its start, which flickers. They differ from phone to phone, so
     * the result is measured instead of trusted.
     */
    fun jumpIn(file: File): Double {
      val r = MediaMetadataRetriever()
      try {
        r.setDataSource(file.path)
        val a = r.getFrameAtIndex(0) ?: return 0.0
        val z = r.getFrameAtIndex((result.durationMs * FPS / 1000).toInt() - 1) ?: return 0.0
        return stillChange(first, last, a, z)
      } finally {
        r.release()
      }
    }
  }

  /** Mean change from [z] to [a] in the blocks where [first] and [last] are the same. */
  private fun stillChange(first: Bitmap, last: Bitmap, a: Bitmap, z: Bitmap): Double {
    val w = min(first.width, a.width)
    val rows = List(4) { IntArray(w) }
    var sum = 0L
    var count = 0
    for (y in 0 until min(first.height, a.height) step 3) {
      for ((row, b) in rows.zip(listOf(first, last, a, z))) b.getPixels(row, 0, w, 0, y, w, 1)
      for (x0 in 0 until w - BLOCK step BLOCK) {
        if ((x0 until x0 + BLOCK).any { abs(green(rows[0][it]) - green(rows[1][it])) > 1 }) continue
        for (x in x0 until x0 + BLOCK) sum += abs(green(rows[2][x]) - green(rows[3][x]))
        count += BLOCK
      }
    }
    return if (count == 0) 0.0 else sum.toDouble() / count
  }

  private fun green(c: Int) = c shr 8 and 255

  private fun makeOnce(
    assets: AssetManager, effects: List<EffectInfo>, picture: EffectPicture, arrows: List<EffectArrow>, out: File, q: Try,
    isCancelled: () -> Boolean, onProgress: (Float) -> Unit,
  ): Made {
    val (w, h) = VideoEncoder.pickSize(picture.photo.width, picture.photo.height, MAX_SHORT_SIDE)
    val seconds = picture.motion.seconds(arrows)
    val frames = seconds * FPS
    val egl = EglCore(recordable = true)
    val idle = egl.createPbuffer(1, 1)
    egl.makeCurrent(idle)
    var renderer: EffectRenderer? = null
    var encoder: VideoEncoder? = null
    try {
      var refused: EffectInfo? = null
      val r = EffectRenderer(assets, effects) { refused = it }.also { renderer = it }
      val enc = VideoEncoder(out, w, h, FPS, (VideoEncoder.bitrateFor(w, h, FPS) * q.room).toInt(), q.roughest, q.roughestLater).also { encoder = it }
      val surface = egl.createWindowSurface(enc.inputSurface)
      egl.makeCurrent(surface)
      var poster: Bitmap? = null
      var first: Bitmap? = null
      var last: Bitmap? = null
      fun send(i: Int, nanos: Long) {
        if (isCancelled()) throw CancellationException("Cancelled")
        r.draw(picture, arrows, i.toFloat() / frames, w, h)
        refused?.let { throw IOException("this phone can't draw ${it.name}. Remove it and try again") }
        if (i == POSTER_FRAME) poster = Gl.readPixels(w, h)
        if (i == 0 && first == null) first = Gl.readPixels(w, h)
        if (i == frames - 1) last = Gl.readPixels(w, h)
        egl.setPresentationTime(surface, nanos)
        if (!egl.swap(surface)) throw IOException("the video encoder refused a picture")
      }
      val later = enc.warmUp(1_000_000_000L / FPS) { send(0, it) }
      for (i in 1 until frames) {
        send(i, later + i * 1_000_000_000L / FPS)
        enc.drain(false)
        onProgress((i + 1f) / frames * 0.98f)
      }
      egl.makeCurrent(idle)
      egl.releaseSurface(surface)
      enc.finish()
      encoder = null
      if (enc.framesWritten < frames) throw IOException("the video encoder saved ${enc.framesWritten} of $frames pictures")
      onProgress(1f)
      return Made(Result(w, h, seconds * 1000L, checkNotNull(poster)), checkNotNull(first), checkNotNull(last))
    } catch (t: Throwable) {
      encoder?.cancel()
      out.delete()
      throw t
    } finally {
      runCatching { egl.makeCurrent(idle) }
      renderer?.release()
      egl.releaseSurface(idle)
      egl.release()
    }
  }

  private const val POSTER_FRAME = 72
  private const val TAG = "LwmEffects"
  private const val BLOCK = 16

  /** Less than this nobody sees. */
  private const val INVISIBLE = 0.8
  /** One way to save the loop: how strong grain is smoothed, how coarse pictures may be, and how much room the file gets. */
  private class Try(val grain: Int, val roughest: Int, val roughestLater: Int?, val room: Float)

  /** The photo as it is first. Smoothing makes room for keeping the rest exact. */
  private val TRIES = listOf(Try(0, 12, null, 1.5f), Try(10, 14, 20, 2f), Try(18, 12, 17, 2.5f))
}
