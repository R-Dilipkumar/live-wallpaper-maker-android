package io.github.rdilipkumar.livewallpapermaker.engine.creator

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRhythmTest {
  private val step = 33_333L
  private fun rhythm(changes: List<Float>) = FrameRhythm.of(LongArray(changes.size) { it * step }, changes.toFloatArray(), changes.size * step)

  @Test
  fun everyFifthFrameRepeatedIsEvenedOut() {
    val r = rhythm(List(60) { i -> if (i == 0) 0f else if (i % 5 == 4) 0.1f else 4f + i % 3 })
    val kept = r.showAtUs.filter { it >= 0 }
    assertEquals(48, kept.size)
    val gaps = kept.zipWithNext { a, b -> b - a }
    assertTrue("gaps ${gaps.min()}..${gaps.max()}", gaps.max() - gaps.min() <= 1)
    assertEquals(41_666f, gaps.average().toFloat(), 2f)
  }

  @Test
  fun eachShotKeepsItsOwnPlace() {
    val changes = List(60) { i -> if (i == 0) 0f else if (i == 30) 60f else if (i % 5 == 4) 0.1f else 5f }
    val r = rhythm(changes)
    assertTrue(r.startsShot[30])
    assertEquals(1, r.startsShot.count { it })
    assertEquals("the new shot starts exactly when it did", 30 * step, r.showAtUs[30])
    assertTrue(r.showAtUs.toList().subList(0, 30).max() < 30 * step)
  }

  @Test
  fun aPictureHeldOnPurposeAndAStillClipAreLeftAlone() {
    val held = rhythm(List(60) { i -> if (i in 20..32) 0.05f else 5f })
    assertFalse(held.showAtUs.any { it < 0 })
    val still = rhythm(List(60) { 0.1f })
    assertArrayEquals(LongArray(60) { it * step }, still.showAtUs)
  }

  @Test
  fun fastMovementIsNotTakenForACut() {
    assertEquals(0, rhythm(List(40) { i -> 14f + (i % 4) * 3 }).startsShot.count { it })
  }
}
