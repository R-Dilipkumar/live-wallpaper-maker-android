package io.github.rdilipkumar.livewallpapermaker.engine.render

/** Something that ends up as a GL texture: an image, a playing video or rendered text. */
internal interface FrameSource {
  val texture: Int
  val oes: Boolean
  val texMatrix: FloatArray
  val width: Int
  val height: Int

  /** Goes up every time the picture changes (used to refresh cached blurs). */
  val frameCounter: Long

  /** There is a picture to draw. */
  val ready: Boolean

  /** Loading is over: there is a picture, or there won't be one for now. */
  val settled: Boolean
  fun release()
}
