package io.github.rdilipkumar.livewallpapermaker.engine.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SandboxLogicTest {

  @Test
  fun tiltPicksScenesStepByStep() {
    val one = TiltSwitch(bothWays = false, angleDeg = 30f, softness = 0f)
    // 3 scenes: upright = first, 15° = second, 30°+ = third; tilting the other way counts the same.
    assertEquals(0 to 0f, SceneLogic.tiltPosition(one, 3, 0f))
    val (i15, k15) = SceneLogic.tiltPosition(one, 3, 15f)
    assertTrue(i15 == 1 && k15 == 0f || i15 == 0 && k15 == 1f)
    val (i30, k30) = SceneLogic.tiltPosition(one, 3, -40f)
    assertEquals(1, i30); assertEquals(1f, k30, 1e-4f)
    // Halfway between two steps with full blend is a 50/50 mix.
    val soft = one.copy(softness = 1f)
    assertEquals(0.5f, SceneLogic.tiltPosition(soft, 3, 7.5f).second, 1e-3f)
    // Both ways: full left = first, upright = middle, full right = last.
    val both = TiltSwitch(bothWays = true, angleDeg = 30f, softness = 0f)
    assertEquals(0 to 0f, SceneLogic.tiltPosition(both, 3, -30f))
    assertEquals(1f, SceneLogic.tiltPosition(both, 3, 30f).second, 1e-4f)
    assertEquals(0 to 0f, SceneLogic.tiltPosition(both, 1, 20f))
  }

  @Test
  fun reactionsMapInputToOutput() {
    val r = Reaction(ReactInput.TILT_SIDE, ReactOutput.OPACITY, 0f, 1f, 0f, 1f, Easing.LINEAR)
    assertEquals(0f, Geometry.react(r, MotionInput(tiltX = -0.5f)), 1e-4f) // before the range: start value
    assertEquals(0.5f, Geometry.react(r, MotionInput(tiltX = 0.5f)), 1e-4f)
    assertEquals(1f, Geometry.react(r, MotionInput(tiltX = 1f)), 1e-4f)
    // Turn, size and opacity land in the pose; blur lands in the effects.
    val layer = Layer(
      "l", type = LayerType.GRADIENT,
      reactions = listOf(
        r,
        Reaction(ReactInput.SWIPE, ReactOutput.TURN, 0f, 1f, 0f, 90f, Easing.LINEAR),
        Reaction(ReactInput.TIME_OF_DAY, ReactOutput.BLUR, 18f, 20f, 0f, 0.6f, Easing.LINEAR),
      ),
    )
    val pose = Geometry.pose(layer, 100f, 100f, 100f, 100f, MotionInput(tiltX = 0.5f, swipe = 1f, hour = 19f))
    assertEquals(0.5f, pose.opacity, 1e-4f)
    assertEquals(90f, pose.rotation, 1e-3f)
    assertEquals(0.3f, Geometry.reactedEffects(layer, MotionInput(hour = 19f)).blur, 1e-3f)
  }

  @Test
  fun keepSizeLayersDoNotZoom() {
    val depth = Motion(swipeDepth = 0.1f, tiltDepth = 0.05f)
    val zoom = Layer("a", assetId = "x", motion = depth)
    val keep = zoom.copy(edges = EdgeMode.MIRROR)
    assertEquals(1.2f, Geometry.overscan(zoom), 1e-4f)
    assertEquals(1f, Geometry.overscan(keep), 1e-4f)
    val pose = Geometry.pose(keep, 1080f, 2400f, 1080f, 2400f, MotionInput())
    assertEquals(1080f, pose.width, 0.5f) // exactly the screen, no zoom
    val (sx, sy) = Geometry.edgeExtension(keep, pose, 1080f, 2400f)
    assertTrue(sx > 1f && sx <= 2f && sy > 1f)
    assertEquals(1f to 1f, Geometry.edgeExtension(zoom, pose, 1080f, 2400f))
  }

  @Test
  fun onlySwipeDepthOrASwipeReactionMakesSwipesMatter() {
    fun project(layer: Layer) = Project("p", scenes = listOf(Scene("s", layers = listOf(layer))))
    val plain = Layer("l", motion = Motion(tiltDepth = 0.1f))
    val deep = plain.copy(motion = Motion(swipeDepth = 0.05f))
    assertEquals(false, SceneLogic.usesSwipe(project(plain)))
    assertEquals(true, SceneLogic.usesSwipe(project(deep)))
    assertEquals(false, SceneLogic.usesSwipe(project(deep.copy(visible = false))))
    assertEquals(true, SceneLogic.usesSwipe(project(plain.copy(reactions = listOf(Reaction(input = ReactInput.SWIPE))))))
  }

  @Test
  fun newFieldsHaveSafeDefaults() {
    // A 1.2 project file without the sandbox fields still loads, with everything off.
    val json = """{"id":"p","scenes":[{"id":"s","layers":[{"id":"l"}]}]}"""
    val p = ProjectJson.decode(json)
    val l = p.scenes[0].layers[0]
    assertEquals(EdgeMode.ZOOM, l.edges)
    assertTrue(l.reactions.isEmpty() && l.live.isEmpty())
    assertEquals(null, p.switching.byTilt)
    assertEquals(Energy.BALANCED, p.settings.energy)
    val back = ProjectJson.decode(ProjectJson.encode(p.copy(switching = SceneSwitching(byTilt = TiltSwitch(bothWays = true)))))
    assertEquals(true, back.switching.byTilt?.bothWays)
  }
}
