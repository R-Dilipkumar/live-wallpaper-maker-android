package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.os.Handler
import android.os.HandlerThread
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rdilipkumar.livewallpapermaker.engine.TestFiles
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Pose
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class VideoParkingDeviceTest {
  private val thread = HandlerThread("gl").apply { start() }
  private val handler = Handler(thread.looper)
  private fun <T> onGl(block: () -> T): T = FutureTask(Callable(block)).also { handler.post(it) }.get(10, TimeUnit.SECONDS)

  /** After a long time hidden the loop's first picture waits on screen, so coming back starts from what is shown. */
  @Test
  fun aHiddenVideoWaitsOnItsFirstPicture() {
    val file = TestFiles.asset("fps60_7s.mp4", TestFiles.dir("parking"))
    lateinit var egl: EglCore
    lateinit var video: VideoSource
    lateinit var painter: Painter
    var hidden = false
    val loader = BackgroundLoader(handler) { it() }
    onGl {
      egl = EglCore()
      egl.makeCurrent(egl.createPbuffer(1, 1))
      painter = Painter()
      video = VideoSource(file, handler, loader) { if (hidden) video.finishParking() }
      video.start()
    }
    fun picture() = onGl {
      val f = Fbo(160, 288)
      painter.use(Target(f, 160, 288))
      painter.clear(0xFF000000.toInt())
      painter.drawTexture(video.texture, true, video.texMatrix, Pose(80f, 144f, 160f, 288f, 0f, 1f), null, 0f, BlendMode.NORMAL)
      Gl.readPixels(160, 288)
    }
    fun waitUntil(what: String, ms: Long = 8000, ok: () -> Boolean) {
      val end = System.currentTimeMillis() + ms
      while (!onGl(ok)) {
        assertTrue("waited in vain until $what", System.currentTimeMillis() < end)
        Thread.sleep(8)
      }
    }
    waitUntil("it plays") { video.running }
    waitUntil("the first picture") { video.tick(0); video.latch() }
    val first = picture()
    val from = System.nanoTime()
    waitUntil("two seconds went by") { video.tick((System.nanoTime() - from) / 1000); video.latch(); System.nanoTime() - from > 2_000_000_000L }
    val moved = TestFiles.diff(first, picture())
    // About once in 20 times the emulator's decoder hands over the right picture with old content in it, so try again then.
    var waiting = Double.MAX_VALUE
    for (attempt in 1..3) {
      if (attempt > 1) onGl { hidden = false; video.restart() }
      if (attempt > 1) waitUntil("it plays again") { video.running }
      onGl { hidden = true; video.park() }
      waitUntil("the decoder is free again") { !video.running && !video.isParking }
      waiting = TestFiles.diff(first, picture())
      if (waiting < 1.0) break
    }
    assertTrue("it moved by $moved and still differs by $waiting", waiting < 1.0 && moved > 2 * waiting + 1)
    onGl { hidden = false; assertFalse(video.running); video.restart() }
    val back = System.nanoTime()
    waitUntil("it moves again") { video.tick((System.nanoTime() - back) / 1000); video.latch() }
    val ms = (System.nanoTime() - back) / 1_000_000
    android.util.Log.i("LwmParking", "moving again after $ms ms")
    assertTrue("the first new picture is a jump", TestFiles.diff(first, picture()) < moved / 2)
    onGl { video.release(); painter.release(); egl.release() }
    thread.quitSafely()
  }
}
