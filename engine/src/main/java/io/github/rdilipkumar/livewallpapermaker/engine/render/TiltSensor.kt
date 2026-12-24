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
 * Uses the game rotation vector (gyro + accelerometer, no compass) at ~100 Hz, drops to ~15 Hz once the phone has
 * lain still for a few seconds, and runs only while registered.
 */
internal class TiltSensor(context: Context, private val handler: Handler, private val onChange: () -> Unit) :
  SensorEventListener {
  private val manager = context.getSystemService(SensorManager::class.java)
  private val sensor: Sensor? = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    ?: manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

  /** -1..1 (full movement at [MAX_ANGLE]). */
  var x = 0f; private set
  var y = 0f; private set

  /** Sideways / forward tilt from the rest pose, in degrees (not clamped). */
  var degX = 0f; private set
  var degY = 0f; private set

  /** Slowly re-centre on how the phone is held. Off for "tilt to switch scenes", so a held angle stays put. */
  var follow = true

  /** Read the sensor less often to save battery. */
  var lowRate = false

  private var running = false
  private var sampleUs = 0
  private var lastMovedAt = 0L
  private var lastSampleAt = 0L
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
    lastMovedAt = 0L
    lastSampleAt = 0L
    fx.reset(); fy.reset()
    sampleAt(movingRate)
  }

  private val movingRate: Int get() = if (lowRate) SAMPLE_US_LOW else SAMPLE_US

  private fun sampleAt(us: Int) {
    if (sampleUs == us) return
    if (sampleUs != 0) manager?.unregisterListener(this)
    sampleUs = us
    manager?.registerListener(this, sensor, us, handler)
  }

  fun stop() {
    if (!running) return
    running = false
    sampleUs = 0
    manager?.unregisterListener(this)
  }

  override fun onSensorChanged(event: SensorEvent) {
    if (!running) return // delivered just after stopping
    val sinceLast = if (lastSampleAt == 0L) 0f else ((event.timestamp - lastSampleAt) / 1e9f).coerceIn(0f, 0.2f)
    lastSampleAt = event.timestamp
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
      val k = 1f - exp(-sinceLast / FOLLOW_SEC)
      for (i in 0 until 4) ref[i] += (cur[i] * sign - ref[i]) * k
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
    if (moved || lastMovedAt == 0L) lastMovedAt = event.timestamp
    sampleAt(if (event.timestamp - lastMovedAt > STILL_AFTER_NS) SAMPLE_US_STILL else movingRate)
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
    const val FOLLOW_SEC = 5f // re-centres over about this long
    const val SAMPLE_US = 10_000
    const val SAMPLE_US_LOW = 25_000
    const val SAMPLE_US_STILL = 66_000
    const val STILL_AFTER_NS = 3_000_000_000L
    const val RAD = (180.0 / PI).toFloat()
  }
}
