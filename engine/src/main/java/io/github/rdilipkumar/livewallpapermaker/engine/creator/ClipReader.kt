package io.github.rdilipkumar.livewallpapermaker.engine.creator

import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Pose
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target

/**
 * Gives the picture of a clip at any moment, moving forward only. With [blend], a moment between two frames is a
 * mix of both; otherwise it is the nearer one. GL thread only.
 */
internal class ClipReader(
  private val source: BakeSource, private val painter: Painter, private val w: Int, private val h: Int, private val blend: Boolean,
) {
  private var before = Fbo(w, h)
  private var after = Fbo(w, h)
  private val mixed = if (blend) Fbo(w, h) else null
  private var beforeUs = -1L
  private var afterUs = -1L
  private var mixedKey = ""
  private val full = Pose(w / 2f, h / 2f, w.toFloat(), h.toFloat(), 0f, 1f)

  /** The clip has no more frames and the moment asked for last was well past its end. */
  var finished = false; private set
  private var ended = false

  /** What [frameAt] returned last; the same text means the same picture. */
  var shown = ""; private set

  fun frameAt(us: Long): Fbo {
    while (!ended && afterUs <= us) {
      val t = source.next()
      if (t < 0) {
        ended = true
        break
      }
      val reuse = before
      before = after
      beforeUs = afterUs
      after = reuse
      afterUs = t
      painter.use(Target(after, w, h))
      painter.copyFull(source.texture, source.oes, source.texMatrix)
    }
    finished = ended && us > afterUs + maxOf(afterUs - beforeUs, 0L) * 3 / 2
    if (beforeUs < 0 || afterUs <= us) return picture(after, afterUs)
    val f = ((us - beforeUs).toFloat() / (afterUs - beforeUs)).coerceIn(0f, 1f)
    if (mixed == null || f < BLEND_EPS || f > 1f - BLEND_EPS) return if (f < 0.5f) picture(before, beforeUs) else picture(after, afterUs)
    shown = "$beforeUs>$afterUs@${(f * 256).toInt()}"
    if (shown != mixedKey) {
      mixedKey = shown
      painter.use(Target(mixed, w, h))
      painter.copyFull(before.texture, false, Gl.IDENTITY)
      painter.drawTexture(after.texture, false, Gl.IDENTITY, full.copy(opacity = f), null, 0f, BlendMode.NORMAL)
    }
    return mixed
  }

  private fun picture(f: Fbo, us: Long): Fbo {
    shown = "$us"
    return f
  }

  fun release() {
    before.release()
    after.release()
    mixed?.release()
  }

  private companion object {
    const val BLEND_EPS = 0.03f
  }
}
