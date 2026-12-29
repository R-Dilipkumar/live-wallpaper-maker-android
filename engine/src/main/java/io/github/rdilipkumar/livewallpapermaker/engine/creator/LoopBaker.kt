package io.github.rdilipkumar.livewallpapermaker.engine.creator

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.HandlerThread
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopStyle
import io.github.rdilipkumar.livewallpapermaker.engine.model.Pose
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BakeOptions(
  val trimStartMs: Long = 0,
  /** 0 = to the end. */
  val trimEndMs: Long = 0,
  val loop: LoopStyle = LoopStyle.CROSSFADE,
  /** Length of the blend; for [LoopStyle.PING_PONG], how long the clip slows down before each turn (0 = turns at once). */
  val loopWindowMs: Int = 500,
  val maxShortSide: Int = 1080,
  val maxFps: Int = 30,
  /** Extra frames, for smoother motion: videos get new ones up to 60 fps that follow the movement; GIFs are faded. */
  val smooth: Boolean = false,
)

data class BakeResult(val width: Int, val height: Int, val durationMs: Long, val frames: Int)

/**
 * Turns a video or GIF into a short MP4 that loops seamlessly, using the GPU and the phone's encoder.
 * The loop style is baked in, so the wallpaper only has to play the file. Blocking; call from a worker thread.
 *
 * [LoopTimeline] says which moments of the clip each frame shows. Crossfade/zoom blend the clip's end with its
 * skipped opening (read by a second decoder), so the last frame flows into the first. Forward and back saves
 * every frame on the way and plays them again in reverse.
 */
object LoopBaker {
  /** Ping-pong keeps every frame on disk for the way back, so it is limited to this length. */
  const val PING_PONG_MAX_MS = 15_000L
  private const val SMOOTH_FPS = 60

  /** Long side of the copies compared when looking for repeated frames, and its share of the progress bar. */
  private const val LOOK_SIDE = 128f
  private const val LOOKING_SHARE = 0.1f

  /** A saved JPEG frame, measured at 0.3 bytes per pixel for a detailed 1080p clip, with some room. */
  private const val SAVED_BYTES_PER_PIXEL = 0.45f

  fun bake(
    source: File,
    isGif: Boolean,
    options: BakeOptions,
    out: File,
    cacheDir: File,
    isCancelled: () -> Boolean = { false },
    onProgress: (Float) -> Unit = {},
  ): BakeResult = VideoEncoder.withWarmUp { bakeOnce(source, isGif, options, out, cacheDir, isCancelled, onProgress) }

