package io.github.rdilipkumar.livewallpapermaker.engine.creator

import android.opengl.GLES30
import android.opengl.Matrix
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.Shaders
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/** A texture of whole numbers that can be drawn into: x and y movement and how well it matched. */
private class MovementMap(val w: Int, val h: Int) {
  val texture = Gl.createTexture()
  private val framebuffer = IntArray(1)

  init {
    // Whole-number textures can't be smoothed between texels; with any other filter they read as nothing.
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
    GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16I, w, h, 0, GLES30.GL_RGBA_INTEGER, GLES30.GL_SHORT, null)
    GLES30.glGenFramebuffers(1, framebuffer, 0)
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
    GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0)
    val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
    check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Movement map refused: 0x${Integer.toHexString(status)}" }
  }

  fun bind() {
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer[0])
    GLES30.glViewport(0, 0, w, h)
  }

  fun release() {
    GLES30.glDeleteFramebuffers(1, framebuffer, 0)
    Gl.deleteTexture(texture)
  }
}

/**
 * Makes new frames between two real ones by following the movement in the picture. The search runs on small copies,
 * from very coarse to finer, so big movements are found cheaply. GL thread only.
 */
internal class MotionFrames(private val painter: Painter, private val w: Int, private val h: Int) {
  private val programs = ArrayList<Int>()
  private val flow = program(MotionShaders.FLOW)
  private val median = program(MotionShaders.MEDIAN)
  private val still = program(MotionShaders.STILL)
  private val between = program(MotionShaders.BETWEEN)
  private val detail = program(MotionShaders.DETAIL)

  private val baseW: Int
  private val baseH: Int
  private val smallA: Fbo
  private val smallB: Fbo
  private val stillMap = Fbo(w, h)
  private val moved = Fbo(w, h)

  /** Two maps per level, finest first: one is drawn while the other is read. */
  private val maps: List<Pair<MovementMap, MovementMap>>

  init {
    val s = SEARCH_SIDE / max(w, h)
    baseW = max(1 shl LEVELS, (w * s).roundToInt())
    baseH = max(1 shl LEVELS, (h * s).roundToInt())
    smallA = Fbo(baseW, baseH, mipmap = true)
    smallB = Fbo(baseW, baseH, mipmap = true)
    maps = try {
      List(LEVELS) { l -> MovementMap(baseW shr l, baseH shr l) to MovementMap(baseW shr l, baseH shr l) }
    } catch (e: IllegalStateException) {
      throw unsupported(e)
    }
  }

  private fun program(fragment: String): Int = try {
    Gl.program(QUAD, fragment).also { programs += it }
  } catch (e: IllegalStateException) {
    throw unsupported(e)
  }

  private fun unsupported(e: Exception) =
    IOException("This phone's graphics chip can't make extra frames. Choose \"As filmed\" instead", e)

  /** Works out the movement from [a] to [b], which must have mipmaps. Call before [draw]. */
  fun follow(a: Fbo, b: Fbo) {
    shrink(a, smallA)
    shrink(b, smallB)
    GLES30.glDisable(GLES30.GL_BLEND)
    var coarser: MovementMap? = null
    for (level in LEVELS - 1 downTo 0) {
      val (raw, clean) = maps[level]
      use(flow)
      texture(flow, "uA", 0, smallA.texture)
      texture(flow, "uB", 1, smallB.texture)
      // Something of the right kind is always bound: strict GPUs refuse to draw otherwise, even if it is never read.
      texture(flow, "uPrev", 2, (coarser ?: maps[0].first).texture)
      GLES30.glUniform2i(loc(flow, "uPrevSize"), coarser?.w ?: 0, coarser?.h ?: 0)
      GLES30.glUniform2f(loc(flow, "uBase"), baseW.toFloat(), baseH.toFloat())
      GLES30.glUniform1f(loc(flow, "uLod"), level.toFloat())
      GLES30.glUniform1i(loc(flow, "uRadius"), if (coarser == null) 3 else 1)
      raw.bind()
      painter.quad.draw()

      use(median)
      texture(median, "uFlow", 2, raw.texture)
      GLES30.glUniform2i(loc(median, "uSize"), raw.w, raw.h)
      clean.bind()
      painter.quad.draw()
      coarser = clean
    }
    use(still)
    texture(still, "uA", 0, a.texture)
    texture(still, "uB", 1, b.texture)
    GLES30.glUniform2f(loc(still, "uPixel"), 1f / w, 1f / h)
    stillMap.bind()
    painter.quad.draw()
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
  }

  /** Draws the picture [t] of the way from [a] to [b] into [out]. */
  fun draw(a: Fbo, b: Fbo, t: Float, out: Fbo) {
    val movement = maps[0].second
    GLES30.glDisable(GLES30.GL_BLEND)
    use(between)
    texture(between, "uA", 0, a.texture)
    texture(between, "uB", 1, b.texture)
    texture(between, "uStill", 3, stillMap.texture)
    path(between, movement, t)
    moved.bind()
    painter.quad.draw()

    use(detail)
    texture(detail, "uA", 0, a.texture)
    texture(detail, "uB", 1, b.texture)
    texture(detail, "uMoved", 3, moved.texture)
    path(detail, movement, t)
    out.bind()
    painter.quad.draw()
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
  }

  private fun path(program: Int, movement: MovementMap, t: Float) {
    texture(program, "uFlow", 2, movement.texture)
    GLES30.glUniform2i(loc(program, "uSize"), movement.w, movement.h)
    GLES30.glUniform2f(loc(program, "uBase"), baseW.toFloat(), baseH.toFloat())
    GLES30.glUniform1f(loc(program, "uT"), t)
  }

  private fun shrink(from: Fbo, to: Fbo) {
    painter.use(Target(to, to.width, to.height))
    painter.copyFull(from.texture, false, Gl.IDENTITY)
    to.generateMipmaps()
  }

  private fun use(program: Int) {
    GLES30.glUseProgram(program)
    GLES30.glUniformMatrix4fv(loc(program, "uMvp"), 1, false, FULL, 0)
  }

  private fun texture(program: Int, name: String, unit: Int, texture: Int) {
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
    GLES30.glUniform1i(loc(program, name), unit)
  }

  private val locations = HashMap<Pair<Int, String>, Int>()
  private fun loc(program: Int, name: String) = locations.getOrPut(program to name) { GLES30.glGetUniformLocation(program, name) }

  fun release() {
    programs.forEach(GLES30::glDeleteProgram)
    listOf(smallA, smallB, stillMap, moved).forEach { it.release() }
    maps.forEach { (a, b) -> a.release(); b.release() }
  }

  private companion object {
    /** Long side of the copies the movement is searched on. */
    const val SEARCH_SIDE = 480f
    const val LEVELS = 5

    val FULL = FloatArray(16).also {
      Matrix.setIdentityM(it, 0)
      Matrix.scaleM(it, 0, 2f, -2f, 1f)
    }
    val QUAD = Shaders.QUAD_VS
  }
}
