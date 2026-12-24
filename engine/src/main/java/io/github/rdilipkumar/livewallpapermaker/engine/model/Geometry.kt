package io.github.rdilipkumar.livewallpapermaker.engine.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where a layer is drawn: centre, size and rotation in screen pixels (y grows downwards). */
data class Pose(
  val cx: Float,
  val cy: Float,
  val width: Float,
  val height: Float,
  val rotation: Float,
  val opacity: Float,
)

/**
 * Inputs that move layers.
 * [swipe] is the launcher's page offset (0 = first page, 1 = last, 0.5 = middle).
 * [tiltX]/[tiltY] are -1..1 (phone tilted fully left/up .. right/down).
 */
data class MotionInput(
  val timeSec: Float = 0f,
  val swipe: Float = 0.5f,
  val tiltX: Float = 0f,
  val tiltY: Float = 0f,
  /** Time of day in hours (0..24), for time-of-day reactions. */
  val hour: Float = 12f,
)

object Geometry {

  fun fitSize(fit: Fit, contentW: Float, contentH: Float, screenW: Float, screenH: Float): Pair<Float, Float> {
    if (contentW <= 0f || contentH <= 0f) return screenW to screenH
    return when (fit) {
      Fit.COVER -> {
        val s = max(screenW / contentW, screenH / contentH)
        contentW * s to contentH * s
      }
      Fit.CONTAIN, Fit.BLUR_FILL -> {
        val s = min(screenW / contentW, screenH / contentH)
        contentW * s to contentH * s
      }
      Fit.STRETCH -> screenW to screenH
    }
  }

  /** Cover layers grow just enough that swipe/tilt movement never shows their edges. */
  fun overscan(layer: Layer): Float =
    if (layer.type == LayerType.MEDIA && layer.edges == EdgeMode.MIRROR) 1f
    else if (layer.fit == Fit.COVER || layer.type == LayerType.GRADIENT) {
      1f + abs(layer.motion.swipeDepth) + 2f * abs(layer.motion.tiltDepth)
    } else 1f

  /**
   * For "keep size" layers: how much bigger than the picture to draw (x, y; 1 = exactly the picture), so the
   * mirrored strip covers everything parallax and motion can uncover. At most 2 (one mirror on each side).
   */
  fun edgeExtension(layer: Layer, pose: Pose, screenW: Float, screenH: Float): Pair<Float, Float> {
    if (layer.type != LayerType.MEDIA || layer.edges != EdgeMode.MIRROR || layer.fit != Fit.COVER) return 1f to 1f
    val m = layer.motion
    var extra = if (m.preset != MotionPreset.NONE) 0.06f else 0f
    if (m.keyframes.isNotEmpty() || layer.reactions.isNotEmpty()) extra += 0.1f
    val mx = (0.5f * abs(m.swipeDepth) + abs(m.tiltDepth) + extra) * screenW
    val my = (abs(m.tiltDepth) + extra) * screenH
    if (mx <= 0f && my <= 0f) return 1f to 1f
    val sx = (1f + 2f * mx / max(1f, pose.width)).coerceAtMost(2f)
    val sy = (1f + 2f * my / max(1f, pose.height)).coerceAtMost(2f)
    return sx to sy
  }

  /** Size of the layer's content before fitting. Gradients and particles fill the screen. */
  fun pose(
    layer: Layer,
    contentW: Float,
    contentH: Float,
    screenW: Float,
    screenH: Float,
    input: MotionInput,
  ): Pose {
    val (fw, fh) = when (layer.type) {
      LayerType.GRADIENT, LayerType.PARTICLES -> screenW to screenH
      LayerType.TEXT -> contentW to contentH
      LayerType.MEDIA -> fitSize(layer.fit, contentW * layer.crop.width, contentH * layer.crop.height, screenW, screenH)
    }
    val t = layer.transform
    var cx = screenW / 2f + t.x * screenW
    var cy = screenH / 2f + t.y * screenH
    var scale = t.scale * overscan(layer)
    var rotation = t.rotation
    var opacity = t.opacity

    val m = layer.motion
    cx += (0.5f - input.swipe) * m.swipeDepth * screenW
    cx += input.tiltX * m.tiltDepth * screenW
    cy += input.tiltY * m.tiltDepth * screenH

    val p = presetOffsets(m.preset, m.presetAmount, m.presetPeriodSec, input.timeSec, m.presetReverse)
    cx += p.dx * screenW
    cy += p.dy * screenH
    scale *= p.scale
    rotation += p.rotation
    opacity *= p.opacity

    for (track in m.keyframes) {
      val v = evaluate(track, input.timeSec) ?: continue
      when (track.property) {
        AnimProperty.X -> cx += v * screenW
        AnimProperty.Y -> cy += v * screenH
        AnimProperty.SCALE -> scale *= v
        AnimProperty.ROTATION -> rotation += v
        AnimProperty.OPACITY -> opacity *= v
      }
    }
    for (r in layer.reactions) {
      val v = react(r, input)
      when (r.output) {
        ReactOutput.OPACITY -> opacity *= v
        ReactOutput.SIZE -> scale *= max(0.01f, v)
        ReactOutput.TURN -> rotation += v
        ReactOutput.MOVE_X -> cx += v * screenW
        ReactOutput.MOVE_Y -> cy += v * screenH
        else -> Unit
      }
    }
    return Pose(cx, cy, fw * scale * t.stretchX, fh * scale * t.stretchY, rotation, opacity.coerceIn(0f, 1f))
  }

