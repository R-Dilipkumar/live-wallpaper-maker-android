package io.github.rdilipkumar.livewallpapermaker.wallpaper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleTapTest {
  private val taps = DoubleTap()

  @Test
  fun onlyQuickTapsCloseTogetherCount() {
    assertFalse(taps.isSecond(100f, 100f, 0))
    assertTrue(taps.isSecond(110f, 100f, 200))
    assertFalse("a third tap starts over", taps.isSecond(110f, 100f, 300))
    assertFalse("too late", taps.isSecond(110f, 100f, 900))
    assertFalse("too far away", taps.isSecond(600f, 100f, 1000))
  }
}