  private fun bakeOnce(
    source: File,
    isGif: Boolean,
    options: BakeOptions,
    out: File,
    cacheDir: File,
    isCancelled: () -> Boolean,
    onProgress: (Float) -> Unit,
  ): BakeResult {
    val cbThread = HandlerThread("lwm-bake-frames").apply { start() }
    val cbHandler = Handler(cbThread.looper)
    val egl = EglCore(recordable = true)
    val pbuffer = egl.createPbuffer(1, 1)
    egl.makeCurrent(pbuffer)
    val painter = Painter()
    val gifBytes = if (isGif) source.readBytes() else null
    val opened = ArrayList<BakeSource>()
    val readers = ArrayList<ClipReader>()
    var encoder: VideoEncoder? = null
    var still: StillTexture? = null
    val tempDir = File(cacheDir, "pingpong-" + System.nanoTime())

    fun open(): BakeSource {
      val endMs = if (options.trimEndMs > 0) options.trimEndMs else Long.MAX_VALUE / 1000
      val s = if (gifBytes != null) {
        GifBakeSource(gifBytes, options.trimStartMs, if (options.trimEndMs > 0) options.trimEndMs else 0, options.smooth)
      } else {
        VideoBakeSource(source, options.trimStartMs * 1000, endMs * 1000, cbHandler)
      }
      opened += s
      return s
    }

    try {
      val main = open()
      val pingPong = options.loop == LoopStyle.PING_PONG
      val durationUs = if (pingPong) min(main.durationUs, PING_PONG_MAX_MS * 1000) else main.durationUs
      val sourceFps = if (main.fps > 0) main.fps else 30f
      val softer = options.smooth && !isGif // a GIF already comes blended, at 30 fps
      val fps = if (softer) SMOOTH_FPS else min(options.maxFps.toFloat(), sourceFps).roundToInt().coerceIn(5, 60)
      val timeline = LoopTimeline(durationUs, fps, options.loop, options.loopWindowMs * 1000L)
      val step = timeline.stepUs

      val (outW, outH) = VideoEncoder.pickSize(main.width, main.height, options.maxShortSide)
      if (pingPong) {
        val needed = (timeline.frames * outW.toLong() * outH * SAVED_BYTES_PER_PIXEL).toLong()
        if (cacheDir.usableSpace < needed) {
          throw IOException("Playing back and forth needs ${needed / 1_000_000} MB of free space for a moment. Free some up, or use a shorter clip")
        }
      }
      val enc = VideoEncoder(out, outW, outH, fps, VideoEncoder.bitrateFor(outW, outH, fps))
      encoder = enc
      val encSurface = egl.createWindowSurface(enc.inputSurface)
      val screen = Target(null, outW, outH)
      val full = Pose(outW / 2f, outH / 2f, outW.toFloat(), outH.toFloat(), 0f, 1f)

      var written = 0
      val expected = timeline.frames + timeline.framesBack
      val turnsSlowly = pingPong && options.loopWindowMs > 0
      val inBetween = when {
        softer || (turnsSlowly && !isGif) -> InBetween.MOTION
        turnsSlowly -> InBetween.FADE // drawn GIFs have flat colours and hard jumps; there is little movement to follow
        else -> InBetween.NEAREST
      }
      // Without extra frames only the slow turns need new ones; the rest shows the frames as they were filmed.
      val snap = if (softer) 0.04f else 0.25f

      fun checkCancel() {
        if (isCancelled()) throw CancellationException("Cancelled")
      }
      egl.makeCurrent(encSurface)
      val rhythm =
        if (inBetween == InBetween.MOTION) rhythmOf(open(), painter, durationUs, ::checkCancel) { onProgress(it * LOOKING_SHARE) } else null
      val progressFrom = if (rhythm != null) LOOKING_SHARE else 0f
      fun reader(source: BakeSource) = ClipReader(source, painter, outW, outH, inBetween, snap, rhythm).also { readers += it }

      var later = 0L

      /** Draws via [drawBody] and sends the frame to the encoder at grid slot [k]. */
      fun emit(k: Int, drawBody: () -> Unit) {
        egl.makeCurrent(encSurface)
        fun send(nanos: Long) {
          painter.use(screen)
          painter.clear(0xFF000000.toInt())
          drawBody()
          egl.setPresentationTime(encSurface, nanos)
          if (!egl.swap(encSurface)) throw IOException("The video encoder refused a picture")
        }
        if (written == 0) later = enc.warmUp(step * 1000, ::send) - k * step * 1000 else send(later + k * step * 1000)
        enc.drain(false)
        written++
        if (k % 4 == 0) onProgress((progressFrom + (1f - progressFrom) * k / expected).coerceAtMost(0.99f))
      }

      val clip = reader(main)
      val opening = if (timeline.style == LoopStyle.CROSSFADE || timeline.style == LoopStyle.ZOOM_DISSOLVE) reader(open()) else null
      val saved = ArrayList<File>()
      var lastShown = ""
      var frames = 0
      egl.makeCurrent(encSurface)
      for (k in 0 until timeline.frames) {
        checkCancel()
        val draws = timeline.at(k)
        val pictures = draws.map { d -> (if (d.fromOpening) opening!! else clip).frameAt(d.sourceUs) }
        if (clip.finished && opening == null) break // the file was shorter than it said
        frames = k + 1
        val now = draws.joinToString { d -> "${(if (d.fromOpening) opening!! else clip).shown}/${d.alpha}/${d.zoom}" }
        if (pingPong) {
          painter.use(Target(pictures[0], outW, outH))
          saved += File(tempDir, "f$k.jpg").also { f ->
            val bmp = Gl.readPixels(outW, outH)
            bmp.saveTo(f, Bitmap.CompressFormat.JPEG, 92)
            bmp.recycle()
          }
        }
        // A slow clip repeats pictures; sending each once keeps the file small.
        if (now == lastShown && k < timeline.frames - 1) continue
        lastShown = now
        emit(k) {
          draws.forEachIndexed { i, d ->
            val pose = full.copy(width = full.width * d.zoom, height = full.height * d.zoom, opacity = d.alpha)
            painter.drawTexture(pictures[i].texture, false, Gl.IDENTITY, pose, null, 0f, BlendMode.NORMAL)
          }
        }
      }
      if (pingPong) {
        val tex = StillTexture().also { still = it }
        for (i in saved.size - 2 downTo 1) {
          checkCancel()
          val bmp = BitmapFactory.decodeFile(saved[i].path) ?: throw IOException("A frame for the way back could not be read")
          egl.makeCurrent(encSurface)
          tex.load(bmp)
          bmp.recycle()
          saved[i].delete()
          emit(frames++) { painter.drawTexture(tex.texture, false, Gl.FLIP_V, full, null, 0f, BlendMode.NORMAL) }
        }
      }
      if (written == 0) throw IOException("No frames could be read from this file")
      egl.makeCurrent(pbuffer)
      egl.releaseSurface(encSurface)
      enc.finish()
      encoder = null
      onProgress(1f)
      return BakeResult(outW, outH, frames * step / 1000, written)
    } catch (t: Throwable) {
      encoder?.cancel()
      out.delete()
      throw t
    } finally {
      runCatching { egl.makeCurrent(pbuffer) }
      opened.forEach { runCatching { it.release() } }
      readers.forEach { it.release() }
      still?.release()
      painter.release()
      egl.releaseSurface(pbuffer)
      egl.release()
      cbThread.quitSafely()
      tempDir.deleteRecursively()
    }
  }

