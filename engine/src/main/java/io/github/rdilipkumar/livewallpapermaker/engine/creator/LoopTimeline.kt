package io.github.rdilipkumar.livewallpapermaker.engine.creator

import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopStyle
import kotlin.math.max
import kotlin.math.min

/** One picture to draw: the clip at [sourceUs]. [fromOpening] = the clip's start, blended in over its end. */
internal data class LoopDraw(val sourceUs: Long, val fromOpening: Boolean = false, val zoom: Float = 1f, val alpha: Float = 1f)

/**
 * Which moments of a clip make up its loop, frame by frame at a steady rate. No Android calls, so it is unit-tested.
 * Moments only ever move forward, because a decoder can't cheaply go back.
 */
internal class LoopTimeline(private val durationUs: Long, fps: Int, style: LoopStyle, windowUs: Long) {
  val stepUs = 1_000_000L / fps

  /** A clip of only a few frames is too short to blend. */
  val style = if (style != LoopStyle.PING_PONG && durationUs < 6 * stepUs) LoopStyle.NONE else style

  private val window = when (this.style) {
    LoopStyle.NONE -> 0L
    LoopStyle.PING_PONG -> windowUs.coerceIn(0L, durationUs / 4)
    else -> windowUs.coerceIn(2 * stepUs, durationUs / 3)
  }

  /** Frames to draw from the clip. */
  val frames: Int = when (this.style) {
    LoopStyle.PING_PONG -> ((lastMoment + window) / stepUs).toInt() + 1
    LoopStyle.CROSSFADE, LoopStyle.ZOOM_DISSOLVE -> framesIn(durationUs - window)
    LoopStyle.NONE, LoopStyle.FADE_BLACK -> framesIn(durationUs)
  }

  /** Frames that play again in reverse afterwards: all but the last and the first, so neither shows twice. */
  val framesBack: Int = if (this.style == LoopStyle.PING_PONG) max(0, frames - 2) else 0

  private val lastMoment: Long get() = max(0L, durationUs - stepUs)

  private fun framesIn(us: Long): Int = max(1L, (us + stepUs / 2) / stepUs).toInt()

  fun at(frame: Int): List<LoopDraw> {
    val t = frame * stepUs
    return when (style) {
      LoopStyle.NONE -> listOf(LoopDraw(t))
      LoopStyle.FADE_BLACK -> {
        val half = window / 2f
        listOf(LoopDraw(t, alpha = min(((t + stepUs) / half).coerceIn(0f, 1f), ((durationUs - t - stepUs) / half).coerceIn(0f, 1f))))
      }
      LoopStyle.PING_PONG -> listOf(LoopDraw(eased(t)))
      LoopStyle.CROSSFADE, LoopStyle.ZOOM_DISSOLVE -> {
        val now = t + window
        val intoTail = now - (durationUs - window)
        if (intoTail < 0) return listOf(LoopDraw(now))
        val a = (intoTail.toFloat() / window).coerceIn(0f, 1f)
        if (style == LoopStyle.CROSSFADE) listOf(LoopDraw(now), LoopDraw(intoTail, fromOpening = true, alpha = a))
        else listOf(LoopDraw(now, zoom = 1f + 0.12f * a), LoopDraw(intoTail, fromOpening = true, zoom = 1.08f - 0.08f * a, alpha = a))
      }
    }
  }

  /** Forward and back: the clip gets going gently and slows to a stop within [window] of each end, so the turn has no jolt. */
  private fun eased(t: Long): Long {
    if (window == 0L) return min(t, lastMoment)
    val length = lastMoment + window
    fun ramp(x: Long) = x.toDouble() * x / (2.0 * window)
    val s = when {
      t < window -> ramp(t)
      t > length - window -> lastMoment - ramp(max(0L, length - t))
      else -> t - window / 2.0
    }
    return s.toLong().coerceIn(0L, lastMoment)
  }
}
