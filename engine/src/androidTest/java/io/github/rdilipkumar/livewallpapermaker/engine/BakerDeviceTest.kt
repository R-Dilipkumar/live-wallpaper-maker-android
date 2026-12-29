package io.github.rdilipkumar.livewallpapermaker.engine

import android.graphics.Bitmap
import android.media.MediaExtractor
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rdilipkumar.livewallpapermaker.engine.creator.BakeOptions
import io.github.rdilipkumar.livewallpapermaker.engine.creator.LoopBaker
import io.github.rdilipkumar.livewallpapermaker.engine.creator.MotionFrames
import io.github.rdilipkumar.livewallpapermaker.engine.creator.Remuxer
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopStyle
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException

@RunWith(AndroidJUnit4::class)
class BakerDeviceTest {
  private val dir = TestFiles.dir("bake-test")
  private val cache = TestFiles.dir("bake-cache")

  private fun bake(name: String, options: BakeOptions, gif: Boolean = false, out: String = "out.mp4"): Pair<File, TestFiles.Mp4Info> {
    val src = TestFiles.asset(name, dir)
    val file = File(dir, out)
    var lastProgress = 0f
    val res = LoopBaker.bake(src, gif, options, file, cache, onProgress = { lastProgress = it })
    assertEquals(1f, lastProgress)
    val info = TestFiles.inspect(file)
    assertEquals(res.width, info.width)
    assertEquals(res.height, info.height)
    return file to info
  }

  @Test
  fun rotatedPhoneVideoComesOutPortrait() {
    val (_, info) = bake("portrait_rot90.mp4", BakeOptions(loop = LoopStyle.NONE))
    assertTrue("expected portrait, got ${info.width}x${info.height}", info.height > info.width)
    assertEquals(0, info.rotation)
    assertEquals(368, info.width) // 360 rounded to a multiple of 16
    assertEquals(640, info.height)
  }

  @Test
  fun sixtyFpsIsReducedToThirtyWithoutSpeedingUp() {
    // The original code played long clips up to 2x too fast. Duration must match the trim.
    val (_, info) = bake("fps60_7s.mp4", BakeOptions(loop = LoopStyle.NONE, trimStartMs = 1000, trimEndMs = 6000))
    assertTrue("duration ${info.durationMs}", info.durationMs in 4800..5050)
    assertTrue("frames ${info.frames}", info.frames in 145..152)
  }

  @Test
  fun crossfadeLoopIsSeamless() {
    val (cross, ci) = bake("fps60_7s.mp4", BakeOptions(loop = LoopStyle.CROSSFADE, loopWindowMs = 600), out = "cross.mp4")
    val (plain, pi) = bake("fps60_7s.mp4", BakeOptions(loop = LoopStyle.NONE), out = "plain.mp4")
    // The crossfade skips its first window, so it is shorter.
    assertTrue("${ci.durationMs} vs ${pi.durationMs}", ci.durationMs in (pi.durationMs - 700)..(pi.durationMs - 500))
    val step = 33_333L
    val crossSeam = TestFiles.diff(TestFiles.frameAt(cross, ci.durationMs * 1000), TestFiles.frameAt(cross, 0))
    val plainSeam = TestFiles.diff(TestFiles.frameAt(plain, pi.durationMs * 1000), TestFiles.frameAt(plain, 0))
    val normalStep = TestFiles.diff(TestFiles.frameAt(plain, 3_000_000), TestFiles.frameAt(plain, 3_000_000 + step))
    assertTrue("cross seam $crossSeam vs plain seam $plainSeam (normal step $normalStep)", crossSeam < plainSeam * 0.6)
    assertTrue("cross seam $crossSeam vs normal step $normalStep", crossSeam < normalStep * 3 + 4)
  }

