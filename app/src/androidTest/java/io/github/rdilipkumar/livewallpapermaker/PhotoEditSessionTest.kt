package io.github.rdilipkumar.livewallpapermaker

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.saveTo
import io.github.rdilipkumar.livewallpapermaker.ui.photo.PeTool
import io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import java.io.File

@RunWith(AndroidJUnit4::class)
class PhotoEditSessionTest {
  private val cache = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "photo-test").apply { deleteRecursively(); mkdirs() }
  private val assets = File(cache, "assets").apply { mkdirs() }
  private val photo = Asset("a", AssetKind.IMAGE, "a.jpg", 200, 300)
  private val project = Project("p", assets = listOf(photo), scenes = listOf(Scene("s", layers = listOf(Layer("l", assetId = "a")))))

  init {
    Bitmap.createBitmap(IntArray(200 * 300) { 0xFF3060C0.toInt() }, 200, 300, Bitmap.Config.ARGB_8888).saveTo(File(assets, "a.jpg"), Bitmap.CompressFormat.JPEG, 95)
  }

  private fun open(p: Project = project) = runBlocking { PhotoEditSession.open(p, "l", assets, cache) }

  private fun PhotoEditSession.stroke(tool: PeTool, x: Float, y: Float, r: Float) {
    beginStroke(tool, x, y, r)
    endStroke()
  }

  @Test
  fun erasingUndoesRedoesAndSavesSeeThrough() {
    val s = open()
    s.softness = 0f
    s.stroke(PeTool.ERASE, 100f, 150f, 30f)
    s.undo()
    assertFalse(s.mainChanged)
    assertFalse(s.canUndo)
    s.redo()
    val (main, parts) = runBlocking { s.build(assets) }
    assertTrue(parts.isEmpty())
    val saved = BitmapFactory.decodeFile(File(assets, main!!.asset.file).path)
    assertEquals(0, saved.getPixel(100, 150) ushr 24)
    assertEquals(255, saved.getPixel(10, 10) ushr 24)

    // Opened again, it starts from the untouched original with the same hole, so the hole can be filled back in.
    val again = open(project.copy(assets = listOf(photo, main.asset), scenes = listOf(Scene("s", layers = listOf(Layer("l", assetId = main.asset.id))))))
    again.restoreAll()
    val (whole, _) = runBlocking { again.build(assets) }
    assertFalse(whole!!.asset.hasAlpha)
  }

  @Test
  fun aPartBecomesItsOwnLayerAndTurnsWithTheCrop() {
    val s = open()
    s.softness = 0f
    s.stroke(PeTool.SEL_BRUSH, 100f, 150f, 40f)
    assertTrue(runBlocking { s.newLayerFromSelection("Part", takeOut = true) })
    s.turn(clockwise = true)
    val (main, parts) = runBlocking { s.build(assets) }
    assertEquals(300 to 200, main!!.asset.width to main.asset.height)
    val part = parts.single().second
    assertTrue(part.asset.hasAlpha)
    assertEquals(255, part.bitmap.getPixel(150, 100) ushr 24)
    assertEquals(0, part.bitmap.getPixel(5, 5) ushr 24)
  }
}
