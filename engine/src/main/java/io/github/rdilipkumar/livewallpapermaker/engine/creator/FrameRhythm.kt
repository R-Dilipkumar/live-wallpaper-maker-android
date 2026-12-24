package io.github.rdilipkumar.livewallpapermaker.engine.creator

/**
 * When each frame of a clip should really show. Many edited clips hold 24 or 25 pictures a second stretched to 30 by
 * repeating every fifth or sixth one, which looks like a small, steady stutter. The repeats are left out and the
 * others spread evenly. Also knows where a new shot starts, so nothing is drawn between two unrelated pictures.
 */
internal class FrameRhythm(
  /** Time of each frame in microseconds, or -1 for a repeat that is left out. */
  val showAtUs: LongArray,
  val startsShot: BooleanArray,
) {
  companion object {
    /** Brightness steps (of 255) that a picture changes by at least when the shot changes. */
    private const val CUT_CHANGE = 12f

    /** [changes] = how much each frame differs from the one before (0..255 on average; the first is 0). */
    fun of(timesUs: LongArray, changes: FloatArray, endUs: Long): FrameRhythm {
      val n = timesUs.size
      fun usual(i: Int, reach: Int): Float {
        val around = (i - reach..i + reach).filter { it != i && it in 1 until n }.map { changes[it] }.sorted()
        return if (around.isEmpty()) 0f else around[around.size / 2]
      }
      val cuts = BooleanArray(n) { i -> i > 0 && changes[i] > CUT_CHANGE && changes[i] > 2.5f * usual(i, 4) }
      val repeats = BooleanArray(n) { i -> i > 0 && !cuts[i] && usual(i, 6).let { it > 0.4f && changes[i] < 0.2f * it } }
      val showAt = timesUs.copyOf()
      var start = 0
      while (start < n) {
        val end = (start + 1 until n).firstOrNull { cuts[it] } ?: n
        spread(timesUs, repeats, start, end, if (end < n) timesUs[end] else endUs, showAt)
        start = end
      }
      return FrameRhythm(showAt, cuts)
    }

    /** Evens out one shot, if its repeats are single and regular. Pictures held on purpose stay as they are. */
    private fun spread(times: LongArray, repeats: BooleanArray, start: Int, end: Int, endUs: Long, showAt: LongArray) {
      val repeated = (start until end).filter { repeats[it] }
      if (repeated.size < 2 || repeated.zipWithNext().any { (a, b) -> b == a + 1 }) return
      val share = repeated.size.toFloat() / (end - start)
      if (share !in 0.04f..0.35f) return
      val kept = end - start - repeated.size
      val length = endUs - times[start]
      var k = 0
      for (i in start until end) showAt[i] = if (repeats[i]) -1L else times[start] + length * k++ / kept
    }
  }
}
