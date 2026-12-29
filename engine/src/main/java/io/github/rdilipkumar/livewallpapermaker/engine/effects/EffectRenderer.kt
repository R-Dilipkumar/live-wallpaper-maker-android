package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLUtils
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** [painted] by area id, and [limits]: where an effect may run, by effect id, area id or [EraserStroke.EVERY]. */
class EffectMaps private constructor(val painted: Map<String, EraserMap>, val limits: Map<String, EraserMap>) {
  companion object {
    val NONE = EffectMaps(emptyMap(), emptyMap())

    /** Maps that are still right are taken over from [before]. */
    fun of(arrows: List<EffectArrow>, strokes: List<EraserStroke>, photo: EraserPhoto, before: EffectMaps = NONE): EffectMaps {
      val rubbed = EraserMap.all(strokes, photo)
      val areas = arrows.filter { it.area != null }
      val painted = areas.associate { a -> a.area!!.id to (before.painted[a.area.id] ?: EraserMap.of(a.area.strokes, photo)) }
      return EffectMaps(painted, rubbed + areas.associate { a -> a.area!!.id to EraserMap.inside(painted.getValue(a.area.id), rubbed[a.fx] ?: rubbed[EraserStroke.EVERY]) })
    }
  }
}

/** The photo an effect picture is made of, in shares-of-the-short-side units. */
class EffectPicture(val photo: Bitmap, val outline: OutlineMap?, val maps: EffectMaps = EffectMaps.NONE, val motion: MotionPlan = MotionPlan(emptyMap())) {
  fun withPhoto(photo: Bitmap) = EffectPicture(photo, outline, maps, motion)
}

/**
 * Draws arrows over a photo in four steps: all bends into one map, the photo read once through it, all light into
 * another map, then both joined. Every shader is its own program, so one the phone refuses switches off one effect.
 * All calls must happen on the thread that owns the GL context.
 */
class EffectRenderer(private val assets: AssetManager, private val effects: List<EffectInfo>, private val onBroken: (EffectInfo) -> Unit = {}) {
  private class Program(val id: Int) {
    private val places = HashMap<String, Int>()
    fun at(name: String): Int = places.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
  }

  private class Target(val texture: Int, val framebuffer: Int)
  private class Targets(val w: Int, val h: Int, val bend: Target, val picture: Target, val light: Target, val one: Target, val under: Target) {
    val all get() = listOf(bend, picture, light, one, under)
  }

  private val vertex: String
  private val base: Program
  private val join: Program
  private val screen: Program
  private val programs = HashMap<String, Program?>()
  private val infos = effects.associateBy { it.id }
  private val quad: Int
  private var targets: Targets? = null
  private var photoTex = 0
  private var outlineTex = 0
  private var eraserTex = emptyMap<String, Int>()
  private var shown: EffectPicture? = null

