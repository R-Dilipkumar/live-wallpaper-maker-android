package io.github.rdilipkumar.livewallpapermaker.engine.creator

import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Pose
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target

/** What to show at a moment that falls between two frames of a clip. */
internal enum class InBetween {
  /** The nearer frame. */
  NEAREST,

  /** Both, faded into each other. */
  FADE,

  /** A new picture, made by following the movement. */
  MOTION,
}

/**
 * Gives the picture of a clip at any moment, moving forward only. A moment within [snap] (a share of the gap) of a real
 * frame shows that frame. [rhythm] corrects the frames' times. GL thread only.
 */
internal class ClipReader(
  private val source: BakeSource, private val painter: Painter, private val w: Int, private val h: Int,
  private val inBetween: InBetween, private val snap: Float = 0.04f, private val rhythm: FrameRhythm? = null,
) {
  private val motion = if (inBetween == InBetween.MOTION) MotionFrames(painter, w, h) else null
  private var before = Fbo(w, h, mipmap = motion != null)
  private var after = Fbo(w, h, mipmap = motion != null)
  private val mixed = if (inBetween != InBetween.NEAREST) Fbo(w, h) else null
  private var beforeUs = -1L
  private var afterUs = -1L
  private var newShot = false
  private var index = -1
  private var mixedKey = ""
  private var followed = false
  private val full = Pose(w / 2f, h / 2f, w.toFloat(), h.toFloat(), 0f, 1f)

  /** The clip has no more frames and the moment asked for last was well past its end. */
  var finished = false; private set
  private var ended = false

  /** What [frameAt] returned last; the same text means the same picture. */
  var shown = ""; private set

  fun frameAt(us: Long): Fbo {
    while (!ended && afterUs <= us) readNext()
    finished = ended && us > afterUs + maxOf(afterUs - beforeUs, 0L) * 3 / 2
    if (beforeUs < 0 || afterUs <= us) return picture(after, afterUs)
    val f = ((us - beforeUs).toFloat() / (afterUs - beforeUs)).coerceIn(0f, 1f)
    if (mixed == null || newShot || f < snap || f > 1f - snap) return if (f < 0.5f) picture(before, beforeUs) else picture(after, afterUs)
    shown = "$beforeUs>$afterUs@${(f * 256).toInt()}"
    if (shown != mixedKey) {
      mixedKey = shown
      if (motion != null) drawMoved(motion, f, mixed) else drawFaded(f, mixed)
    }
    return mixed
  }

  private fun readNext() {
    val t = source.next()
    if (t < 0) {
      ended = true
      return
    }
    index++
    val showAt = rhythm?.showAtUs?.getOrNull(index) ?: t
    if (showAt < 0) return // a repeat
    val reuse = before
    before = after
    beforeUs = afterUs
    after = reuse
    afterUs = showAt
    newShot = rhythm?.startsShot?.getOrNull(index) ?: false
    followed = false
    painter.use(Target(after, w, h))
    painter.copyFull(source.texture, source.oes, source.texMatrix)
    after.generateMipmaps()
  }

  private fun drawMoved(motion: MotionFrames, f: Float, into: Fbo) {
    if (!followed) motion.follow(before, after)
    followed = true
    motion.draw(before, after, f, into)
  }

  private fun drawFaded(f: Float, into: Fbo) {
    painter.use(Target(into, w, h))
    painter.copyFull(before.texture, false, Gl.IDENTITY)
    painter.drawTexture(after.texture, false, Gl.IDENTITY, full.copy(opacity = f), null, 0f, BlendMode.NORMAL)
  }

  private fun picture(f: Fbo, us: Long): Fbo {
    shown = "$us"
    return f
  }

  fun release() {
    before.release()
    after.release()
    mixed?.release()
    motion?.release()
  }
}
