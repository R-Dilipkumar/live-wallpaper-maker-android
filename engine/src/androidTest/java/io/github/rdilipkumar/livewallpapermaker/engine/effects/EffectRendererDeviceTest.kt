package io.github.rdilipkumar.livewallpapermaker.engine.effects

import io.github.rdilipkumar.livewallpapermaker.engine.TestFiles
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.opengl.GLES30
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs
import kotlin.math.max

@RunWith(AndroidJUnit4::class)
class EffectRendererDeviceTest {
  private val context = InstrumentationRegistry.getInstrumentation().targetContext
  private val effects = EffectLibrary.load(context.assets)
  private val w = 180
  private val h = 384

  private fun photo(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
    Canvas(b).apply {
      drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w * 1f, h * 1f, intArrayOf(0xFF203060.toInt(), 0xFFE09060.toInt(), 0xFF204030.toInt()), null, Shader.TileMode.CLAMP) })
      val stripe = Paint().apply { color = 0xFF101820.toInt() }
      for (i in 0 until 12) drawRect(w * i / 12f, 0f, w * (i + 0.4f) / 12f, h * 1f, stripe)
    }
  }

  private fun biggestDifference(a: Bitmap, b: Bitmap): Int {
    val x = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
    val y = IntArray(x.size).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    return x.indices.maxOf { i -> max(abs((x[i] shr 16 and 255) - (y[i] shr 16 and 255)), max(abs((x[i] shr 8 and 255) - (y[i] shr 8 and 255)), abs((x[i] and 255) - (y[i] and 255)))) }
  }

  @Test
  fun everyEffectDrawsAndLoops() {
    val egl = EglCore()
    val surface = egl.createPbuffer(w, h)
    egl.makeCurrent(surface)
    val broken = ArrayList<String>()
    val r = EffectRenderer(context.assets, effects) { broken += it.id }
    val picture = EffectPicture(photo(w, h), null)
    fun shot(arrows: List<EffectArrow>, t: Float) = r.draw(picture, arrows, t, w, h).let { Gl.readPixels(w, h) }
    val still = shot(emptyList(), 0f)
    for (e in effects) {
      val a = listOf(e.newArrow(listOf(Pt(0.3f, 1.6f), Pt(0.6f, 0.7f)), 12f), e.newArrow(listOf(Pt(0.8f, 1.5f), Pt(0.7f, 1.0f), Pt(0.5f, 0.6f)), 40f))
      assertTrue("${e.id} changes nothing", biggestDifference(still, shot(a, 0.3f)) > 12)
      // t = 1 is drawn as "just before", because the app itself never asks for more than 239/240.
      assertTrue("${e.id} jumps at the seam", biggestDifference(shot(a, 0f), shot(a, 0.99999f)) <= 12)
      assertEquals("${e.id} left a GL error", GLES30.GL_NO_ERROR, GLES30.glGetError())
    }
    assertEquals(emptyList<String>(), broken)
    assertEquals("the photo must stay as it was", 0, biggestDifference(still, picture.photo).coerceAtMost(2) / 3)
    r.release()
    egl.releaseSurface(surface)
    egl.release()
  }

  @Test
  fun clothArrowsKeepTheirOwnSettingsAndStillLoop() {
    val egl = EglCore()
    val surface = egl.createPbuffer(w, h)
    egl.makeCurrent(surface)
    val r = EffectRenderer(context.assets, effects)
    val picture = EffectPicture(photo(w, h), null)
    fun shot(arrows: List<EffectArrow>, t: Float) = r.draw(picture, arrows, t, w, h).let { Gl.readPixels(w, h) }
    val cloth = effects.first { it.id == "wave" }
    val speed = cloth.dials.indexOfFirst { it.name == "Speed" }
    fun arrow(y: Float) = cloth.newArrow(listOf(Pt(0.3f, y), Pt(0.7f, y)), 5f)
    val slow = arrow(0.4f)
    val far = arrow(1.8f)
    val fast = far.copy(dials = far.dials.toMutableList().also { it[speed] = 5f })
    val same = shot(listOf(slow, far), 0.3f)
    val mixed = shot(listOf(slow, fast), 0.3f)
    val half = h / 2
    fun part(b: Bitmap, top: Boolean) = Bitmap.createBitmap(b, 0, if (top) 0 else half, w, half)
    assertTrue("the changed arrow must change", biggestDifference(part(same, false), part(mixed, false)) > 12)
    assertTrue("the other arrow must not", biggestDifference(part(same, true), part(mixed, true)) <= 1)
    val near = listOf(slow, arrow(0.6f).copy(dials = fast.dials))
    assertTrue("neighbours with other speeds jump at the seam", biggestDifference(shot(near, 0f), shot(near, 0.99999f)) <= 12)
    r.release()
    egl.releaseSurface(surface)
    egl.release()
  }

  @Test
  fun aWaveBendsLightningOnlyWhenAsked() {
    val egl = EglCore()
    val surface = egl.createPbuffer(w, h)
    egl.makeCurrent(surface)
    val r = EffectRenderer(context.assets, effects)
    // On one plain colour a wave without shading shows nothing, so every change comes from the lightning.
    val plain = EffectPicture(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF303848.toInt()) }, null)
    fun shot(vararg a: EffectArrow, t: Float = 0.3f) = r.draw(plain, a.toList(), t, w, h).let { Gl.readPixels(w, h) }
    val bolt = effects.first { it.id == "lightning" }.newArrow(listOf(Pt(0.2f, 0.4f), Pt(0.8f, 1.6f)), 4f)
    val cloth = effects.first { it.id == "wave" }
    val wave = cloth.newArrow(listOf(Pt(0.25f, 0.9f), Pt(0.75f, 1.1f)), 5f).let { a -> a.copy(dials = a.dials.toMutableList().also { it[cloth.dials.indexOfFirst { d -> d.name == "Light and shade" }] = 0f }) }
    val over = wave.copy(shape = wave.shape.copy(over = 1))
    assertTrue("off must leave the lightning alone", biggestDifference(shot(bolt), shot(bolt, wave)) <= 2)
    assertTrue("on must bend it", biggestDifference(shot(bolt), shot(bolt, over)) > 25)
    assertTrue("and still loop", biggestDifference(shot(bolt, over, t = 0f), shot(bolt, over, t = 0.99999f)) <= 12)
    r.release()
    egl.releaseSurface(surface)
    egl.release()
  }

  @Test
  fun nothingChangesWhereTheEraserWent() {
    val egl = EglCore()
    val surface = egl.createPbuffer(w, h)
    egl.makeCurrent(surface)
    val r = EffectRenderer(context.assets, effects)
    val photo = photo(w, h)
    val maps = EffectMaps.of(emptyList(), listOf(EraserStroke(listOf(Pt(0.5f, 0.9f), Pt(0.5f, 1.2f)), 0.12f, soft = 0f)), EraserPhoto.of(photo))
    fun shot(p: EffectPicture, arrows: List<EffectArrow>) = r.draw(p, arrows, 0.3f, w, h).let { Gl.readPixels(w, h) }
    fun middle(b: Bitmap) = Bitmap.createBitmap(b, w * 42 / 100, (0.95f * w).toInt(), w * 16 / 100, (0.2f * w).toInt())
    val still = shot(EffectPicture(photo, null), emptyList())
    for (e in effects) {
      val a = listOf(e.newArrow(listOf(Pt(0.15f, 1.35f), Pt(0.85f, 0.75f)), 12f))
      val rubbed = shot(EffectPicture(photo, null, maps), a)
      assertTrue("${e.id} still changes the erased part", biggestDifference(middle(still), middle(rubbed)) <= 1)
      assertTrue("${e.id} is gone everywhere", biggestDifference(still, rubbed) > 12)
    }
    r.release()
    egl.releaseSurface(surface)
    egl.release()
  }

  @Test
  fun aBrushedEffectStaysInsideAndLoops() {
    val egl = EglCore()
    val surface = egl.createPbuffer(w, h)
    egl.makeCurrent(surface)
    val r = EffectRenderer(context.assets, effects)
    val photo = photo(w, h)
    val area = BrushedArea("a", listOf(EraserStroke(listOf(Pt(0.35f, 1.0f), Pt(0.65f, 1.0f), Pt(0.65f, 1.3f), Pt(0.35f, 1.3f)), 0.13f)))
    val far = { b: Bitmap -> Bitmap.createBitmap(b, 0, 0, w, (0.8f * w).toInt()) }
    val still = r.draw(EffectPicture(photo, null), emptyList(), 0f, w, h).let { Gl.readPixels(w, h) }
    for (e in effects.filter { !it.usesOutline }) {
      val a = listOf(e.newArrow(listOf(Pt(0.5f, 1.25f), Pt(0.5f + 0.15f * kotlin.math.cos(Math.toRadians(e.dir.toDouble())).toFloat(), 1.25f + 0.15f * kotlin.math.sin(Math.toRadians(e.dir.toDouble())).toFloat())), 12f).copy(area = area))
      val p = EffectPicture(photo, null, EffectMaps.of(a, emptyList(), EraserPhoto.of(photo)), MotionPlan(mapOf("*" to Motion(speed = 2f, pulse = 0.5f))))
      fun shot(t: Float) = r.draw(p, a, t, w, h).let { Gl.readPixels(w, h) }
      assertTrue("${e.id} does nothing in a brushed area", maxOf(biggestDifference(still, shot(0.02f)), biggestDifference(still, shot(0.3f))) > 12)
      assertTrue("${e.id} leaves the brushed area", biggestDifference(far(still), far(shot(0.3f))) <= 1)
      assertTrue("${e.id} jumps at the seam", biggestDifference(shot(0f), shot(0.99999f)) <= 12)
    }
    r.release()
    egl.releaseSurface(surface)
    egl.release()
  }

  @Test
  fun aLoopIsExactlyFourSeconds() {
    val out = File(context.cacheDir, "effect-loop.mp4")
    val flame = effects.first { it.id == "flame" }
    val made = EffectLoopMaker.make(context.assets, effects, EffectPicture(photo(320, 640), null), listOf(flame.newArrow(listOf(Pt(0.5f, 1.7f), Pt(0.5f, 0.8f)), 3f)), out)
    val m = MediaMetadataRetriever()
    m.setDataSource(out.path)
    assertEquals(240, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)!!.toInt())
    assertTrue(abs(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() - 4000) < 40)
    assertEquals(made.width, m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt())
    m.release()
    out.delete()
  }

  /** Encoders start soft and sharpen later: the loop then jumps back to soft every time it starts again. */
  @Test
  fun aSavedLoopIsAsSharpAtItsStartAsAtItsEnd() {
    val rnd = java.util.Random(4)
    val dots = IntArray(720 * 1280) { val v = 90 + rnd.nextInt(80); android.graphics.Color.rgb(v, v, v) }
    val photo = Bitmap.createBitmap(dots, 720, 1280, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, false)
    val out = File(context.cacheDir, "sharp-loop.mp4")
    val flame = effects.first { it.id == "flame" }
    EffectLoopMaker.make(context.assets, effects, EffectPicture(photo, null), listOf(flame.newArrow(listOf(Pt(0.5f, 0.5f), Pt(0.5f, 0.25f)), 3f)), out)
    fun corner(us: Long) = TestFiles.frameAt(out, us).let { Bitmap.createBitmap(it, 0, it.height - 200, 200, 200) }
    val end = corner(3_983_000)
    val seam = averageDifference(end, corner(0))
    val usual = averageDifference(end, corner(3_000_000))
    assertTrue("the still corner changes by $seam at the seam, $usual otherwise", seam < usual + 1.0)
  }

  private fun averageDifference(a: Bitmap, b: Bitmap): Double {
    var sum = 0L
    for (y in 0 until a.height) for (x in 0 until a.width) sum += abs(android.graphics.Color.green(a.getPixel(x, y)) - android.graphics.Color.green(b.getPixel(x, y)))
    return sum.toDouble() / (a.width * a.height)
  }
}