  @Test
  fun everyLoopStyleProducesAPlayableFile() {
    for (style in LoopStyle.entries) {
      val (_, info) = bake("portrait_rot90.mp4", BakeOptions(loop = style), out = "style-${style.name}.mp4")
      assertTrue("$style frames ${info.frames}", info.frames > 20)
      // 2 s there and 2 s back, plus half a second of slowing down at each of the two turns.
      if (style == LoopStyle.PING_PONG) assertTrue("ping-pong ${info.durationMs}", info.durationMs in 4700..5100)
    }
  }

  @Test
  fun gifBecomesThirtyFpsVideo() {
    val (_, info) = bake("anim.gif", BakeOptions(loop = LoopStyle.NONE), gif = true)
    assertEquals(160, info.width)
    assertEquals(128, info.height) // 120 rounded to 16
    assertTrue("duration ${info.durationMs}", info.durationMs in 2900..3000)
    assertTrue("frames ${info.frames}", info.frames in 88..91)
    val (_, smooth) = bake("anim.gif", BakeOptions(loop = LoopStyle.CROSSFADE, smooth = true), gif = true, out = "smooth.mp4")
    assertTrue(smooth.frames > 60)
  }

  @Test
  fun transparentGifAndHdrAndTinyClips() {
    bake("transparent.gif", BakeOptions(loop = LoopStyle.NONE), gif = true, out = "t.mp4")
    // 10-bit HDR: either some decoder on this device handles it, or it fails with a readable message.
    try {
      val (_, hdr) = bake("hdr_hlg.mp4", BakeOptions(loop = LoopStyle.NONE), out = "hdr.mp4")
      assertTrue(hdr.frames > 30)
    } catch (e: IOException) {
      assertTrue(e.message!!, e.message!!.contains("can't decode") || e.message!!.contains("stopped working"))
      assertFalse(File(dir, "hdr.mp4").exists())
    }
    // Half a second is too short for a crossfade: it falls back to a plain loop instead of failing.
    val (_, tiny) = bake("tiny.mp4", BakeOptions(loop = LoopStyle.CROSSFADE, loopWindowMs = 2000), out = "tiny-out.mp4")
    assertTrue(tiny.frames in 10..16)
  }

  @Test
  fun brokenFilesFailCleanly() {
    for ((name, gif) in listOf("corrupt.mp4" to false, "fake.gif" to true, "photo.jpg" to false)) {
      val out = File(dir, "broken-$name.mp4")
      try {
        LoopBaker.bake(TestFiles.asset(name, dir), gif, BakeOptions(), out, cache)
        fail("$name should not bake")
      } catch (e: Exception) {
        assertFalse("$name left a partial file", out.exists())
      }
    }
  }

  @Test
  fun cancelStopsAndCleansUp() {
    val out = File(dir, "cancel.mp4")
    var calls = 0
    try {
      LoopBaker.bake(TestFiles.asset("fps60_7s.mp4", dir), false, BakeOptions(), out, cache, isCancelled = { ++calls > 20 })
      fail("should cancel")
    } catch (e: CancellationException) {
      assertFalse(out.exists())
    }
  }

  @Test
  fun remuxKeepsRotationAndTrims() {
    val src = TestFiles.asset("fps60_7s.mp4", dir)
    val out = File(dir, "src-copy.mp4")
    val offset = Remuxer.copyVideo(TestFiles.target, Uri.fromFile(src), 2000, 4000, out)
    assertTrue("offset $offset", offset in 0..2000)
    val info = TestFiles.inspect(out)
    assertTrue("copy ${info.durationMs}", info.durationMs in 2000..4600)
    val rotated = File(dir, "rot-copy.mp4")
    Remuxer.copyVideo(TestFiles.target, Uri.fromFile(TestFiles.asset("portrait_rot90.mp4", dir)), 0, 0, rotated)
    assertEquals(90, TestFiles.inspect(rotated).rotation)
    val probe = Remuxer.probe(TestFiles.target, Uri.fromFile(rotated))
    assertTrue(probe.height > probe.width)
  }

