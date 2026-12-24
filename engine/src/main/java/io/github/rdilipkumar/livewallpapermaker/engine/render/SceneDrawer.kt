package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.opengl.Matrix
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Gl
import io.github.rdilipkumar.livewallpapermaker.engine.model.Fit
import io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry
import io.github.rdilipkumar.livewallpapermaker.engine.model.GradientSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionInput
import io.github.rdilipkumar.livewallpapermaker.engine.model.ParticleSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Pose
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transform

/** Draws one scene's layers, bottom to top, into the painter's current target. */
internal class SceneDrawer(private val painter: Painter, private val sources: SourceStore) {
  private val blurCaches = HashMap<String, BlurCache>()

  fun draw(scene: Scene, project: Project, input: MotionInput, w: Int, h: Int) {
    painter.clear(scene.background)
    val wf = w.toFloat()
    val hf = h.toFloat()
    for (layer in scene.layers) {
      if (!layer.visible) continue
      when (layer.type) {
        LayerType.MEDIA -> drawMedia(scene, layer, project, input, wf, hf)
        LayerType.GRADIENT -> {
          val pose = Geometry.pose(layer, wf, hf, wf, hf, input)
          painter.drawGradient(layer.gradient ?: GradientSpec(), pose, input.timeSec, layer.blend, layer.mask, layer.maskFeather)
        }
        LayerType.PARTICLES -> {
          val pose = Geometry.pose(layer, wf, hf, wf, hf, input)
          val spec = layer.particles ?: ParticleSpec()
          val wind = if (spec.followTilt) (spec.wind + input.tiltX * 1.6f).coerceIn(-2f, 2f) else spec.wind
          painter.drawParticles(spec, pose, input.timeSec, layer.blend, h, wind)
        }
        LayerType.TEXT -> {
          val src = sources.text(scene, layer) ?: continue
          if (!src.ready) continue
          val pose = Geometry.pose(layer, src.width.toFloat(), src.height.toFloat(), wf, hf, input)
          drawSource("${scene.id}/${layer.id}", src, layer, pose, input)
        }
      }
    }
  }

  private fun drawMedia(scene: Scene, layer: Layer, project: Project, input: MotionInput, w: Float, h: Float) {
    val asset = project.asset(layer.assetId) ?: return
    val src = sources.media(scene, layer, asset) ?: return
    if (src is StickerSource) src.setTime((input.timeSec * 1000f * layer.playbackSpeed).toLong())
    if (!src.ready || src.texture == 0) return
    val cw = src.width.toFloat()
    val ch = src.height.toFloat()
    if (layer.fit == Fit.BLUR_FILL) {
      val bgLayer = layer.copy(fit = Fit.COVER, transform = Transform(opacity = layer.transform.opacity))
      val bgPose = Geometry.pose(bgLayer, cw, ch, w, h, input)
      val tex = blurred("${scene.id}/${layer.id}#bg", src, 0.85f, every = BAND_BLUR_EVERY)
      painter.drawTexture(tex, false, cropped(Gl.IDENTITY, layer), bgPose, layer.effects, input.timeSec, layer.blend, extraBrightness = -0.05f)
    }
    val pose = Geometry.pose(layer, cw, ch, w, h, input)
    drawSource("${scene.id}/${layer.id}", src, layer, pose, input, Geometry.edgeExtension(layer, pose, w, h), sources.live(scene, layer))
  }

  private fun drawSource(
    key: String, src: FrameSource, layer: Layer, pose: Pose, input: MotionInput,
    ext: Pair<Float, Float> = 1f to 1f,
    live: LiveMap? = null,
  ) {
    val e = Geometry.reactedEffects(layer, input)
    // Tilting moves the shadow the other way, like a light hanging above the phone.
    val follow = e.shadow > 0f && e.shadowFollowsTilt
    val sx = if (follow) -input.tiltX * 28f * painter.pxScale else 0f
    val sy = if (follow) -input.tiltY * 28f * painter.pxScale else 0f
    val blurredTex = if (e.blur > 0.01f) blurred(key, src, e.blur) else 0
    val plain = blurredTex == 0
    painter.drawTexture(
      if (plain) src.texture else blurredTex, plain && src.oes, cropped(if (plain) src.texMatrix else Gl.IDENTITY, layer),
      pose, e, input.timeSec, layer.blend,
      mask = layer.mask, feather = layer.maskFeather,
      shadowShiftX = sx, shadowShiftY = sy,
      uvScaleX = ext.first, uvScaleY = ext.second,
      live = live, liveAreas = layer.live,
    )
  }

  private val cropMatrix = FloatArray(16)

  /** The texture matrix for only the part of the picture the layer shows. In it, v runs upwards. */
  private fun cropped(whole: FloatArray, layer: Layer): FloatArray {
    val c = layer.crop
    if (c.isWhole || layer.type != LayerType.MEDIA) return whole
    Matrix.translateM(cropMatrix, 0, whole, 0, c.left, 1f - c.top - c.height, 0f)
    Matrix.scaleM(cropMatrix, 0, c.width, c.height, 1f)
    return cropMatrix
  }

  /** [every]: a moving picture is blurred again only after this many new frames. */
  private fun blurred(key: String, src: FrameSource, amount: Float, every: Int = 1): Int {
    val cache = blurCaches.getOrPut(key) { BlurCache() }
    if (cache.texture == 0 || src.frameCounter - cache.sourceFrame >= every || src.frameCounter < cache.sourceFrame || cache.amount != amount) {
      cache.texture = painter.blurInto(cache, src.texture, src.oes, src.texMatrix, src.width, src.height, amount)
      cache.sourceFrame = src.frameCounter
      cache.amount = amount
    }
    return cache.texture
  }

  private companion object {
    /** The bands around a whole picture are too soft for anyone to see them lag by two frames. */
    const val BAND_BLUR_EVERY = 3
  }

  /** Frees blur buffers of layers that are no longer on screen. */
  fun retainBlurs(sceneIds: Set<String>) {
    val drop = blurCaches.keys.filter { it.substringBefore('/') !in sceneIds }
    drop.forEach { blurCaches.remove(it)?.release() }
  }

  fun release() {
    blurCaches.values.forEach { it.release() }
    blurCaches.clear()
  }
}
