package io.github.rdilipkumar.livewallpapermaker.engine.creator

import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LoopTimelineTest {
  private val second = 1_000_000L

  /** Every moment shown in one loop, there and back. */
  private fun wholeLoop(t: LoopTimeline): List<Long> {
    val there = (0 until t.frames).map { t.at(it).single().sourceUs }
    return there + there.subList(1, there.size - 1).reversed()
  }

  @Test
  fun forwardAndBackShowsNoFrameTwiceAtTheTurns() {
    val t = LoopTimeline(5 * second, 1, LoopStyle.PING_PONG, windowUs = 0)
    assertEquals(listOf(0L, 1L, 2L, 3L, 4L, 3L, 2L, 1L), wholeLoop(t).map { it / second })
    assertEquals(3, t.framesBack)
  }

  @Test
  fun forwardAndBackSlowsDownBeforeEachTurn() {
    val t = LoopTimeline(4 * second, 30, LoopStyle.PING_PONG, windowUs = 600_000)
    val loop = wholeLoop(t)
    assertEquals(0L, loop.first())
    assertEquals("reaches the clip's last frame", (4 * second - t.stepUs).toFloat(), loop.max().toFloat(), t.stepUs / 4f)
    // Around the whole loop, also over the seam, the speed never changes by more than a small part of full speed.
    val speeds = loop.indices.map { (loop[(it + 1) % loop.size] - loop[it]).toFloat() / t.stepUs }
    val jolt = speeds.indices.maxOf { abs(speeds[(it + 1) % speeds.size] - speeds[it]) }
    assertTrue("jolt of $jolt of full speed", jolt < 0.15f)
    assertTrue("full speed in the middle", speeds.max() > 0.99f)
  }

  @Test
  fun aShortClipStillTurnsProperly() {
    val t = LoopTimeline(300_000, 30, LoopStyle.PING_PONG, windowUs = 2 * second)
    val loop = wholeLoop(t)
    assertTrue(loop.max() <= 300_000 - t.stepUs && loop.max() > 200_000)
  }

  @Test
  fun momentsNeverGoBackwardsForTheDecoder() {
    for (style in LoopStyle.entries) {
      val t = LoopTimeline(3 * second, 24, style, windowUs = 500_000)
      for (opening in listOf(false, true)) {
        val moments = (0 until t.frames).flatMap { k -> t.at(k).filter { it.fromOpening == opening } }.map { it.sourceUs }
        assertEquals("$style", moments.sorted(), moments)
        assertTrue("$style stays inside the clip", moments.all { it in 0..3 * second })
      }
    }
  }

  @Test
  fun crossfadeEndsWhereItStarts() {
    val t = LoopTimeline(3 * second, 30, LoopStyle.CROSSFADE, windowUs = 500_000)
    assertEquals(75, t.frames)
    val last = t.at(t.frames - 1)
    assertTrue(last[1].alpha > 0.9f)
    // The opening shown last is one frame before the clip's first frame in the loop.
    assertEquals((t.at(0).single().sourceUs - t.stepUs).toFloat(), last[1].sourceUs.toFloat(), 1000f)
  }

  @Test
  fun aClipOfAFewFramesIsNotBlended() {
    assertEquals(LoopStyle.NONE, LoopTimeline(100_000, 30, LoopStyle.CROSSFADE, 500_000).style)
  }
}