  /** The loop's seam and its turning point must look as calm as any other pair of frames. */
  @Test
  fun forwardAndBackTurnsWithoutAJolt() {
    val (file, info) = bake("portrait_rot90.mp4", BakeOptions(loop = LoopStyle.PING_PONG, loopWindowMs = 600), out = "turn.mp4")
    val step = 1_000_000L / 30
    val seam = TestFiles.diff(TestFiles.frameAt(file, info.durationMs * 1000), TestFiles.frameAt(file, 0))
    // The last frame starts one step before the clip ends, so the turn is half a step later than half of its start.
    val middleUs = (info.durationMs * 1000 + step) / 2
    val turn = TestFiles.diff(TestFiles.frameAt(file, middleUs), TestFiles.frameAt(file, middleUs + step))
    val moving = TestFiles.diff(TestFiles.frameAt(file, middleUs / 2), TestFiles.frameAt(file, middleUs / 2 + step))
    assertTrue("seam $seam, turn $turn, normal movement $moving", seam <= moving + 1.0 && turn <= moving + 1.0)
    // The way back is the way there: the same distance from the turn shows the same picture.
    val there = TestFiles.frameAt(file, middleUs - 800_000)
    val back = TestFiles.frameAt(file, middleUs + 800_000)
    assertTrue("there and back differ by ${TestFiles.diff(there, back)}", TestFiles.diff(there, back) < 6.0)
  }

  @Test
  fun extraFramesKeepTheLengthAndDoubleTheFrames() {
    val (_, plain) = bake("portrait_rot90.mp4", BakeOptions(loop = LoopStyle.NONE), out = "plain.mp4")
    val (smoothFile, smooth) = bake("portrait_rot90.mp4", BakeOptions(loop = LoopStyle.NONE, smooth = true), out = "smoothvid.mp4")
    assertTrue("${plain.frames} -> ${smooth.frames}", smooth.frames > plain.frames * 1.8)
    assertTrue("same length: ${plain.durationMs} and ${smooth.durationMs}", kotlin.math.abs(plain.durationMs - smooth.durationMs) < 60)
    assertEquals("more than one full picture makes detail pulse", 1, fullPictures(smoothFile))
  }