  fun inputValue(i: ReactInput, input: MotionInput): Float = when (i) {
    ReactInput.TILT_SIDE -> input.tiltX
    ReactInput.TILT_FORWARD -> input.tiltY
    ReactInput.SWIPE -> input.swipe
    ReactInput.TIME_OF_DAY -> input.hour
  }

  /** The reaction's output value for this input. */
  fun react(r: Reaction, input: MotionInput): Float {
    val v = inputValue(r.input, input)
    val span = r.inTo - r.inFrom
    val t = if (abs(span) < 1e-4f) (if (v >= r.inTo) 1f else 0f) else ((v - r.inFrom) / span).coerceIn(0f, 1f)
    val e = ease(r.easing, t)
    return r.outFrom + (r.outTo - r.outFrom) * e
  }

  /** The layer's effects with its reactions applied (blur, brightness, hue, saturation). */
  fun reactedEffects(layer: Layer, input: MotionInput): Effects {
    if (layer.reactions.none { it.output in EFFECT_OUTPUTS }) return layer.effects
    var e = layer.effects
    for (r in layer.reactions) {
      val v = react(r, input)
      e = when (r.output) {
        ReactOutput.BLUR -> e.copy(blur = (e.blur + v).coerceIn(0f, 1f))
        ReactOutput.BRIGHTNESS -> e.copy(brightness = (e.brightness + v).coerceIn(-1f, 1f))
        ReactOutput.HUE -> e.copy(hue = e.hue + v)
        ReactOutput.SATURATION -> e.copy(saturation = (e.saturation * v).coerceIn(0f, 3f))
        else -> e
      }
    }
    return e
  }

  private val EFFECT_OUTPUTS = setOf(ReactOutput.BLUR, ReactOutput.BRIGHTNESS, ReactOutput.HUE, ReactOutput.SATURATION)

  data class PresetOffsets(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val opacity: Float = 1f,
  )

  fun presetOffsets(preset: MotionPreset, amount: Float, periodSec: Float, timeSec: Float, reverse: Boolean = false): PresetOffsets {
    if (preset == MotionPreset.NONE) return PresetOffsets()
    val period = max(0.5f, periodSec)
    val a = amount.coerceIn(0f, 1f)
    val phase = (2.0 * PI * timeSec / period).toFloat()
    val wave = sin(phase)
    val rise = 0.5f - 0.5f * cos(phase) // 0 → 1 → 0, smooth at both ends
    return when (preset) {
      MotionPreset.NONE -> PresetOffsets()
      MotionPreset.KEN_BURNS -> PresetOffsets(
        dx = 0.04f * a * sin(phase * 0.5f),
        dy = 0.02f * a * wave,
        scale = 1f + 0.18f * a * rise,
      )
      MotionPreset.FLOAT -> PresetOffsets(dy = 0.025f * a * wave)
      MotionPreset.PULSE -> PresetOffsets(scale = 1f + 0.06f * a * wave)
      MotionPreset.SWAY -> PresetOffsets(rotation = 10f * a * wave)
      MotionPreset.SPIN -> PresetOffsets(rotation = 360f * (timeSec / period) * (if (reverse) -1f else 1f))
      MotionPreset.BREATHE -> PresetOffsets(opacity = 1f - 0.7f * a * rise)
      MotionPreset.DRIFT -> PresetOffsets(
        dx = 0.05f * a * wave,
        dy = 0.035f * a * sin(phase * 0.77f + 1.3f),
      )
    }
  }

  fun ease(easing: Easing, t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return when (easing) {
      Easing.LINEAR -> x
      Easing.EASE_IN -> x * x
      Easing.EASE_OUT -> 1f - (1f - x) * (1f - x)
      Easing.EASE_IN_OUT -> x * x * (3f - 2f * x)
    }
  }

  /** Value of a keyframe track at [timeSec], or null when the track has no keys. */
  fun evaluate(track: KeyframeTrack, timeSec: Float): Float? {
    val keys = track.keys.sortedBy { it.timeSec }
    if (keys.isEmpty()) return null
    if (keys.size == 1) return keys[0].value
    val start = keys.first().timeSec
    val length = keys.last().timeSec - start
    if (length <= 0f) return keys.last().value
    val local = timeSec - start
    val t = when (track.loop) {
      LoopMode.ONCE -> local.coerceIn(0f, length)
      LoopMode.LOOP -> positiveMod(local, length)
      LoopMode.PING_PONG -> {
        val m = positiveMod(local, 2f * length)
        if (m <= length) m else 2f * length - m
      }
    } + start
    val i = keys.indexOfLast { it.timeSec <= t }.coerceIn(0, keys.size - 2)
    val a = keys[i]
    val b = keys[i + 1]
    val span = b.timeSec - a.timeSec
    val f = if (span <= 0f) 1f else ease(track.easing, (t - a.timeSec) / span)
    return a.value + (b.value - a.value) * f
  }

  fun positiveMod(x: Float, m: Float): Float {
    val r = x % m
    return if (r < 0f) r + m else r
  }

  /** True when [px],[py] falls inside the rotated rectangle of [pose]. */
  fun hitTest(pose: Pose, px: Float, py: Float): Boolean {
    val rad = Math.toRadians(-pose.rotation.toDouble())
    val dx = px - pose.cx
    val dy = py - pose.cy
    val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
    val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()
    return abs(lx) <= pose.width / 2f && abs(ly) <= pose.height / 2f
  }
}
