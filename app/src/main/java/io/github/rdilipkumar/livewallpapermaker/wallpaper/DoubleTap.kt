package io.github.rdilipkumar.livewallpapermaker.wallpaper

import kotlin.math.hypot

/** Tells a double-tap from single taps, for the wallpaper and for its preview in the editor. */
class DoubleTap {
  private var lastAt = NEVER
  private var lastX = 0f
  private var lastY = 0f

  /** Call for every tap; true for the second of two quick taps close together. */
  fun isSecond(x: Float, y: Float, atMs: Long): Boolean {
    val second = atMs - lastAt < MAX_GAP_MS && hypot(x - lastX, y - lastY) < MAX_DISTANCE_PX
    lastAt = if (second) NEVER else atMs
    lastX = x
    lastY = y
    return second
  }

  private companion object {
    const val NEVER = Long.MIN_VALUE / 2
    const val MAX_GAP_MS = 400L
    const val MAX_DISTANCE_PX = 150f
  }
}
