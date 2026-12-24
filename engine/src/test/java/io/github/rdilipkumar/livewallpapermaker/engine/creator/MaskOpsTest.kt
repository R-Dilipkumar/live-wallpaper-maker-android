package io.github.rdilipkumar.livewallpapermaker.engine.creator

import io.github.rdilipkumar.livewallpapermaker.engine.creator.MaskOps.v
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Effects
import io.github.rdilipkumar.livewallpapermaker.engine.model.PhotoEdit
import io.github.rdilipkumar.livewallpapermaker.engine.model.ProjectJson
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskFile
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.MaskRect
import io.github.rdilipkumar.livewallpapermaker.engine.pixels.Masks
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class MaskOpsTest {
  private val black = 0xFF000000.toInt()
  private val red = 0xFFE02020.toInt()
  private val blue = 0xFF2040E0.toInt()

  /** 60 x 40: black background, a red disc on the left, a blue square on the right. */
  private fun scene(): IntArray = IntArray(60 * 40) { i ->
    val x = i % 60; val y = i / 60
    when {
      (x - 15) * (x - 15) + (y - 20) * (y - 20) <= 100 -> red
      x in 38..52 && y in 12..28 -> blue
      else -> black
    }
  }

  @Test
  fun brushPaintsAndErasesWithoutBuildingUp() {
    val m = ByteArray(100 * 100)
    val changed = MaskRect()
    MaskOps.dab(m, 100, 100, 50f, 50f, 10f, 1f, add = true, changed = changed)
    assertEquals(255, v(m, 50 * 100 + 50))
    assertEquals(0, v(m, 50 * 100 + 65))
    assertTrue(changed.l in 39..41 && changed.r in 60..62)
    MaskOps.dab(m, 100, 100, 50f, 50f, 10f, 1f, add = true)
    assertEquals(255, v(m, 50 * 100 + 50))
    // Soft brush: centre full, edge partial.
    val soft = ByteArray(100 * 100)
    MaskOps.dab(soft, 100, 100, 50f, 50f, 10f, 0f, add = true)
    assertTrue(v(soft, 50 * 100 + 50) > 240)
    assertTrue(v(soft, 50 * 100 + 57) in 1..200)
    // A line covers the space between its ends.
    MaskOps.line(m, 100, 100, 10f, 10f, 90f, 10f, 3f, 1f, add = true)
    assertEquals(255, v(m, 10 * 100 + 50))
    MaskOps.line(m, 100, 100, 10f, 10f, 90f, 10f, 3f, 1f, add = false)
    assertEquals(0, v(m, 10 * 100 + 50))
  }

  @Test
  fun lassoFillsTheInside() {
    val m = ByteArray(50 * 50)
    MaskOps.polygon(m, 50, 50, floatArrayOf(10f, 10f, 40f, 10f, 40f, 40f, 10f, 40f), add = true)
    assertEquals(255, v(m, 25 * 50 + 25))
    assertEquals(0, v(m, 5 * 50 + 5))
    // A triangle: its slanted edge is partly covered.
    val t = ByteArray(50 * 50)
    MaskOps.polygon(t, 50, 50, floatArrayOf(0f, 0f, 50f, 0f, 0f, 50f), add = true)
    assertEquals(255, v(t, 10 * 50 + 10))
    assertEquals(0, v(t, 40 * 50 + 40))
    MaskOps.polygon(t, 50, 50, floatArrayOf(0f, 0f, 20f, 0f, 20f, 20f, 0f, 20f), add = false)
    assertEquals(0, v(t, 10 * 50 + 10))
  }

  @Test
  fun magicWandPicksTheTappedColour() {
    val px = scene()
    val disc = MaskOps.wand(px, 60, 40, 15, 20, 0.1f, connected = true)
    assertEquals(255, v(disc, 20 * 60 + 15))
    assertEquals(0, v(disc, 20 * 60 + 45)) // blue square
    assertEquals(0, v(disc, 2 * 60 + 2)) // background
    // Black background, connected: everything black but not the shapes.
    val bg = MaskOps.wand(px, 60, 40, 0, 0, 0.1f, connected = true)
    assertEquals(255, v(bg, 39 * 60 + 59))
    assertEquals(0, v(bg, 20 * 60 + 15))
    // Not connected: a black pixel inside a closed red ring is still found.
    val ring = IntArray(30 * 30) { i -> val x = i % 30; val y = i / 30; if (x in 5..24 && y in 5..24 && !(x in 10..19 && y in 10..19)) red else black }
    assertEquals(0, v(MaskOps.wand(ring, 30, 30, 0, 0, 0.1f, connected = true), 15 * 30 + 15))
    assertEquals(255, v(MaskOps.wand(ring, 30, 30, 0, 0, 0.1f, connected = false), 15 * 30 + 15))
  }

  @Test
  fun growShrinkAndBlur() {
    val m = ByteArray(80 * 80)
    MaskOps.polygon(m, 80, 80, floatArrayOf(30f, 30f, 50f, 30f, 50f, 50f, 30f, 50f), add = true)
    val grown = MaskOps.growShrink(m, 80, 80, 5f)
    assertEquals(255, v(grown, 40 * 80 + 53)) // 3 px outside the old edge
    assertEquals(0, v(grown, 40 * 80 + 58))
    val shrunk = MaskOps.growShrink(m, 80, 80, -5f)
    assertEquals(0, v(shrunk, 40 * 80 + 32))
    assertEquals(255, v(shrunk, 40 * 80 + 40))
    val soft = MaskOps.blur(m, 80, 80, 4f)
    assertTrue(v(soft, 40 * 80 + 50) in 60..200) // edge is now in between
    assertEquals(255, v(soft, 40 * 80 + 40))
    // Distance transform is exact on a single point.
    val d = MaskOps.distance(20, 20) { it == 10 * 20 + 10 }
    assertEquals(25f, d[13 * 20 + 14], 0.01f)
  }

  @Test
  fun smoothingKeepsTheShapeButNotTheSteps() {
    val m = ByteArray(60 * 60)
    for (y in 0 until 60) for (x in 0 until 60) if (x + (y / 6) * 3 < 40) m[y * 60 + x] = 255.toByte()
    val s = MaskOps.smooth(m, 60, 60)
    assertEquals(255, v(s, 30 * 60 + 5))
    assertEquals(0, v(s, 30 * 60 + 55))
  }

  @Test
  fun snapFollowsAColourEdge() {
    // Image: dark left half, bright right half. Mask edge is 4 px too far right; snapping pulls it to the real edge.
    val w = 80; val h = 40
    val px = IntArray(w * h) { i -> if (i % w < 40) 0xFF101010.toInt() else 0xFFF0F0F0.toInt() }
    val m = ByteArray(w * h) { i -> if (i % w < 44) 255.toByte() else 0 }
    val snapped = MaskOps.snapToPicture(px, m, w, h, radiusPx = 6f)
    assertTrue("inside stays", v(snapped, 20 * w + 30) > 200)
    assertTrue("wrong part of the edge drops", v(snapped, 20 * w + 42) < v(m, 20 * w + 42))
  }

  @Test
  fun cleanEdgeColoursRemovesTheHalo() {
    val w = 30; val h = 10
    val px = IntArray(w * h) { i -> if (i % w < 15) red else black }
    val m = ByteArray(w * h) { i -> when { i % w < 14 -> 255.toByte(); i % w < 17 -> 128.toByte(); else -> 0 } }
    MaskOps.cleanEdgeColours(px, m, w, h)
    assertEquals(red and 0xFFFFFF, px[5 * w + 15] and 0xFFFFFF) // was red already
    assertEquals(red and 0xFFFFFF, px[5 * w + 16] and 0xFFFFFF) // was black halo
    assertEquals(black, px[5 * w + 25]) // fully see-through: untouched
  }

  @Test
  fun fillHoleUsesTheSurroundings() {
    val w = 60; val h = 40
    val px = IntArray(w * h) { blue }
    val hole = ByteArray(w * h)
    for (y in 15..25) for (x in 25..35) { px[y * w + x] = red; hole[y * w + x] = 255.toByte() }
    MaskOps.fillHole(px, w, h, hole)
    val c = px[20 * w + 30]
    assertTrue("filled with blue, not red: ${Integer.toHexString(c)}", (c and 0xFF) > 180 && ((c shr 16) and 0xFF) < 80)
    assertEquals(blue, px[2 * w + 2])
    val f = IntArray(4) { black }
    MaskOps.fillColor(f, byteArrayOf(0, 255.toByte(), 128.toByte(), 0), red)
    assertEquals(black, f[0])
    assertEquals(red, f[1])
  }

  @Test
  fun composeTurnsMirrorsAndCrops() {
    // 3 x 2: values 1..6 (opaque).
    val px = IntArray(6) { 0xFF000000.toInt() or (it + 1) }
    val (r, rw, rh) = MaskOps.rotateInts(px, 3, 2, 1, false)
    assertEquals(2, rw); assertEquals(3, rh)
    // Turned right: top row is the old left column, bottom to top.
    assertEquals(listOf(4, 1, 5, 2, 6, 3), r.map { it and 0xFF })
    val (f, _, _) = MaskOps.rotateInts(px, 3, 2, 0, true)
    assertEquals(listOf(3, 2, 1, 6, 5, 4), f.map { it and 0xFF })
    val mask = byteArrayOf(255.toByte(), 0, 255.toByte(), 255.toByte(), 255.toByte(), 255.toByte())
    val (c, cw, ch) = MaskOps.compose(px, mask, 3, 2, 0, false, 0f, 0f, 2f / 3f, 1f)
    assertEquals(2, cw); assertEquals(2, ch)
    assertEquals(listOf(1, 2, 4, 5), c.map { it and 0xFF })
    assertEquals(0, c[1] ushr 24) // masked pixel is see-through
    assertEquals(255, c[0] ushr 24)
  }

  @Test
  fun maskFilesRoundTrip() {
    val f = File.createTempFile("mask", ".bin")
    try {
      val m = ByteArray(300 * 200) { (it * 7).toByte() }
      MaskFile.write(f, 300, 200, m)
      val (w, h, back) = MaskFile.read(f)
      assertEquals(300, w); assertEquals(200, h)
      assertArrayEquals(m, back)
      assertTrue(f.length() < m.size)
    } finally {
      f.delete()
    }
  }

  @Test
  fun combineAndBounds() {
    val a = byteArrayOf(0, 100, 255.toByte(), 50)
    val b = byteArrayOf(200.toByte(), 50, 0, 50)
    val u = a.copyOf(); MaskOps.union(u, b)
    assertEquals(listOf(200, 100, 255, 50), u.map { it.toInt() and 0xFF })
    val s = a.copyOf(); MaskOps.subtract(s, b)
    assertEquals(listOf(0, 100, 255, 50), s.map { it.toInt() and 0xFF })
    val i = a.copyOf(); MaskOps.intersect(i, b)
    assertEquals(listOf(0, 50, 0, 50), i.map { it.toInt() and 0xFF })
    assertTrue(MaskOps.isEmpty(ByteArray(10)))
    assertFalse(MaskOps.isEmpty(a))
    val box = Masks.bounds(ByteArray(100).also { it[3 * 10 + 4] = 255.toByte(); it[6 * 10 + 7] = 255.toByte() }, 10, 10)
    assertNotNull(box)
    assertEquals(listOf(4, 3, 8, 7), listOf(box!!.l, box.t, box.r, box.b))
    assertNull(Masks.bounds(ByteArray(100), 10, 10))
  }

  @Test
  fun oldProjectsLoadWithTheNewFields() {
    // A 1.1 asset and effects without the new fields still load, with neutral defaults.
    val a = ProjectJson.json.decodeFromString(Asset.serializer(), """{"id":"a","kind":"IMAGE","file":"a.jpg","width":4,"height":3}""")
    assertNull(a.edit)
    val e = ProjectJson.json.decodeFromString(Effects.serializer(), """{"blur":0.2}""")
    assertEquals(0f, e.outline)
    assertEquals(0f, e.shadow)
    val edited = a.copy(edit = PhotoEdit("src", maskFile = "a.mask", rotation = 90, cropRight = 0.5f))
    val back = ProjectJson.json.decodeFromString(Asset.serializer(), ProjectJson.json.encodeToString(Asset.serializer(), edited))
    assertEquals(edited, back)
    assertEquals(listOf("a.mask"), back.edit!!.files)
    assertTrue(abs(back.edit!!.cropRight - 0.5f) < 1e-6f)
    assertEquals(AssetKind.IMAGE, back.kind)
  }
}
