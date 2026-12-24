package io.github.rdilipkumar.livewallpapermaker.engine.render

import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene

/**
 * Which video player each layer uses. Copies of a clip at the same speed share one player (phones have few
 * decoders); a copy at another speed gets its own.
 */
internal object VideoSharing {
  data class Use(val layerId: String, val key: String, val assetId: String, val speed: Float)

  fun plan(scene: Scene, project: Project): List<Use> {
    val speeds = HashMap<String, MutableList<Float>>()
    return scene.layers.mapNotNull { l ->
      if (!l.visible || l.type != LayerType.MEDIA) return@mapNotNull null
      val asset = project.asset(l.assetId)?.takeIf { it.kind == AssetKind.VIDEO } ?: return@mapNotNull null
      val speed = l.playbackSpeed.coerceIn(0.1f, 4f)
      val seen = speeds.getOrPut(asset.id) { ArrayList() }
      if (speed !in seen) seen += speed
      Use(l.id, "${scene.id}/${asset.id}#${seen.indexOf(speed)}", asset.id, speed)
    }
  }
}