  /** Looks through the whole clip once for repeated frames and changes of shot. */
  private fun rhythmOf(source: BakeSource, painter: Painter, durationUs: Long, checkCancel: () -> Unit, onProgress: (Float) -> Unit): FrameRhythm {
    val small = LOOK_SIDE / max(source.width, source.height)
    val w = max(8, (source.width * small).roundToInt())
    val h = max(8, (source.height * small).roundToInt())
    val look = Fbo(w, h)
    val times = ArrayList<Long>()
    val changes = ArrayList<Float>()
    var last = IntArray(0)
    try {
      while (true) {
        checkCancel()
        val t = source.next()
        if (t < 0 || t >= durationUs) break
        painter.use(Target(look, w, h))
        painter.copyFull(source.texture, source.oes, source.texMatrix)
        val bmp = Gl.readPixels(w, h)
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        bmp.recycle()
        times += t
        changes += if (last.isEmpty()) 0f else change(last, px)
        last = px
        if (times.size % 10 == 0) onProgress((t.toFloat() / durationUs).coerceAtMost(1f))
      }
    } finally {
      look.release()
    }
    return FrameRhythm.of(times.toLongArray(), changes.toFloatArray(), durationUs)
  }

  /** Average difference per colour, 0..255. */
  private fun change(a: IntArray, b: IntArray): Float {
    var sum = 0L
    for (i in a.indices) for (shift in 0..16 step 8) sum += abs((a[i] shr shift and 0xFF) - (b[i] shr shift and 0xFF))
    return sum / (a.size * 3f)
  }
}
