package io.github.rdilipkumar.livewallpapermaker.engine.effects

import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How things run, on top of any effect. Set for everything, for one effect or on one arrow; the closest one that isn't
 * null wins. [speed] is rounds per 4 seconds, 0.5 to 4; the others go from 0 to 1.
 */
@Serializable
data class Motion(
  val speed: Float? = null,
  /** Strength beats like a heart. */
  val pulse: Float? = null,
  /** Arrows start one after another. */
  val turns: Float? = null,
  /** Soft ending: calms down around the end of the loop, and above a half also rests there. */
  val fade: Float? = null,
  /** How long the whole loop is, in seconds. Only counts for [EVERYTHING]. */
  val length: Int? = null,
) {
  val isEmpty: Boolean get() = speed == null && pulse == null && turns == null && fade == null && length == null

  companion object {
    const val EVERYTHING = "*"
    const val USUAL_LENGTH = 4
    val LENGTHS = listOf(2, 4, 8, 12, 16)
  }
}

/**
 * Where an arrow is in its own loop, how late it started, and how strong it is now. For effects that happen a few times
 * per loop, [pace] is how many quick rounds fit in one of theirs and [secs] how long one of theirs takes.
 */
class Moment(val t: Float, val late: Float, val gain: Float, val pace: Float, val secs: Float)

/** Works out what applies to which arrow. */
class MotionPlan(private val settings: Map<String, Motion>) {
  private fun <T : Any> closest(a: EffectArrow, pick: (Motion) -> T?): T? =
    a.motion?.let(pick) ?: settings[a.fx]?.let(pick) ?: settings[Motion.EVERYTHING]?.let(pick)

  fun speed(a: EffectArrow): Float = closest(a) { it.speed } ?: 1f
  fun pulse(a: EffectArrow): Float = closest(a) { it.pulse } ?: 0f
  fun turns(a: EffectArrow): Float = closest(a) { it.turns } ?: 0f
  fun fade(a: EffectArrow): Float = closest(a) { it.fade } ?: 0f

  /** Half speed needs at least 8 seconds, so that everything still makes whole rounds. */
  fun seconds(all: List<EffectArrow>): Int {
    val asked = settings[Motion.EVERYTHING]?.length ?: Motion.USUAL_LENGTH
    return if (all.any { speed(it) % 1f != 0f }) max(8, asked) else asked
  }

  /** Arrow [index] of [count] at moment [t] (0..1) of a loop of [seconds]. Field effects share one beat, so they never start late. */
  fun moment(a: EffectArrow, index: Int, count: Int, t: Float, seconds: Int, perLoop: Boolean = false): Moment {
    // Whole rounds only, whatever the length: that is what makes the end run into the start.
    val quick = max(1, (speed(a) * seconds / 4f).roundToInt())
    val slow = max(1, speed(a).roundToInt())
    val late = turns(a) * index / max(1, count)
    val u = part(t * slow - late)
    val heart = part(t * quick - late)
    val pulse = pulse(a)
    val fade = fade(a)
    val beat = min(1f, hump(part(heart * 2), 0.006f) + 0.6f * hump(part(heart * 2 - 0.22f), 0.008f))
    val deep = min(1f, fade * 2)
    val rest = max(0f, fade - 0.5f) * 0.24f
    val shown = ease((min(u, 1 - u) - rest) / (0.16f + 0.06f * fade))
    val gain = (1 - pulse * 0.8f * (1 - beat)) * (1 - deep * (1 - shown))
    val pace = max(1, (min(speed(a), 1f) * seconds / 4f).roundToInt())
    return Moment(t * if (perLoop) slow else quick, late, gain, if (perLoop) pace.toFloat() else 1f, seconds.toFloat() / if (perLoop) slow else quick)
  }

  private fun part(x: Float) = x - floor(x)
  private fun hump(x: Float, width: Float): Float = ((x + 1.5f) % 1f - 0.5f).let { exp(-it * it / width) }
  private fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}
