package io.github.rdilipkumar.livewallpapermaker.engine.render

import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VideoSharingTest {
  private val project = Project("p", assets = listOf(Asset("v", AssetKind.VIDEO, "v.mp4", 1, 1), Asset("i", AssetKind.IMAGE, "i.jpg", 1, 1)))
  private fun plan(vararg layers: Layer) = VideoSharing.plan(Scene("s", layers = layers.toList()), project)

  @Test
  fun copiesAtOneSpeedShareAPlayer() {
    val uses = plan(Layer("a", assetId = "v"), Layer("i", assetId = "i"), Layer("b", assetId = "v"), Layer("hidden", assetId = "v", visible = false))
    assertEquals(listOf("a", "b"), uses.map { it.layerId })
    assertEquals(uses[0].key, uses[1].key)
  }

  @Test
  fun copiesAtDifferentSpeedsGetTheirOwn() {
    val (a, b) = plan(Layer("a", assetId = "v"), Layer("b", assetId = "v", playbackSpeed = 2f))
    assertNotEquals(a.key, b.key)
    assertEquals(2f, b.speed)
  }

  @Test
  fun movingTheSpeedSliderKeepsThePlayer() {
    assertEquals(plan(Layer("a", assetId = "v"))[0].key, plan(Layer("a", assetId = "v", playbackSpeed = 1.7f))[0].key)
  }
}