  private fun fullPictures(file: File): Int {
    val ex = MediaExtractor()
    try {
      ex.setDataSource(file.path)
      ex.selectTrack(0)
      var count = 0
      do if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) count++ while (ex.advance())
      return count
    } finally {
      ex.release()
    }
  }

  /** Fine detail moving by half pixels blurs most when two pictures are mixed; new frames must not look softer. */
  @Test
  fun newFramesAreAsSharpAsRealOnes() {
    val w = 480
    val h = 640
    val random = java.util.Random(7)
    val noise = IntArray((w + 40) * h) { 60 + random.nextInt(120) }
    fun soft(x: Int, y: Int) = (noise[y * (w + 40) + x] + noise[y * (w + 40) + x + 1] + noise[minOf(y + 1, h - 1) * (w + 40) + x]) / 3
    fun scene(shift: Int) = IntArray(w * h) { i -> soft(i % w + 20 - shift, i / w).let { v -> (0xFF shl 24) or (v shl 16) or (v shl 8) or v } }
    fun detail(px: IntArray): Double {
      var sum = 0L
      for (y in 40 until h - 40) for (x in 40 until w - 40) sum += kotlin.math.abs((px[y * w + x] and 255) - (px[y * w + x + 1] and 255))
      return sum.toDouble()
    }
    val egl = EglCore()
    val pbuffer = egl.createPbuffer(1, 1)
    egl.makeCurrent(pbuffer)
    val painter = Painter()
    fun upload(px: IntArray) = Fbo(w, h, mipmap = true).also { f ->
      val tex = Gl.uploadBitmap(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
      painter.use(Target(f, w, h))
      painter.copyFull(tex, false, Gl.FLIP_V)
      f.generateMipmaps()
    }
    val motion = MotionFrames(painter, w, h)
    val a = upload(scene(0))
    val b = upload(scene(7))
    val out = Fbo(w, h)
    motion.follow(a, b)
    for (t in listOf(0.1f, 0.3f, 0.5f)) {
      motion.draw(a, b, t, out)
      out.bind()
      val got = IntArray(w * h).also { Gl.readPixels(w, h).getPixels(it, 0, w, 0, 0, w, h) }
      val kept = detail(got) / detail(scene(0))
      assertTrue("at $t the new frame has ${(kept * 100).toInt()}% of the detail", kept in 0.88..1.12)
    }
    motion.release()
    painter.release()
    egl.release()
  }

  /**
   * A textured square moves 40 px between two frames. Halfway, the new frame must show it halfway and sharp, not twice
   * and faint, while a still bar in front of it stays where it is.
   */
  @Test
  fun aNewFrameShowsThingsHalfwayAndLeavesStillPartsAlone() {
    val w = 480
    val h = 640
    fun scene(shift: Int) = IntArray(w * h) { i ->
      val x = i % w
      val y = i / w
      val gx = x - 120 - shift
      val gy = y - 200
      val grey = { v: Int -> (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
      when {
        y in 300..309 && x in 60..420 -> grey(255)
        gx in 0 until 200 && gy in 0 until 200 -> grey(40 + (gx / 14 * 7 + gy / 14 * 11) * 23 % 150)
        else -> grey(20 + (x / 24 * 5 + y / 24 * 3) * 7 % 24)
      }
    }
    val egl = EglCore()
    val pbuffer = egl.createPbuffer(1, 1)
    egl.makeCurrent(pbuffer)
    val painter = Painter()
    fun upload(px: IntArray) = Fbo(w, h, mipmap = true).also { f ->
      val tex = Gl.uploadBitmap(Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888))
      painter.use(Target(f, w, h))
      painter.copyFull(tex, false, Gl.FLIP_V)
      f.generateMipmaps()
    }
    val motion = MotionFrames(painter, w, h)
    val a = upload(scene(0))
    val b = upload(scene(40))
    val out = Fbo(w, h)
    motion.follow(a, b)
    for ((t, shift) in listOf(0.5f to 20, 0.25f to 10)) {
      motion.draw(a, b, t, out)
      out.bind()
      val bmp = Gl.readPixels(w, h)
      val got = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
      val want = scene(shift)
      val both = scene(0).zip(scene(40)) { p, q -> ((p and 255) * (1 - t) + (q and 255) * t).toInt() }
      fun wrong(value: (Int) -> Int) = want.indices.count { kotlin.math.abs(value(it) - (want[it] and 255)) > 25 } * 100f / want.size
      val made = wrong { got[it] and 255 }
      val faded = wrong { both[it] }
      assertTrue("at $t: $made% wrong, fading gives $faded%", made < 3f && made < faded / 3)
    }
    motion.release()
    painter.release()
    egl.release()
  }

  @Test
  fun forwardAndBackNeverJumps() {
    val (file, info) = bake("fps60_7s.mp4", BakeOptions(loop = LoopStyle.PING_PONG, loopWindowMs = 0, trimEndMs = 2000), out = "back.mp4")
    val step = info.durationMs * 1000 / (info.frames - 1)
    fun jump(i: Int) = TestFiles.diff(TestFiles.frameAt(file, i % info.frames * step), TestFiles.frameAt(file, (i + 1) % info.frames * step))
    val usual = (10 until info.frames - 10 step 7).map(::jump).sorted()
    val biggest = usual[usual.size * 9 / 10] * 1.5 + 0.5
    val middle = info.frames / 2
    for (i in listOf(middle - 1, middle, middle + 1, info.frames - 2, info.frames - 1)) {
      assertTrue("picture $i of ${info.frames} jumps by ${jump(i)}, usually at most $biggest", jump(i) <= biggest)
    }
  }
}
