package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.content.Context
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import java.io.File

/** Text drawn once into a texture; re-drawn when a {time}/{date} token changes. */
internal class TextSource(
  private val context: Context,
  private var spec: TextSpec,
  private var screenH: Int,
  private val fontFile: (String) -> File?,
) : FrameSource {
  override val oes = false
  override val texMatrix: FloatArray = Gl.FLIP_V
  override var texture = 0; private set
  override var width = 1; private set
  override var height = 1; private set
  override var frameCounter = 0L; private set
  override val ready get() = texture != 0
  override val settled = true
  private var rendered: String? = null
  private var renderedMinute = -1L

  val hasClockTokens: Boolean get() = TextRenderer.TOKENS.any { spec.text.contains(it) }

  fun update(newSpec: TextSpec, newScreenH: Int) {
    if (newSpec != spec || newScreenH != screenH) {
      spec = newSpec
      screenH = newScreenH
      rendered = null
    }
  }

  /**
   * Re-renders if the visible text changed. Returns true when the texture changed. Live words only change with
   * the minute, so they are looked at once per minute unless [force] is set (12/24 h or time zone may have changed).
   */
  fun refresh(nowMs: Long, force: Boolean = false): Boolean {
    val minute = nowMs / 60_000L
    if (!force && rendered != null && minute == renderedMinute) return false
    renderedMinute = minute
    val text = TextRenderer.format(context, spec.text, nowMs)
    if (text == rendered) return false
    rendered = text
    val bmp = TextRenderer.render(spec, screenH, text, spec.fontAsset?.let(fontFile))
    texture = Gl.uploadBitmap(bmp, texture)
    width = bmp.width
    height = bmp.height
    bmp.recycle()
    frameCounter++
    return true
  }

  override fun release() {
    Gl.deleteTexture(texture)
    texture = 0
  }
}
