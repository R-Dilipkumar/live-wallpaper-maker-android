package io.github.rdilipkumar.livewallpapermaker.engine.model

import io.github.rdilipkumar.livewallpapermaker.engine.model.CropFrame.Handle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CropFrameTest {
  private val middle = Crop(0.2f, 0.2f, 0.8f, 0.8f)

  @Test
  fun eachHandleMovesOnlyItsOwnSides() {
    assertEquals(Crop(0.3f, 0.2f, 0.8f, 0.8f), CropFrame.drag(middle, Handle.LEFT, 0.1f, 0.5f))
    assertEquals(0.9f, CropFrame.drag(middle, Handle.BOTTOM, 0.5f, 0.1f).bottom, 1e-4f)
    val moved = CropFrame.drag(middle, Handle.MOVE, 0.9f, -0.9f)
    assertEquals(1f, moved.right, 1e-4f)
    assertEquals(0f, moved.top, 1e-4f)
    assertEquals(0.6f, moved.width, 1e-4f)
  }

  @Test
  fun anyDragStaysInsideThePictureAndKeepsTheShape() {
    val rnd = Random(4)
    repeat(2000) {
      val shape = if (it % 2 == 0) null else 0.3f + rnd.nextFloat() * 2f
      var c = if (shape == null) middle else CropFrame.centred(shape)
      repeat(4) { c = CropFrame.drag(c, Handle.entries.random(rnd), rnd.nextFloat() * 2 - 1, rnd.nextFloat() * 2 - 1, shape) }
      assertTrue("$c", c.left >= -1e-4f && c.top >= -1e-4f && c.right <= 1.0001f && c.bottom <= 1.0001f && c.right > c.left && c.bottom > c.top)
    }
    for (h in Handle.entries.filter { it.isCorner }) {
      val c = CropFrame.drag(CropFrame.centred(0.5f), h, 0.2f, -0.3f, 0.5f)
      assertEquals("$h", 0.5f, (c.right - c.left) / (c.bottom - c.top), 1e-3f)
    }
  }

  @Test
  fun croppingChangesTheShapeThatIsFitted() {
    // A wide 200 x 100 clip, cropped to its left half, is square.
    val l = Layer("l", fit = Fit.CONTAIN, crop = Crop(right = 0.5f))
    val pose = Geometry.pose(l, 200f, 100f, 100f, 300f, MotionInput())
    assertEquals(100f to 100f, pose.width to pose.height)
    val squashed = Geometry.pose(l.copy(transform = Transform(stretchX = 0.5f, stretchY = 2f)), 200f, 100f, 100f, 300f, MotionInput())
    assertEquals(50f to 200f, squashed.width to squashed.height)
  }

  @Test
  fun projectsFromBeforeCroppingLoadUncropped() {
    val old = """{"id":"p","formatVersion":1,"assets":[{"id":"a","kind":"VIDEO","file":"a.mp4","width":1,"height":1,"prep":{"loop":"PING_PONG","smoothGif":true}}],"scenes":[{"id":"s","layers":[{"id":"l","transform":{"x":0.1}}]}]}"""
    val p = ProjectJson.decode(old)
    assertTrue(p.scenes[0].layers[0].crop.isWhole)
    assertEquals(1f, p.scenes[0].layers[0].transform.stretchX)
    assertTrue(p.assets[0].prep!!.smooth)
  }
}