  init {
    val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty()
    check("EXT_color_buffer_half_float" in ext || "EXT_color_buffer_float" in ext) { "This phone's graphics chip can't draw these effects" }
    vertex = source("quad.vert")
    base = build("base.frag")
    join = build("join.frag")
    screen = build("screen.frag")
    val ids = IntArray(1)
    GLES30.glGenBuffers(1, ids, 0)
    quad = ids[0]
    val corners = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, corners.size * 4, floats(corners), GLES30.GL_STATIC_DRAW)
  }

  private fun source(name: String) = assets.open("${EffectLibrary.DIR}/$name").bufferedReader().use { it.readText() }

  private fun build(file: String): Program {
    val p = Program(Gl.program(vertex, source(file)))
    GLES30.glUseProgram(p.id)
    GLES30.glUniform1i(p.at("uPic"), 0)
    GLES30.glUniform1i(p.at("uSub"), 1)
    GLES30.glUniform1i(p.at("uAux"), 2)
    GLES30.glUniform1i(p.at("uErase"), 3)
    return p
  }

  private fun program(info: EffectInfo, kind: String): Program? {
    if (!(if (kind == "warp") info.bends else info.paints)) return null
    return programs.getOrPut("${info.id}_$kind") {
      try {
        build("${info.id}_$kind.frag")
      } catch (e: IllegalStateException) {
        Log.e(TAG, "This phone refused the ${info.id} $kind shader, the effect is off", e)
        onBroken(info)
        null
      }
    }
  }

  private fun texture(filter: Int, wrap: Int): Int {
    val ids = IntArray(1)
    GLES30.glGenTextures(1, ids, 0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
    return ids[0]
  }

  private fun show(p: EffectPicture) {
    if (shown === p) return
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
    if (shown?.maps !== p.maps) {
      eraserTex.values.forEach(Gl::deleteTexture)
      eraserTex = p.maps.limits.mapValues { (_, m) ->
        texture(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE).also {
          GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RG16F, m.w, m.h, 0, GLES30.GL_RG, GLES30.GL_FLOAT, floats(m.data))
        }
      }
    }
    if (shown?.photo !== p.photo) {
      Gl.deleteTexture(photoTex)
      photoTex = texture(GLES30.GL_LINEAR, GLES30.GL_MIRRORED_REPEAT)
      GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, p.photo, 0)
    }
    Gl.deleteTexture(outlineTex)
    outlineTex = texture(GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE)
    val o = p.outline
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
    GLES30.glTexImage2D(
      GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R16F, o?.w ?: 1, o?.h ?: 1, 0, GLES30.GL_RED, GLES30.GL_FLOAT, floats(o?.data ?: floatArrayOf(1000f)),
    )
    GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
    shown = p
  }

  private fun target(half: Boolean, filter: Int, wrap: Int, w: Int, h: Int): Target {
    val t = texture(filter, wrap)
    if (half) GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
    else GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
    val ids = IntArray(1)
    GLES30.glGenFramebuffers(1, ids, 0)
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
    GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t, 0)
    val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
    check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "This phone's graphics chip refused a drawing target (0x${Integer.toHexString(status)})" }
    return Target(t, ids[0])
  }

  private fun targets(w: Int, h: Int): Targets {
    targets?.let { if (it.w == w && it.h == h) return it }
    dropTargets()
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    return Targets(
      w, h,
      bend = target(true, GLES30.GL_NEAREST, GLES30.GL_CLAMP_TO_EDGE, w, h),
      picture = target(false, GLES30.GL_LINEAR, GLES30.GL_MIRRORED_REPEAT, w, h),
      light = target(true, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE, w, h),
      one = target(true, GLES30.GL_LINEAR, GLES30.GL_CLAMP_TO_EDGE, w, h),
      under = target(false, GLES30.GL_LINEAR, GLES30.GL_MIRRORED_REPEAT, w, h),
    ).also { targets = it }
  }

  private fun dropTargets() {
    targets?.all?.forEach {
      GLES30.glDeleteFramebuffers(1, intArrayOf(it.framebuffer), 0)
      Gl.deleteTexture(it.texture)
    }
    targets = null
  }

  private fun bind(unit: Int, texture: Int) {
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
  }

  private fun use(p: Program, w: Int, h: Int, box: FloatArray? = null, flip: Float = 1f) {
    val s = min(w, h).toFloat()
    GLES30.glUseProgram(p.id)
    GLES30.glUniform2f(p.at("uDim"), w / s, h / s)
    GLES30.glUniform1f(p.at("uFlip"), flip)
    GLES30.glUniform4f(p.at("uBox"), box?.get(0) ?: 0f, box?.get(1) ?: 0f, box?.get(2) ?: (w / s), box?.get(3) ?: (h / s))
  }

  private fun drawQuad() = GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

  private fun into(framebuffer: Int, clear: Boolean = false) {
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
    if (clear) GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
  }

  private fun common(p: Program, a: EffectArrow, info: EffectInfo, w: Int, h: Int, gain: Float) {
    val hasOutline = shown?.outline != null
    GLES30.glUniform1f(p.at("uHasSub"), if (hasOutline) 1f else 0f)
    GLES30.glUniform1f(p.at("uAspect"), h.toFloat() / w)
    GLES30.glUniform1f(p.at("uGain"), gain)
    GLES30.glUniform1f(p.at("uTone"), a.shape.tone)
    GLES30.glUniform1f(p.at("uBehind"), if (a.shape.behind != 0 && hasOutline) 1f else 0f)
    val rub = a.area?.let { eraserTex[it.id] } ?: eraserTex[a.fx] ?: eraserTex[EraserStroke.EVERY]
    GLES30.glUniform1f(p.at("uHasErase"), if (rub != null) 1f else 0f)
    bind(3, rub ?: 0)
    val dials = FloatArray(8)
    info.dials.forEachIndexed { i, d ->
      val v = a.dials.getOrNull(i) ?: d.value
      dials[i] = d.step?.let { (v / it).roundToInt() * it } ?: v
    }
    GLES30.glUniform1fv(p.at("uDial[0]"), 8, dials, 0)
    val colors = FloatArray(9)
    for (i in 0 until 3) {
      val c = Color.parseColor(a.colors.getOrNull(i) ?: info.colors[i])
      colors[i * 3] = Color.red(c) / 255f
      colors[i * 3 + 1] = Color.green(c) / 255f
      colors[i * 3 + 2] = Color.blue(c) / 255f
    }
    GLES30.glUniform3fv(p.at("uCol[0]"), 3, colors, 0)
  }

  private fun clip(l: Float, t: Float, r: Float, b: Float, w: Int, h: Int): FloatArray? {
    val s = min(w, h).toFloat()
    val box = floatArrayOf(max(0f, l), max(0f, t), min(w / s, r), min(h / s, b))
    return box.takeIf { it[0] < it[2] && it[1] < it[3] }
  }

  private fun drawPaths(list: List<EffectArrow>, info: EffectInfo, p: Program, t: Float, w: Int, h: Int) {
    crowd = list.map { floor(it.seed) }.distinct().size.toFloat()
    for ((i, a) in list.withIndex()) {
      val now = plan.moment(a, i, list.size, t, seconds, info.perLoop == 1)
      if (now.gain <= 0.001f) continue
      for (s in streaksOf(a, info)) drawStreak(a, s, now, info, p, w, h)
    }
  }

  private fun drawStreak(a: EffectArrow, s: Streak, now: Moment, info: EffectInfo, p: Program, w: Int, h: Int) {
    run {
      val c = s.path
      val reach = info.reach * s.span * max(1f, s.fat) + 0.02f
      val k = s.clip
      val box = clip(
        max(c.left - reach, k?.get(0) ?: -9f), max(c.top - reach, k?.get(1) ?: -9f), min(c.right + reach, k?.get(2) ?: 9f), min(c.bottom + reach, k?.get(3) ?: 9f), w, h,
      ) ?: return
      use(p, w, h, box)
      common(p, a, info, w, h, a.shape.gain * now.gain)
      GLES30.glUniform1f(p.at("uT"), (now.t + s.start - now.late).let { it - floor(it) })
      GLES30.glUniform2f(p.at("uPace"), now.pace, now.secs)
      GLES30.glUniform1f(p.at("uCrowd"), crowd)
      GLES30.glUniform4f(p.at("uArrow"), c.len, 0.16f * s.span, s.seed, reach)
      GLES30.glUniform1f(p.at("uFat"), s.fat)
      GLES30.glUniform4fv(p.at("uPts[0]"), ArrowPaths.POINTS, c.points, 0)
      GLES30.glUniform2fv(p.at("uTan[0]"), ArrowPaths.POINTS, c.tangents, 0)
      drawQuad()
    }
  }

  private fun drawField(list: List<EffectArrow>, info: EffectInfo, p: Program, t: Float, w: Int, h: Int) {
    if (list.isEmpty()) return
    val f = piecesOf(list, info)
    val box = clip(f.box[0], f.box[1], f.box[2], f.box[3], w, h) ?: return
    // Arrows with other settings are drawn on their own; the shader mixes them by how much of a place is theirs.
    for (own in list.indices.groupBy { i -> list[i].let { listOf(it.dials, it.colors, it.shape.tone, it.motion, it.area?.id) } }.values) drawShare(list, own, f, info, p, t, w, h, box)
  }

  private fun drawShare(list: List<EffectArrow>, own: List<Int>, f: FieldPieces, info: EffectInfo, p: Program, t: Float, w: Int, h: Int, box: FloatArray) {
    val now = plan.moment(list[own[0]], 0, 1, t, seconds)
    use(p, w, h, box)
    common(p, list[own[0]], info, w, h, now.gain)
    GLES30.glUniform1f(p.at("uT"), now.t - floor(now.t))
    GLES30.glUniform1fv(p.at("uMine[0]"), ArrowPaths.MAX_PIECES, FloatArray(ArrowPaths.MAX_PIECES) { if (it < f.count && f.owner[it] in own) 1f else 0f }, 0)
    GLES30.glUniform4fv(p.at("uE0[0]"), ArrowPaths.MAX_PIECES, f.e0, 0)
    GLES30.glUniform4fv(p.at("uE1[0]"), ArrowPaths.MAX_PIECES, f.e1, 0)
    GLES30.glUniform1i(p.at("uECount"), f.count)
    GLES30.glUniform1f(p.at("uSize"), own.map { f.lengths[it] }.average().toFloat())
    drawQuad()
  }

  // Arrows are immutable, so their paths are worked out once and dropped when the arrow is gone.
  private var streakCache = HashMap<EffectArrow, List<Streak>>()
  private var pieceCache = HashMap<List<EffectArrow>, FieldPieces>()
  private var cachedFor: EffectPicture? = null
  private var plan = MotionPlan(emptyMap())
  private var seconds = 4
  private var crowd = 1f
  private fun streaksOf(a: EffectArrow, info: EffectInfo) = streakCache.getOrPut(a) { ArrowPaths.streaks(a, info, shown?.maps?.painted?.get(a.area?.id)) }
  private fun piecesOf(list: List<EffectArrow>, info: EffectInfo) = pieceCache.getOrPut(list) { ArrowPaths.pieces(list, info, shown?.outline) { shown?.maps?.painted?.get(it.area?.id) } }

  private fun trimCaches(arrows: List<EffectArrow>) {
    if (streakCache.size > arrows.size + 24) streakCache.keys.retainAll(arrows.toSet())
    // A brushed area's map may arrive a moment after its arrow, so nothing worked out without it may stay.
    if (cachedFor !== shown) {
      streakCache.keys.removeAll { it.area != null }
      pieceCache.clear()
    }
    if (pieceCache.size > 8) pieceCache.clear()
    cachedFor = shown
  }

  private fun pass(list: List<EffectArrow>, info: EffectInfo, kind: String, t: Float, w: Int, h: Int) {
    val p = program(info, kind) ?: return
    if (info.isField) drawField(list, info, p, t, w, h) else drawPaths(list, info, p, t, w, h)
  }

  /** Draws moment [t] (0..1 of a loop of [MotionPlan.seconds]) at [w] x [h] into [framebuffer] (0 = the current surface). */
  fun draw(picture: EffectPicture, arrows: List<EffectArrow>, t: Float, w: Int, h: Int, framebuffer: Int = 0) {
    show(picture)
    trimCaches(arrows)
    plan = picture.motion
    seconds = plan.seconds(arrows)
    val to = targets(w, h)
    GLES30.glViewport(0, 0, w, h)
    GLES30.glClearColor(0f, 0f, 0f, 0f)
    GLES30.glDisable(GLES30.GL_DEPTH_TEST)
    GLES30.glBindVertexArray(0)
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quad)
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
    val (over, under) = arrows.filter { it.fx in infos }.partition { it.shape.over != 0 }
    if (over.isNotEmpty() && under.isNotEmpty()) {
      drawLayer(photoTex, under, t, w, h, to.under.framebuffer, flip = 1f)
      drawLayer(to.under.texture, over, t, w, h, framebuffer, flip = -1f)
    } else drawLayer(photoTex, over + under, t, w, h, framebuffer, flip = -1f)
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
  }

  /** [arrows] over the picture in [source]: the photo, or the photo with the effects below already on it. */
  private fun drawLayer(source: Int, arrows: List<EffectArrow>, t: Float, w: Int, h: Int, framebuffer: Int, flip: Float) {
    val to = targets(w, h)
    val groups = arrows.groupBy { it.fx }.map { (id, l) -> infos.getValue(id) to l }
    bind(0, source)
    bind(1, outlineTex)
    bind(2, 0)
    into(to.bend.framebuffer, clear = true)
    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
    for ((info, l) in groups) pass(l, info, "warp", t, w, h)

    GLES30.glDisable(GLES30.GL_BLEND)
    into(to.picture.framebuffer)
    bind(2, to.bend.texture)
    use(base, w, h)
    drawQuad()

    bind(0, to.picture.texture)
    into(to.light.framebuffer, clear = true)
    GLES30.glEnable(GLES30.GL_BLEND)
    for ((info, l) in groups) {
      if (program(info, "paint") == null) continue
      bind(2, to.bend.texture)
      // Arrows of one effect join by "brightest wins", so crossing flames become one flame and never a white blot.
      if (l.size > 1 || (!info.isField && streaksOf(l[0], info).size > 1)) {
        into(to.one.framebuffer, clear = true)
        if (info.isField) GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE) else GLES30.glBlendEquation(GLES30.GL_MAX)
        pass(l, info, "paint", t, w, h)
        GLES30.glBlendEquation(GLES30.GL_FUNC_ADD)
        into(to.light.framebuffer)
        bind(2, to.one.texture)
        screenBlend()
        use(screen, w, h)
        drawQuad()
      } else {
        into(to.light.framebuffer)
        screenBlend()
        pass(l, info, "paint", t, w, h)
      }
    }
    GLES30.glDisable(GLES30.GL_BLEND)
    into(framebuffer)
    bind(2, to.light.texture)
    use(join, w, h, flip = flip)
    drawQuad()
  }

  private fun screenBlend() =
    GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_COLOR, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)

  fun release() {
    dropTargets()
    Gl.deleteTexture(photoTex)
    Gl.deleteTexture(outlineTex)
    eraserTex.values.forEach(Gl::deleteTexture)
    (programs.values.filterNotNull() + listOf(base, join, screen)).forEach { GLES30.glDeleteProgram(it.id) }
    GLES30.glDeleteBuffers(1, intArrayOf(quad), 0)
  }

  private companion object {
    const val TAG = "LwmEffects"
    fun floats(a: FloatArray) = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a).position(0) }
  }
}
