package io.github.rdilipkumar.livewallpapermaker.engine.render

import io.github.rdilipkumar.livewallpapermaker.engine.model.TouchKind

/** Tap effects in progress. Times are milliseconds on the wallpaper's clock. */
internal class TouchTracker {
  private class Touch(val x: Float, val y: Float, val startedAt: Double)

  private val touches = ArrayDeque<Touch>()

  fun add(x: Float, y: Float, nowMs: Double) {
    touches += Touch(x, y, nowMs)
    while (touches.size > MAX) touches.removeFirst()
  }

  /** Drops finished effects and returns the rest. */
  fun active(kind: TouchKind, nowMs: Double): List<TouchFx> {
    val life = lifeMs(kind)
    touches.removeAll { nowMs - it.startedAt > life }
    if (life <= 0.0) return emptyList()
    return touches.map { t ->
      val age = (nowMs - t.startedAt).coerceAtLeast(0.0)
      TouchFx(t.x, t.y, (age / life).toFloat(), (age / 1000.0).toFloat())
    }
  }

  private fun lifeMs(kind: TouchKind): Double = when (kind) {
    TouchKind.RIPPLE -> 1800.0
    TouchKind.SPARKLES -> 1500.0
    TouchKind.GLOW -> 1300.0
    TouchKind.NONE -> 0.0
  }

  private companion object {
    const val MAX = 6
  }
}
