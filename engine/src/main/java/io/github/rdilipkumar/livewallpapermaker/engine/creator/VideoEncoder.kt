package io.github.rdilipkumar.livewallpapermaker.engine.creator

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class NoFullPicture : IOException("The phone's video encoder gave no full picture when asked")

/**
 * H.264 encoder fed through a Surface, written to an MP4 with no audio.
 * [roughest] and [roughestLater] cap how coarse the first and the later pictures may be saved (H.264's scale: 0 is exact, 51
 * the coarsest), where the phone allows it.
 */
internal class VideoEncoder(private val outFile: File, val width: Int, val height: Int, fps: Int, bitrate: Int, roughest: Int? = null, roughestLater: Int? = null) {
  private val codec: MediaCodec = createEncoder(width, height)
  val inputSurface: Surface
  private val muxer: MediaMuxer
  private var track = -1
  private var started = false
  private var closed = false
  private val info = MediaCodec.BufferInfo()
  var framesWritten = 0; private set

  /** Pictures before this one only prepare the encoder and are not saved. */
  private var saveFromUs = 0L
  private var newestUs = -1L

  init {
    val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
      setInteger(MediaFormat.KEY_BIT_RATE, codec.codecInfo.getCapabilitiesForType(MIME).videoCapabilities.bitrateRange.clamp(bitrate))
      setInteger(MediaFormat.KEY_FRAME_RATE, fps)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, FULL_PICTURE_EVERY_SEC)
      if (roughest != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        codec.codecInfo.getCapabilitiesForType(MIME).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_QpBounds)
      ) {
        setInteger(MediaFormat.KEY_VIDEO_QP_I_MAX, roughest)
        if (roughestLater != null) setInteger(MediaFormat.KEY_VIDEO_QP_P_MAX, roughestLater)
      }
    }
    try {
      codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      inputSurface = codec.createInputSurface()
      codec.start()
      outFile.parentFile?.mkdirs()
      muxer = MediaMuxer(outFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    } catch (t: Throwable) {
      runCatching { codec.release() }
      throw t
    }
  }

  /**
   * Sends the first picture until the encoder has settled, then saves it as a full picture. Without this an encoder
   * starts soft and sharpens over the next second, so a loop visibly jumps from sharp to soft each time it starts again.
   * [send] draws the first picture for a time in nanoseconds. Returns how much later all following pictures must be.
   */
  fun warmUp(stepNanos: Long, send: (Long) -> Unit): Long {
    if (!canWarmUp) return 0L.also(send)
    saveFromUs = Long.MAX_VALUE
    for (i in 0 until WARM_UP_FRAMES) {
      send(i * stepNanos)
      drain(false)
    }
    for (i in WARM_UP_FRAMES until WARM_UP_FRAMES + WARM_UP_TRIES) {
      waitFor((i - 1) * stepNanos / 1000) // a request made too early would go to a picture still in the queue
      codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
      saveFromUs = i * stepNanos / 1000
      send(i * stepNanos)
      waitFor(saveFromUs)
      if (framesWritten > 0) return i * stepNanos
    }
    canWarmUp = false
    throw NoFullPicture()
  }

  private fun waitFor(us: Long) {
    val deadline = SystemClock.uptimeMillis() + WARM_UP_WAIT_MS
    while (newestUs < us && SystemClock.uptimeMillis() < deadline) {
      drain(false)
      if (newestUs < us) Thread.sleep(1)
    }
  }

  private fun shouldSave(): Boolean {
    if (framesWritten > 0) return true
    return info.presentationTimeUs >= saveFromUs && (saveFromUs == 0L || info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
  }

  /** Moves finished frames into the file. With [endOfStream], waits for the very last one or throws. */
  fun drain(endOfStream: Boolean) {
    if (endOfStream) codec.signalEndOfInputStream()
    var deadline = SystemClock.uptimeMillis() + STALL_MS
    while (true) {
      val idx = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
      when {
        idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
          if (!endOfStream) return
          if (SystemClock.uptimeMillis() > deadline) throw IOException("The phone's video encoder stopped before the end")
        }
        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          check(!started) { "Encoder format changed twice" }
          track = muxer.addTrack(codec.outputFormat)
          muxer.start()
          started = true
        }
        idx >= 0 -> {
          deadline = SystemClock.uptimeMillis() + STALL_MS
          val buf = codec.getOutputBuffer(idx)
          val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
          if (!isConfig && info.size > 0) newestUs = max(newestUs, info.presentationTimeUs)
          if (buf != null && info.size > 0 && started && !isConfig && shouldSave()) {
            buf.position(info.offset)
            buf.limit(info.offset + info.size)
            if (framesWritten == 0) saveFromUs = info.presentationTimeUs
            info.presentationTimeUs -= saveFromUs
            muxer.writeSampleData(track, buf, info)
            framesWritten++
          }
          codec.releaseOutputBuffer(idx, false)
          if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
        }
      }
    }
  }

  /** Completes the file. Throws if anything is missing from it. */
  fun finish() {
    drain(true)
    if (framesWritten == 0) throw IOException("The phone's video encoder gave no pictures")
    muxer.stop() // writes the index; without it the file can't be played
    closed = true
    release()
  }

  /** Gives up: whatever state things are in, frees them and removes the file. */
  fun cancel() {
    if (started && !closed) runCatching { muxer.stop() }
    release()
    outFile.delete()
  }

  /** The file is already complete or being thrown away, so errors while letting go don't matter. */
  private fun release() {
    runCatching { codec.stop() }
    codec.release()
    inputSurface.release()
    runCatching { muxer.release() }
  }

  companion object {
    const val MIME = "video/avc"
    private const val STALL_MS = 5000L
    private const val WARM_UP_FRAMES = 30
    private const val WARM_UP_TRIES = 6
    private const val WARM_UP_WAIT_MS = 400L

    /** False once an encoder has ignored the request for a full picture. */
    @Volatile private var canWarmUp = true

    /** Runs [make], and once more without warming up if this phone's encoder can't do that. */
    fun <T> withWarmUp(make: () -> T): T = try {
      make()
    } catch (e: NoFullPicture) {
      Log.w("LwmEncoder", "This encoder gives no full picture when asked, so the loop starts a little soft", e)
      make()
    }

    /**
     * Output size: same shape as the source, short side at most [maxShortSide], long side at most 2560,
     * multiples of 16, and something the phone's H.264 encoder accepts.
     */
    fun pickSize(srcW: Int, srcH: Int, maxShortSide: Int): Pair<Int, Int> {
      var s = min(1f, maxShortSide.toFloat() / max(1, min(srcW, srcH)))
      s = min(s, 2560f / max(1, max(srcW, srcH)))
      val all = encoders().map { it.second }
      // Prefer a size the main (hardware) encoder takes, so the matching hardware decoder plays it back too;
      // e.g. MediaTek encodes from 160x128 and decodes from 64x64. Any encoder will do as a fallback.
      for (caps in listOf(all.take(1), all)) fit(srcW, srcH, s, caps)?.let { return it }
      return round16(srcW * s) to round16(srcH * s)
    }

    /** Same shape at scale [s] or a bit smaller, else bigger (tiny clips), that one of [caps] accepts. */
    private fun fit(srcW: Int, srcH: Int, s: Float, caps: List<MediaCodecInfo.VideoCapabilities>): Pair<Int, Int>? {
      if (caps.isEmpty()) return round16(srcW * s) to round16(srcH * s)
      fun ok(w: Int, h: Int) = caps.any { c -> supports(c, w, h) }
      var t = s
      repeat(12) {
        val w = round16(srcW * t)
        val h = round16(srcH * t)
        if (ok(w, h)) return w to h
        t *= 0.85f
      }
      t = s
      repeat(12) {
        t *= 1.25f
        val w = round16(srcW * t)
        val h = round16(srcH * t)
        if (ok(w, h)) return w to h
      }
      return null
    }

    /** Every H.264 encoder on the phone, hardware ones first. */
    private fun encoders(): List<Pair<String, MediaCodecInfo.VideoCapabilities>> = runCatching {
      MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { it.isEncoder && !it.isAlias && it.supportedTypes.any { t -> t.equals(MIME, true) } }
        .sortedBy { if (it.isHardwareAccelerated) 0 else 1 }
        .mapNotNull { info -> runCatching { info.name to info.getCapabilitiesForType(MIME).videoCapabilities }.getOrNull() }
    }.getOrDefault(emptyList())

    private fun supports(c: MediaCodecInfo.VideoCapabilities, w: Int, h: Int) =
      runCatching { c.isSizeSupported(w, h) }.getOrDefault(false)

    /**
     * The first encoder that accepts this size. The phone's default H.264 encoder may refuse sizes another one
     * takes (e.g. MediaTek's hardware encoder and a 96x96 clip), so it is only the fallback.
     */
    private fun createEncoder(w: Int, h: Int): MediaCodec {
      val name = encoders().firstOrNull { (_, c) -> supports(c, w, h) }?.first
      return if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createEncoderByType(MIME)
    }

    /**
     * One full picture per loop. Every full picture is a little sharper or softer than the ones around it, so having
     * one each second made fine detail pulse once a second.
     */
    private const val FULL_PICTURE_EVERY_SEC = 60

    fun round16(v: Float): Int = max(16, (v / 16f).roundToInt() * 16)

    fun bitrateFor(w: Int, h: Int, fps: Int): Int = (w.toLong() * h * fps * 0.16).toLong().coerceIn(1_500_000L, 24_000_000L).toInt()
  }
}
