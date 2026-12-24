package io.github.rdilipkumar.livewallpapermaker.engine

import io.github.rdilipkumar.livewallpapermaker.engine.model.Conditions
import io.github.rdilipkumar.livewallpapermaker.engine.model.GradientSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneSwitching
import io.github.rdilipkumar.livewallpapermaker.engine.model.ScreenFilter
import io.github.rdilipkumar.livewallpapermaker.engine.model.TiltSwitch
import io.github.rdilipkumar.livewallpapermaker.engine.model.TimeWindow
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transition
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneDirectorTest {
  private var now = Conditions()
  private val notLoaded = HashSet<String>()
  private val shown = ArrayList<String>()
  private val director = SceneDirector({ now }, { it.id !in notLoaded }, { shown += it })

  private fun scene(id: String, ms: Int = 200, change: (Scene) -> Scene = { it }) =
    change(Scene(id, layers = listOf(Layer("$id-l", type = LayerType.GRADIENT, gradient = GradientSpec())), transitionIn = Transition(TransitionType.CROSSFADE, ms)))

  private fun play(ms: Int, tiltDeg: Float = 0f): StageView {
    var view = director.advance(tiltDeg)
    repeat(ms / 10) {
      director.clockMs += 10
      view = director.advance(tiltDeg)
    }
    return view
  }

  private fun one(view: StageView) = (view as StageView.One).scene.id

  @Test
  fun timerMovesOnAndWakesAStillWallpaper() {
    director.setProject(Project("p", scenes = listOf(scene("a"), scene("b")), switching = SceneSwitching(timerSec = 1)))
    assertEquals("a", one(director.advance(0f)))
    assertEquals(1000.0, director.nextEventInMs()!!, 0.01)
    assertTrue(play(1100) is StageView.Between)
    assertEquals("b", one(play(300)))
    assertEquals(listOf("b"), shown)
  }

  @Test
  fun waitsForTheNextSceneToLoadButNotForever() {
    director.setProject(Project("p", scenes = listOf(scene("a"), scene("b"))))
    notLoaded += "b"
    director.show("b", animate = true)
    assertEquals(listOf("a", "b"), director.scenesNeeded().map { it.id })
    assertEquals("a", one(play(1000)))
    assertTrue(play(1600) is StageView.Between)
    assertEquals("b", one(play(300)))
  }

  @Test
  fun introReturnsEvenWhenUnlockedAgainMeanwhile() {
    val intro = scene("intro") { it.copy(isIntro = true, introDurationSec = 1f) }
    director.setProject(Project("p", scenes = listOf(scene("home"), intro)))
    director.onUnlock(visible = true)
    assertEquals("intro", one(play(500)))
    director.onUnlock(visible = true)
    play(1200)
    assertEquals("home", one(play(300)))
    assertNull("nothing left to wake up for", director.nextEventInMs())
  }

  @Test
  fun leavingAnIntroEarlyForgetsIt() {
    val intro = scene("intro") { it.copy(isIntro = true, introDurationSec = 5f) }
    director.setProject(Project("p", scenes = listOf(scene("home"), scene("other"), intro), switching = SceneSwitching(onDoubleTap = true)))
    director.onUnlock(visible = true)
    play(400)
    director.onDoubleTap()
    play(400)
    assertEquals("home", director.currentSceneId)
    assertNull(director.nextEventInMs())
  }

  @Test
  fun rulesSwitchAtOnceWhileTheScreenIsOff() {
    val lock = scene("lock") { it.copy(showOn = ScreenFilter.LOCK_SCREEN) }
    val home = scene("home") { it.copy(showOn = ScreenFilter.HOME_SCREEN) }
    director.setProject(Project("p", scenes = listOf(home, lock)))
    now = now.copy(locked = true)
    director.checkRules(visible = false)
    assertEquals("lock", one(director.advance(0f)))
    now = now.copy(locked = false)
    director.checkRules(visible = true)
    assertTrue(play(50) is StageView.Between)
  }

  @Test
  fun timeWindowsAreFollowedWhilePlaying() {
    val day = scene("day") { it.copy(timeWindow = TimeWindow(6 * 60, 18 * 60)) }
    val night = scene("night") { it.copy(timeWindow = TimeWindow(18 * 60, 6 * 60)) }
    director.setProject(Project("p", scenes = listOf(day, night)))
    now = now.copy(minuteOfDay = 19 * 60)
    assertEquals("night", one(play(16_000)))
  }

  @Test
  fun tiltScenesIgnoreUnlocksAndNeverHang() {
    director.setProject(
      Project("p", scenes = listOf(scene("a"), scene("b"), scene("c")), switching = SceneSwitching(onUnlock = true, byTilt = TiltSwitch(angleDeg = 30f, softness = 0.3f))),
    )
    assertEquals(3, director.scenesNeeded().size)
    assertEquals("a", one(play(10, tiltDeg = 0f)))
    assertEquals("c", one(play(10, tiltDeg = -30f)))
    assertTrue(play(10, tiltDeg = 7.5f) is StageView.Between)
    director.onUnlock(visible = true)
    assertFalse(director.inTransition)
  }

  @Test
  fun editingKeepsTheSceneAndSurvivesDeletingIt() {
    director.auto = false
    val p = Project("p", scenes = listOf(scene("a"), scene("b")))
    director.setProject(p)
    director.show("b", animate = false)
    director.setProject(p.copy(name = "renamed"))
    assertEquals("b", director.currentSceneId)
    director.setProject(p.copy(scenes = listOf(scene("a"))))
    assertEquals("a", director.currentSceneId)
    director.setProject(null)
    assertEquals(StageView.Nothing, director.advance(0f))
  }
}
