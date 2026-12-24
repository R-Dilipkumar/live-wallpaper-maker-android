package io.github.rdilipkumar.livewallpapermaker.engine

import io.github.rdilipkumar.livewallpapermaker.engine.model.BatteryBehavior
import io.github.rdilipkumar.livewallpapermaker.engine.model.Energy
import io.github.rdilipkumar.livewallpapermaker.engine.model.PlaybackSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.roundToInt

class FramePacerTest {
  /** Plays [seconds] on a screen refreshing at [hz], sleeping when the pacer says so. Returns (woken, drawn). */
  private fun run(fps: Int, hz: Int, seconds: Int = 10): Pair<Int, Int> {
    val pacer = FramePacer()
    val interval = FramePacer.SECOND / fps
    var woken = 0
    var drawn = 0
    for (i in 0 until hz * seconds) {
      // Refreshes wobble by up to half a millisecond.
      val refresh = 1_000_000_000_000L + i * FramePacer.SECOND / hz + (i * 7919 % 1000 - 500) * 1000L
      if (refresh < pacer.wakeAt(interval)) continue
      woken++
      if (pacer.isDue(refresh, interval)) {
        drawn++
        pacer.drawn(refresh, interval)
      }
    }
    return woken to drawn
  }

  @Test
  fun drawsAtTheAskedRateOnAnyScreen() {
    for (hz in listOf(60, 90, 120, 144)) for (fps in listOf(10, 15, 24, 30, 40, 60)) {
      val (woken, drawn) = run(fps, hz)
      assertTrue("$fps fps on $hz Hz drew ${drawn / 10f}", (drawn / 10f).roundToInt() in fps - 1..fps + 1)
      assertEquals("wake-ups without a frame at $fps fps on $hz Hz", drawn, woken)
    }
  }

  @Test
  fun picturesAppearEvenlyOnARealScreen() {
    // Real screens are never exactly 60 or 120 Hz, and drawing starts a little early or late.
    for (hz in listOf(59.94, 60.0, 119.88, 120.0)) {
      val pacer = FramePacer()
      val interval = FramePacer.SECOND / 60
      val refreshNanos = FramePacer.SECOND / hz
      val shownAt = ArrayList<Long>()
      for (i in 0 until (hz * 60).toInt()) {
        val refresh = 1_000_000_000_000L + (i * refreshNanos).toLong() + (i * 7919 % 1000 - 500) * 1000L
        if (!pacer.isDue(refresh, interval)) continue
        pacer.drawn(refresh, interval)
        shownAt += ceil((pacer.showAtNanos() - 1_000_000_000_000L) / refreshNanos).toLong()
      }
      val perPicture = if (hz > 100) 2L else 1L
      val steps = shownAt.zipWithNext { a, b -> b - a }
      val even = steps.count { it == perPicture } / steps.size.toFloat()
      assertTrue("$hz Hz: only ${even * 100}% of the pictures stay up equally long", even > 0.995f)
    }
  }

  @Test
  fun theScreenIsNeverPushedAbove60() {
    assertEquals(listOf(0, 15, 60, 30, 60, 60), listOf(0, 15, 24, 30, 40, 60).map(ScreenRate::wishFor))
  }

  @Test
  fun aLongPauseIsNotCaughtUp() {
    val pacer = FramePacer()
    val interval = FramePacer.SECOND / 30
    pacer.drawn(FramePacer.SECOND, interval)
    pacer.drawn(60 * FramePacer.SECOND, interval)
    assertTrue(!pacer.isDue(60 * FramePacer.SECOND + interval / 2, interval))
  }

  @Test
  fun batterySaverModeIs30AndFasterOnlyWhileMoving() {
    val saver = PlaybackSettings(fpsCap = 60, energy = Energy.SAVER)
    assertEquals(30, FrameRate.choose(saver, false, 0, interactive = false))
    assertEquals(40, FrameRate.choose(saver, false, 0, interactive = true))
    val balanced = PlaybackSettings(fpsCap = 30)
    assertEquals(30, FrameRate.choose(balanced, false, 0, interactive = false))
    assertEquals(60, FrameRate.choose(balanced, false, 0, interactive = true))
    assertEquals(15, FrameRate.choose(balanced, true, 0, interactive = true))
    assertEquals(15, FrameRate.choose(balanced, false, 3, interactive = true))
    assertNull(FrameRate.choose(balanced, false, 4, interactive = false))
    assertNull(FrameRate.choose(balanced.copy(batterySaver = BatteryBehavior.PAUSE), true, 0, interactive = false))
  }
}
