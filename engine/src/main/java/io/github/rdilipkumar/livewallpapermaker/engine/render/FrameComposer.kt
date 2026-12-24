package io.github.rdilipkumar.livewallpapermaker.engine.render

import io.github.rdilipkumar.livewallpapermaker.engine.StageView
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.model.Direction
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionInput
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.TouchKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transition
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType
import kotlin.math.sin

/** Draws a finished frame to the screen: the scene or the transition between two, then tap effects on top. */
internal class FrameComposer(private val painter: Painter, private val drawer: SceneDrawer) {
  private var from: Fbo? = null
  private var to: Fbo? = null
  private var whole: Fbo? = null
  private val mipmapped = HashSet<Fbo>()

  fun draw(view: StageView, project: Project, w: Int, h: Int, motionOf: (Scene) -> MotionInput, touches: List<TouchFx>) {
    val touch = project.settings.touch
    // With water ripples the finished picture goes to a buffer first, then gets bent on the way to the screen.
    val ripple = touch.kind == TouchKind.RIPPLE && touches.isNotEmpty()
    val screen = Target(null, w, h)
    val out = if (ripple) Target(buffer(whole, w, h, false).also { whole = it }, w, h) else screen
    when (view) {
      StageView.Nothing -> {
        painter.use(out)
        painter.clear(BLACK)
      }
      is StageView.One -> {
        painter.use(out)
        drawer.draw(view.scene, project, motionOf(view.scene), w, h)
      }
      is StageView.Between -> drawBetween(view, project, out, motionOf)
    }
    if (ripple) {
      painter.use(screen)
      painter.drawRipples(out.fbo!!.texture, touches, touch.size.coerceIn(0.3f, 2.5f))
    } else if (touches.isNotEmpty()) {
      painter.use(screen)
      for (t in touches) when (touch.kind) {
        TouchKind.SPARKLES -> painter.drawSparkles(t, touch.color, touch.size)
        TouchKind.GLOW -> painter.drawGlow(t, touch.color, touch.size)
        else -> Unit
      }
    }
  }

  private fun drawBetween(view: StageView.Between, project: Project, out: Target, motionOf: (Scene) -> MotionInput) {
    val w = out.width
    val h = out.height
    val mips = view.transition.type == TransitionType.BLUR
    val a = buffer(from, w, h, mips).also { from = it }
    val b = buffer(to, w, h, mips).also { to = it }
    painter.use(Target(a, w, h))
    drawer.draw(view.from, project, motionOf(view.from), w, h)
    painter.use(Target(b, w, h))
    drawer.draw(view.to, project, motionOf(view.to), w, h)
    if (mips) {
      a.generateMipmaps()
      b.generateMipmaps()
    }
    painter.use(out)
    drawTransition(view.transition, view.progress, a, b, w, h)
  }

  private fun buffer(existing: Fbo?, w: Int, h: Int, mipmap: Boolean): Fbo {
    if (existing != null && existing.width == w && existing.height == h && (!mipmap || existing in mipmapped)) return existing
    existing?.release()
    mipmapped.remove(existing)
    return Fbo(w, h, mipmap).also { if (mipmap) mipmapped += it }
  }

  private fun drawTransition(tr: Transition, p: Float, from: Fbo, to: Fbo, w: Int, h: Int) {
    val vertical = tr.direction == Direction.UP || tr.direction == Direction.DOWN
    val sign = if (tr.direction == Direction.LEFT || tr.direction == Direction.DOWN) 1f else -1f
    when (tr.type) {
      TransitionType.FLIP_3D -> {
        painter.clear(BLACK)
        val angle = p * 180f
        val shade = sin(Math.toRadians(angle.toDouble())).toFloat() * 0.35f
        if (angle < 90f) painter.drawTilted(from.texture, sign * angle, vertical, 0f, shade)
        else painter.drawTilted(to.texture, sign * (angle - 180f), vertical, 0f, shade)
      }
      TransitionType.CUBE -> {
        painter.clear(BLACK)
        val half = (if (vertical) h else w) / 2f
        val angle = p * 90f
        painter.drawTilted(from.texture, sign * angle, vertical, half, p * 0.45f)
        painter.drawTilted(to.texture, sign * (angle - 90f), vertical, half, (1f - p) * 0.45f)
      }
      else -> {
        val (dx, dy) = when (tr.direction) {
          Direction.LEFT -> -1f to 0f
          Direction.RIGHT -> 1f to 0f
          Direction.UP -> 0f to 1f
          Direction.DOWN -> 0f to -1f
        }
        painter.drawTransition(from.texture, to.texture, transitionCode(tr.type), p, dx, dy, tr.color)
      }
    }
  }

  private fun transitionCode(type: TransitionType): Int = when (type) {
    TransitionType.CUT, TransitionType.CROSSFADE -> 1
    TransitionType.FADE_COLOR -> 2
    TransitionType.SLIDE -> 3
    TransitionType.PUSH -> 4
    TransitionType.ZOOM_IN -> 5
    TransitionType.ZOOM_OUT -> 6
    TransitionType.FLIP_3D -> 7
    TransitionType.CUBE -> 8
    TransitionType.CIRCLE -> 9
    TransitionType.WIPE -> 10
    TransitionType.DISSOLVE -> 11
    TransitionType.BLUR -> 12
  }

  fun release() {
    listOfNotNull(from, to, whole).forEach { it.release() }
    from = null
    to = null
    whole = null
    mipmapped.clear()
  }

  private companion object {
    const val BLACK = 0xFF000000.toInt()
  }
}
