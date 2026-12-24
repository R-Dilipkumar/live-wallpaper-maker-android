package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.opengl.Matrix
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.media.videoTrack
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Plays an MP4 forever with the hardware decoder into an OES texture.
 * Looping is gapless: at the end of the file the extractor jumps back to the start and timestamps keep
 * counting up, so the decoder never has to be flushed.
 * A decoder that fails (Android can take one away for another app) is started again after a pause that grows
 * with every failure in a row; the last picture stays up meanwhile.
 * Everything runs on the drawing thread except opening the decoder, which the [loader] does.
 */
internal class VideoSource(
  private val file: File,
  glHandler: Handler,
  private val loader: SourceLoader,
  private val onFrameAvailable: () -> Unit,
) : FrameSource {
  /** An opened decoder. */
  private class Player(val codec: MediaCodec, val extractor: MediaExtractor, val width: Int, val height: Int, val firstPts: Long, val frameDur: Long) {
    fun close() {
      runCatching { codec.stop() } // throws when the decoder is already dead, which is why we may be closing it
      codec.release()
      extractor.release()
    }
  }

  override val oes = true
  override val texture: Int = Gl.createOesTexture()
  override val texMatrix: FloatArray = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
  override var width = 1; private set
  override var height = 1; private set
  override var frameCounter = 0L; private set
  override val ready: Boolean get() = frameCounter > 0
  override val settled: Boolean get() = ready || failures > 0

  /** Failed starts or decoding errors in a row. */
  var failures = 0; private set
  val running: Boolean get() = player != null

  @Volatile private var pendingLatch = false
  private val surfaceTexture = SurfaceTexture(texture).apply {
    setOnFrameAvailableListener({
      pendingLatch = true
      onFrameAvailable()
    }, glHandler)
  }
  private val surface = Surface(surfaceTexture)

  private var player: Player? = null
  private var wanted = false
  private var opening = false
  private var retryAtMs = 0L
  private var framesSinceStart = 0

  /** Guards the hand-over of a freshly opened decoder, which [stop] may have made unwanted meanwhile. */
  private val handOver = Any()
  private var opened: Player? = null
  private var openId = 0

  private val info = MediaCodec.BufferInfo()
  private var maxPts = 0L
  private var lastPts = -1L
  private var loopOffset = 0L
  private var frameDur = 33_333L
  private var heldIndex = -1
  private var heldPts = 0L
  private var skew = 0L
  private var rebase = false

  /** Starts decoding from the beginning, unless it is running or waiting to try again. */
  fun start() {
    wanted = true
    if (player == null && !opening && failures == 0) open()
  }

  /** Forgets earlier failures and starts (the wallpaper became visible again). */
  fun restart() {
    failures = 0
    start()
  }

  private fun open() {
    opening = true
    val id = synchronized(handOver) { ++openId }
    loader.load({
      val p = createPlayer()
      synchronized(handOver) { if (id == openId) opened = p else p.close() }
    }) { result ->
      val p = synchronized(handOver) {
        if (id != openId) return@load
        opened.also { opened = null }
      }
      opening = false
      result.onSuccess { p?.let(::begin) }.onFailure(::onFailed)
    }
  }

  private fun createPlayer(): Player {
    val ex = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      ex.setDataSource(file.path)
      val track = ex.videoTrack()
      if (track < 0) throw IOException("No video in ${file.name}")
      ex.selectTrack(track)
      val format = ex.getTrackFormat(track)
      // A decoder that supports this size (the default one may not, e.g. MediaTek's below 64x64).
      val name = MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(format)
      val c = if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
      codec = c
      c.configure(format, surface, null, 0)
      c.start()
      val w = format.getInteger(MediaFormat.KEY_WIDTH)
      val h = format.getInteger(MediaFormat.KEY_HEIGHT)
      val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
      val turned = rotation == 90 || rotation == 270
      return Player(c, ex, if (turned) h else w, if (turned) w else h, max(0L, ex.sampleTime), frameDuration(format))
    } catch (e: Throwable) {
      codec?.release()
      ex.release()
      throw e
    }
  }

  private fun frameDuration(format: MediaFormat): Long {
    if (!format.containsKey(MediaFormat.KEY_FRAME_RATE)) return 33_333L
    val fps = runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE) } // some files store it as a float
      .getOrElse { format.getFloat(MediaFormat.KEY_FRAME_RATE).roundToInt() }
    return if (fps in 1..240) 1_000_000L / fps else 33_333L
  }

  private fun begin(p: Player) {
    player = p
    width = p.width
    height = p.height
    frameDur = p.frameDur
    maxPts = p.firstPts
    lastPts = -1L
    loopOffset = 0L
    heldIndex = -1
    skew = 0L
    rebase = false
    framesSinceStart = 0
  }

  private fun onFailed(e: Throwable) {
    closePlayer()
    failures++
    val pause = min(MAX_RETRY_MS, FIRST_RETRY_MS shl min(failures - 1, 10))
    retryAtMs = SystemClock.uptimeMillis() + pause
    if (failures < MAX_FAILURES) Log.w(TAG, "Decoder failed for ${file.name} ($failures in a row), next try in $pause ms", e)
    else Log.e(TAG, "Decoder failed for ${file.name} $failures times in a row, waiting until the wallpaper is shown again", e)
  }

  /** The video's clock is about to jump (its speed changed): carry on from the picture showing now. */
  fun clockJumped() {
    rebase = true
  }

  /**
   * Feeds the decoder and shows the frame due at [localUs] (time since this video started).
   * Returns true when a new frame was sent to the texture.
   */
  fun tick(localUs: Long): Boolean {
    val p = player
    if (p == null) {
      if (wanted && !opening && failures in 1 until MAX_FAILURES && SystemClock.uptimeMillis() >= retryAtMs) open()
      return false
    }
    return try {
      feed(p)
      showDue(p.codec, localUs)
    } catch (e: RuntimeException) { // MediaCodec and MediaExtractor report every decoding error this way
      onFailed(e)
      false
    }
  }

  private fun showDue(c: MediaCodec, localUs: Long): Boolean {
    var shown = false
    var now = localUs - skew
    while (true) {
      if (heldIndex < 0) {
        val idx = c.dequeueOutputBuffer(info, 0)
        if (idx < 0) break
        heldIndex = idx
        heldPts = info.presentationTimeUs
      }
      if (rebase) {
        rebase = false
        skew = localUs - heldPts
        now = heldPts
      }
      if (heldPts > now) break
      val lateBy = now - heldPts
      val farBehind = lateBy > 600_000L // e.g. after a pause: jump the clock instead of racing
      if (farBehind) {
        skew += lateBy
        now -= lateBy
      }
      val render = farBehind || lateBy <= 2 * frameDur
      c.releaseOutputBuffer(heldIndex, render)
      heldIndex = -1
      if (render) {
        shown = true
        if (++framesSinceStart == STEADY_FRAMES) failures = 0
      }
    }
    return shown
  }

  private fun feed(p: Player) {
    val ex = p.extractor
    val c = p.codec
    repeat(MAX_INPUTS_PER_TICK) {
      val inIdx = c.dequeueInputBuffer(0)
      if (inIdx < 0) return
      val buf = c.getInputBuffer(inIdx) ?: return
      var size = ex.readSampleData(buf, 0)
      if (size < 0) {
        loopOffset += (maxPts - p.firstPts) + frameDur
        ex.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        size = ex.readSampleData(buf, 0)
        check(size >= 0) { "Nothing left to read after going back to the start" }
      }
      val pts = ex.sampleTime
      if (pts > maxPts) maxPts = pts
      if (lastPts >= 0 && pts > lastPts && loopOffset == 0L) frameDur = min(frameDur, max(4_000L, pts - lastPts))
      lastPts = pts
      c.queueInputBuffer(inIdx, 0, size, pts - p.firstPts + loopOffset, 0)
      ex.advance()
    }
  }

  /**
   * Offline use (export): decodes until the picture for [localUs] is in the texture. The frame-available
   * callback must arrive on another thread. Returns false if the decoder fails or takes too long.
   */
  fun advanceTo(localUs: Long, timeoutMs: Long = 10_000): Boolean {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
      if (player == null) return false
      val released = tick(localUs)
      if (released) {
        val wait = SystemClock.uptimeMillis() + 300
        while (!pendingLatch && SystemClock.uptimeMillis() < wait) Thread.sleep(1)
        latch()
      }
      // Caught up once the next decoded frame belongs to the future.
      if (heldIndex >= 0 && heldPts > localUs - skew) return true
      if (!released) Thread.sleep(1)
    }
    return false
  }

  /** Moves the newest decoded picture into the texture. */
  fun latch(): Boolean {
    if (!pendingLatch) return false
    pendingLatch = false
    surfaceTexture.updateTexImage()
    surfaceTexture.getTransformMatrix(texMatrix)
    frameCounter++
    return true
  }

  private fun closePlayer() {
    synchronized(handOver) {
      openId++
      opened?.close()
      opened = null
    }
    opening = false
    player?.close()
    player = null
    heldIndex = -1
  }

  /** Frees the decoder but keeps the last picture in the texture. */
  fun stop() {
    wanted = false
    closePlayer()
  }

  override fun release() {
    stop()
    surface.release()
    surfaceTexture.release()
    Gl.deleteTexture(texture)
  }

  private companion object {
    const val TAG = "LwmVideo"
    const val FIRST_RETRY_MS = 500L
    const val MAX_RETRY_MS = 15_000L
    const val MAX_FAILURES = 8

    /** This many pictures without trouble and the earlier failures no longer count. */
    const val STEADY_FRAMES = 30
    const val MAX_INPUTS_PER_TICK = 16
  }
}
