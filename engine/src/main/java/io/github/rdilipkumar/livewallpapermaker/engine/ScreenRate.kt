package io.github.rdilipkumar.livewallpapermaker.engine

import android.os.Build
import android.os.Handler
import android.util.Log
import android.view.Surface

/**
 * Tells Android how many pictures a second the wallpaper shows, so the screen refreshes evenly for them and no faster
 * than it has to. A higher rate is asked for at once; a lower one only at the next check, because every change can
 * make the screen switch. It checks on its own, as a picture that has come to rest draws no more frames.
 * Drawing thread only.
 */
internal class ScreenRate(private val handler: Handler, private val wantedNow: () -> Int) {
  private var surface: Surface? = null
  private var asked = NO_WISH
  private var checking = false
  private val check = Runnable {
    checking = false
    ask(wantedNow())
    checkLater()
  }

  fun attach(surface: Surface?) {
    this.surface = surface
    asked = NO_WISH
    pause()
  }

  /** The wallpaper is hidden: no checks until the next frame. */
  fun pause() {
    handler.removeCallbacks(check)
    checking = false
  }

  /** Call after every frame. */
  fun update() {
    val wanted = wantedNow()
    if (wanted > asked) ask(wanted)
    checkLater()
  }

  private fun checkLater() {
    if (asked != NO_WISH && !checking) checking = handler.postDelayed(check, CHECK_EVERY_MS)
  }

  private fun ask(fps: Int) {
    val s = surface ?: return
    if (fps == asked || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    asked = fps
    val kind = if (fps == NO_WISH) Surface.FRAME_RATE_COMPATIBILITY_DEFAULT else Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
    try {
      s.setFrameRate(fps.toFloat(), kind)
    } catch (e: IllegalStateException) { // the surface went away a moment ago; the next one starts afresh
      Log.w(TAG, "Android did not take the picture rate $fps", e)
    }
  }

  companion object {
    private const val TAG = "LwmScreenRate"
    private const val CHECK_EVERY_MS = 1500L
    const val NO_WISH = 0

    /**
     * The rate to ask for when drawing [fps] pictures a second. Rates that don't fit into 60 ask for 60: their own
     * would push the screen to 90 or 120 Hz, which costs more battery than the evenness is worth.
     */
    fun wishFor(fps: Int): Int = if (fps <= 0) NO_WISH else if (60 % fps == 0) fps else 60
  }
}
