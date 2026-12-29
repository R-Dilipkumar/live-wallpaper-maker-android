package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.media.videoTrack
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Plays an MP4 forever with the hardware decoder into an OES texture.
 * Looping is gapless: at the end of the file the extractor jumps back to the start and timestamps keep
 * counting up, so the decoder never has to be flushed.
 * A decoder that fails (Android can take one away for another app) is started again after a pause that grows
 * with every failure in a row; the last picture stays up meanwhile.
 * Everything runs on the drawing thread except opening the decoder, which the [loader] does, and feeding it ([Player]).
 */
internal class VideoSource(
  private val file: File,
  private val glHandler: Handler,
  private val loader: SourceLoader,
  private val onFrameAvailable: () -> Unit,
) : FrameSource {
  private class Picture(val index: Int, val pts: Long)

  /**
   * An opened decoder. It is fed on a thread of its own: some decoders (MediaTek) ask for many pictures at once, and
   * filling them on the drawing thread made the wallpaper stutter several times a second.
   */
  private class Player(
    val codec: MediaCodec, private val extractor: MediaExtractor, private val thread: HandlerThread,
    val width: Int, val height: Int, frameDur: Long,
  ) : MediaCodec.Callback() {
    /** Held while a buffer is filled, which can take milliseconds. The drawing thread takes it only to close. */
    private val feeding = Any()
    private var closed = false
    private val decoded = ConcurrentLinkedQueue<Picture>()
    private val firstPts = max(0L, extractor.sampleTime)
    private var maxPts = firstPts
    private var lastPts = -1L
    private var loopOffset = 0L

    @Volatile var frameDur = frameDur; private set
    @Volatile var error: Exception? = null; private set

    /** The next picture that hasn't been shown. */
    fun next(): Picture? = decoded.peek()

    /** Whether the picture after [next] is due as well, so [next] would never be seen. */
    fun isOutdatedAt(us: Long): Boolean = decoded.iterator().run { hasNext() && next() != null && hasNext() && next().pts <= us }

    fun release(picture: Picture, show: Boolean) {
      decoded.remove(picture)
      codec.releaseOutputBuffer(picture.index, show)
    }

    override fun onInputBufferAvailable(c: MediaCodec, index: Int) = synchronized(feeding) {
      if (closed) return
      try {
        feed(c, index)
      } catch (e: RuntimeException) { // MediaCodec and MediaExtractor report every decoding error this way
        error = e
      }
    }

    override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
      synchronized(first) {
        if (firstWanted) {
          firstWanted = false
          firstSent = true
          return c.releaseOutputBuffer(index, true)
        }
        decoded += Picture(index, info.presentationTimeUs)
      }
    }

    private val first = Any()
    private var firstWanted = false
    @Volatile var firstSent = false; private set

    /** Shows the first picture as soon as there is one, without anybody ticking. */
    fun showFirst() = synchronized(first) {
      val p = next()
      if (p != null) {
        firstSent = true
        release(p, true)
      } else firstWanted = true
    }

    override fun onError(c: MediaCodec, e: MediaCodec.CodecException) {
      error = e
    }

    override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) = Unit

    private fun feed(c: MediaCodec, index: Int) {
      val buf = checkNotNull(c.getInputBuffer(index)) { "The decoder took its buffer back" }
      var size = extractor.readSampleData(buf, 0)
      if (size < 0) {
        loopOffset += (maxPts - firstPts) + frameDur
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        size = extractor.readSampleData(buf, 0)
        check(size >= 0) { "Nothing left to read after going back to the start" }
      }
      val pts = extractor.sampleTime
      if (pts > maxPts) maxPts = pts
      if (lastPts >= 0 && pts > lastPts && loopOffset == 0L) frameDur = min(frameDur, max(4_000L, pts - lastPts))
      lastPts = pts
      c.queueInputBuffer(index, 0, size, pts - firstPts + loopOffset, 0)
      extractor.advance()
    }

    fun close() {
      synchronized(feeding) { closed = true }
      runCatching { codec.stop() } // throws when the decoder is already dead, which is why we may be closing it
      codec.release()
      extractor.release()
      thread.quitSafely()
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
  private var parking = false
  private var parkingTries = 0
  private var shownBefore = 0L
  private var opening = false
  private var retryAtMs = 0L
  private var framesSinceStart = 0

  /** Guards the hand-over of a freshly opened decoder, which [stop] may have made unwanted meanwhile. */
  private val handOver = Any()
  private var opened: Player? = null
  private var openId = 0

  private var skew = 0L
  private var rebase = false

  /** Starts decoding from the beginning, unless it is running or waiting to try again. */
  fun start() {
    wanted = true
    parking = false
    if (player == null && !opening && failures == 0) open()
  }

  /**
   * Hidden for a while (call with OpenGL ready): puts the first picture up, then frees the decoder. Coming back then starts the loop from the
   * picture that is already there, instead of jumping to it from wherever it stopped.
   */
  fun park() {
    if (player == null && !opening) return
    closePlayer()
    // A picture of the old decoder still in the queue would be taken for the first one, or keep Android from announcing it.
    repeat(QUEUED_PICTURES) { surfaceTexture.updateTexImage() }
    pendingLatch = false
    shownBefore = surfaceTexture.timestamp
    parking = true
    parkingTries = 0
    open()
  }

  /** Still on the way to its first picture after [park]. */
  val isParking: Boolean get() = parking

  /** Call when a picture arrived, with OpenGL ready. True once the parked picture is in place. */
  fun finishParking(): Boolean {
    if (!parking || player?.firstSent != true) return false
    pendingLatch = true // Android sometimes says nothing about a picture that did arrive, so look for it
    latch()
    if (surfaceTexture.timestamp == shownBefore) return false
    // Some decoders are still writing the picture they just handed over; closing now would leave the old one in it.
    val p = player
    glHandler.postDelayed({ if (parking && player === p) stop() }, PARKING_SETTLE_MS)
    return true
  }

  /** Looks for the first picture a few times, then opens the decoder once more, then gives up and frees it. */
  private fun watchParking(p: Player, looks: Int) {
    if (!parking || player !== p) return
    onFrameAvailable()
    if (surfaceTexture.timestamp != shownBefore) return
    if (looks < PARKING_LOOKS) return glHandler.postDelayed({ watchParking(p, looks + 1) }, PARKING_LOOK_MS).let {}
    if (++parkingTries >= PARKING_TRIES) {
      Log.w(TAG, "The first picture of ${file.name} never arrived, so the last one stays up")
      return stop()
    }
    closePlayer()
    open()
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
    var thread: HandlerThread? = null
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
      val w = format.getInteger(MediaFormat.KEY_WIDTH)
      val h = format.getInteger(MediaFormat.KEY_HEIGHT)
      val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
      val turned = rotation == 90 || rotation == 270
      val feeder = HandlerThread("lwm-feed", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
      thread = feeder
      val player = Player(c, ex, feeder, if (turned) h else w, if (turned) w else h, frameDuration(format))
      c.setCallback(player, Handler(feeder.looper))
      c.configure(format, surface, null, 0)
      c.start()
      return player
    } catch (e: Throwable) {
      codec?.release()
      ex.release()
      thread?.quitSafely()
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
    skew = 0L
    rebase = true
    framesSinceStart = 0
    if (parking) {
      p.showFirst()
      watchParking(p, 0)
    }
  }

  private fun onFailed(e: Throwable) {
    closePlayer()
    parking = false
    failures++
    val pause = min(MAX_RETRY_MS, FIRST_RETRY_MS shl min(failures - 1, 10))
    retryAtMs = SystemClock.uptimeMillis() + pause
    if (failures < MAX_FAILURES) Log.w(TAG, "Decoder failed for ${file.name} ($failures in a row), next try in $pause ms", e)
    else Log.e(TAG, "Decoder failed for ${file.name} $failures times in a row, waiting until the wallpaper is shown again", e)
  }

  /** The video's clock is about to jump (its speed changed): carry on from the next picture. */
  fun clockJumped() {
    rebase = true
  }

  /**
   * Shows the frame due at [localUs] (time since this video started).
   * Returns true when a new frame was sent to the texture.
   */
  fun tick(localUs: Long): Boolean = tick(localUs, CATCH_UP_MS)

  private fun tick(localUs: Long, catchUpMs: Long): Boolean {
    val p = player
    if (p == null) {
      if (wanted && !opening && failures in 1 until MAX_FAILURES && SystemClock.uptimeMillis() >= retryAtMs) open()
      return false
    }
    return try {
      p.error?.let { throw it }
      showDue(p, localUs, catchUpMs)
    } catch (e: RuntimeException) { // MediaCodec and MediaExtractor report every decoding error this way
      onFailed(e)
      false
    }
  }

  private fun showDue(p: Player, localUs: Long, catchUpMs: Long): Boolean {
    val startedMs = SystemClock.uptimeMillis()
    var shown = false
    var now = localUs - skew
    val frameDur = p.frameDur
    while (true) {
      val picture = p.next() ?: break
      if (rebase) {
        // Half a frame past the picture's time: small wobbles then never land on the border between two pictures.
        rebase = false
        now = picture.pts + frameDur / 2
        skew = localUs - now
      }
      if (picture.pts > now) break
      if (SystemClock.uptimeMillis() - startedMs > catchUpMs) {
        // Racing after the clock would make this frame even later and the next one worse. Let the video slip instead.
        rebase = true
        break
      }
      val lateBy = now - picture.pts
      val farBehind = lateBy > 600_000L // e.g. after a pause: jump the clock instead of racing
      if (farBehind) {
        skew += lateBy
        now -= lateBy
      }
      val render = farBehind || !p.isOutdatedAt(now)
      p.release(picture, render)
      if (render) {
        shown = true
        if (++framesSinceStart == STEADY_FRAMES) failures = 0
      }
    }
    return shown
  }

  /**
   * Offline use (export): decodes until the picture for [localUs] is in the texture. The frame-available
   * callback must arrive on another thread. Returns false if the decoder fails or takes too long.
   */
  fun advanceTo(localUs: Long, timeoutMs: Long = 10_000): Boolean {
    val deadline = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < deadline) {
      if (player == null) return false
      val released = tick(localUs, Long.MAX_VALUE) // an export has all the time it needs, and must stay exact
      if (released) {
        val wait = SystemClock.uptimeMillis() + 300
        while (!pendingLatch && SystemClock.uptimeMillis() < wait) Thread.sleep(1)
        latch()
      }
      // Caught up once the next decoded frame belongs to the future.
      if (player?.next()?.let { it.pts > localUs - skew } == true) return true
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
  }

  /** Frees the decoder but keeps the last picture in the texture. */
  fun stop() {
    wanted = false
    parking = false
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
    const val QUEUED_PICTURES = 4

    const val PARKING_LOOK_MS = 60L
    const val PARKING_LOOKS = 10
    const val PARKING_SETTLE_MS = 150L
    const val PARKING_TRIES = 3
    const val FIRST_RETRY_MS = 500L
    const val MAX_RETRY_MS = 15_000L
    const val MAX_FAILURES = 8

    /** This many pictures without trouble and the earlier failures no longer count. */
    const val STEADY_FRAMES = 30

    /** The most time one frame may spend on overdue pictures. */
    const val CATCH_UP_MS = 8L
  }
}
