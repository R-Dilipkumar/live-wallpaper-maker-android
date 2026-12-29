package io.github.rdilipkumar.livewallpapermaker.ui.effects

import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectArrow
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectInfo
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectPicture
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectRenderer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** What the preview should show; replaced as a whole so the drawing thread never sees half a change. */
class PreviewFrame(val picture: EffectPicture, val arrows: List<EffectArrow>)

/** Live picture of the effects. Draws smaller than the screen when the phone can't keep up; saved loops are always full size. */
class EffectPreview(
  context: Context,
  private val effects: List<EffectInfo>,
  private val onSpeed: (String) -> Unit,
  private val onBroken: (EffectInfo) -> Unit,
  private val onFailed: (String) -> Unit,
) : GLSurfaceView(context), GLSurfaceView.Renderer {
  @Volatile var frame: PreviewFrame? = null
  private val main = Handler(Looper.getMainLooper())
  private var renderer: EffectRenderer? = null
  private var quality = 0
  private var width = 1
  private var height = 1
  private var since = 0L
  private var drawn = 0
  private var slow = 0
  private var clock = 0L
  private var lastReal = 0L

  init {
    setEGLContextClientVersion(3)
    setRenderer(this)
  }

  /** Buffer size for the current quality; the system stretches it to the view. */
  fun fitTo(photoW: Int, photoH: Int) {
    val s = min(1f, QUALITIES[quality].toFloat() / min(photoW, photoH))
    holder.setFixedSize((photoW * s).roundToInt(), (photoH * s).roundToInt())
  }

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    // The old context is gone together with everything made in it.
    renderer = try {
      EffectRenderer(context.assets, effects) { broken -> main.post { onBroken(broken) } }
    } catch (e: IllegalStateException) {
      Log.e(TAG, "Effects can't be drawn here", e)
      main.post { onFailed(e.message ?: "This phone can't draw these effects") }
      null
    }
  }

  override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
    width = w
    height = h
    since = 0
  }

  override fun onDrawFrame(gl: GL10?) {
    val f = frame ?: return
    val loop = f.picture.motion.seconds(f.arrows) * 1_000_000_000L
    renderer?.draw(f.picture, f.arrows, evenTime() % loop / loop.toFloat(), width, height) ?: return
    val now = SystemClock.uptimeMillis()
    drawn++
    if (since == 0L) {
      since = now
      drawn = 0
    } else if (now - since >= 1000) {
      val fps = (drawn * 1000f / (now - since)).roundToInt()
      since = now
      drawn = 0
      slow = if (fps < SLOW_FPS) slow + 1 else 0
      val lower = slow >= 3 && quality < QUALITIES.lastIndex
      if (lower) slow = 0
      main.post {
        onSpeed("$fps frames a second, $width x $height")
        if (lower) {
          quality++
          fitTo(f.picture.photo.width, f.picture.photo.height)
        }
      }
    }
  }

  /**
   * Time that moves in whole screen refreshes. The moment a frame happens to be drawn wobbles by some milliseconds, and
   * using it directly shows as stutter although every frame arrives.
   */
  private fun evenTime(): Long {
    val real = System.nanoTime()
    val refresh = (1_000_000_000L / (display?.refreshRate ?: 60f)).toLong()
    clock += max(1L, (real - lastReal + refresh / 2) / refresh) * refresh
    lastReal = real
    if (abs(clock - real) > 3 * refresh) clock = real
    return clock
  }

  private companion object {
    const val TAG = "LwmEffects"
    const val SLOW_FPS = 34
    val QUALITIES = intArrayOf(720, 540, 360)
  }
}
