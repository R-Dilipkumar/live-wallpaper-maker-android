package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Phone tilt relative to how it is usually held. Unless [follow] is off, the "rest" pose slowly follows the
 * phone, so the wallpaper re-centres a few seconds after the user changes how they hold it.
 * Uses the game rotation vector (gyro + accelerometer, no compass) at ~100 Hz, and runs only while registered.
 */
internal class TiltSensor(context: Context, private val handler: Handler, private val onChange: () -> Unit) :
  SensorEventListener {
  private val manager = context.getSystemService(SensorManager::class.java)
  private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    ?: manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

  val available: Boolean get() = sensor != null

  /** -1..1 (full movement at [MAX_ANGLE]). */
  var x = 0f; private set
  var y = 0f; private set

  /** Sideways / forward tilt from the rest pose, in degrees (not clamped). */
  var degX = 0f; private set
  var degY = 0f; private set

  /** Slowly re-centre on how the phone is held. Off for "tilt to switch scenes", so a held angle stays put. */
  var follow = true

  /** Read the sensor less often to save battery (takes effect on the next start). */
  var lowRate = false

  private var running = false
  private var hasRef = false
  private val ref = FloatArray(4)
  private val cur = FloatArray(4)
  private val rCur = FloatArray(9)
  private val rRef = FloatArray(9)
  private val change = FloatArray(3)
  private val fx = OneEuro()
  private val fy = OneEuro()

  fun start() {
    if (running || sensor == null) return
    running = true
    hasRef = false
    fx.reset(); fy.reset()
    manager?.registerListener(this, sensor, if (lowRate) SAMPLE_US_LOW else SAMPLE_US, handler)
  }

  fun stop() {
    if (!running) return
    running = false
    manager?.unregisterListener(this)
  }

  /** Lets the editor fake a tilt without the sensor. */
  fun setManual(tx: Float, ty: Float) {
    x = tx.coerceIn(-1f, 1f)
    y = ty.coerceIn(-1f, 1f)
  }

  override fun onSensorChanged(event: SensorEvent) {
    val v = event.values
    cur[0] = v[0]
    cur[1] = v[1]
    cur[2] = v[2]
    cur[3] = if (v.size > 3) v[3] else sqrt(maxOf(0f, 1f - v[0] * v[0] - v[1] * v[1] - v[2] * v[2]))
    if (!hasRef) {
      cur.copyInto(ref)
      hasRef = true
    } else if (follow) {
      // Follow the current pose slowly (normalised lerp of quaternions, same hemisphere).
      val dot = ref[0] * cur[0] + ref[1] * cur[1] + ref[2] * cur[2] + ref[3] * cur[3]
      val sign = if (dot < 0f) -1f else 1f
      for (i in 0 until 4) ref[i] += (cur[i] * sign - ref[i]) * FOLLOW
      val n = sqrt(ref[0] * ref[0] + ref[1] * ref[1] + ref[2] * ref[2] + ref[3] * ref[3])
      if (n > 0f) for (i in 0 until 4) ref[i] /= n
    }
    SensorManager.getRotationMatrixFromVector(rCur, cur)
    SensorManager.getRotationMatrixFromVector(rRef, ref)
    SensorManager.getAngleChange(change, rCur, rRef)
    val t = event.timestamp / 1e9
    // Smoothing that adapts to speed: steady when still (no jitter), quick when moving (little lag).
    val ax = fx.filter(change[2], t)
    val ay = fy.filter(-change[1], t)
    val nx = (ax / MAX_ANGLE).coerceIn(-1f, 1f)
    val ny = (ay / MAX_ANGLE).coerceIn(-1f, 1f)
    val moved = abs(nx - x) > 0.0015f || abs(ny - y) > 0.0015f || abs(ax * RAD - degX) > 0.15f
    x = nx
    y = ny
    degX = ax * RAD
    degY = ay * RAD
    if (moved) onChange()
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

  /** The "1€ filter" (Casiez et al.): a low-pass whose cut-off rises with speed. */
  private class OneEuro(val minCutoff: Float = 1.2f, val beta: Float = 0.9f, val dCutoff: Float = 1f) {
    private var last = 0f
    private var lastD = 0f
    private var lastT = -1.0

    fun reset() { lastT = -1.0 }

    private fun alpha(cutoff: Float, dt: Float): Float = 1f - exp(-2f * PI.toFloat() * cutoff * dt)

    fun filter(value: Float, t: Double): Float {
      if (lastT < 0) {
        lastT = t; last = value; lastD = 0f
        return value
      }
      val dt = (t - lastT).toFloat().coerceIn(0.001f, 0.1f)
      lastT = t
      val d = (value - last) / dt
      lastD += (d - lastD) * alpha(dCutoff, dt)
      val cutoff = minCutoff + beta * abs(lastD)
      last += (value - last) * alpha(cutoff, dt)
      return last
    }
  }

  private companion object {
    const val MAX_ANGLE = 0.42f // ~24 degrees of tilt = full movement
    const val FOLLOW = 0.002f // per sample at ~100 Hz: re-centres over ~5 s
    const val SAMPLE_US = 10_000
    const val SAMPLE_US_LOW = 25_000
    const val RAD = (180.0 / PI).toFloat()
  }
}
