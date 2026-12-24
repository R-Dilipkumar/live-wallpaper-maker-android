package io.github.rdilipkumar.livewallpapermaker.engine

import io.github.rdilipkumar.livewallpapermaker.engine.model.Conditions
import io.github.rdilipkumar.livewallpapermaker.engine.model.Direction
import io.github.rdilipkumar.livewallpapermaker.engine.model.Easing
import io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneLogic
import io.github.rdilipkumar.livewallpapermaker.engine.model.TiltSwitch
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transition
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType

/** What to draw: nothing, one scene, or two on the way from one to the other. */
internal sealed interface StageView {
  val scenes: List<Scene>

  data object Nothing : StageView {
    override val scenes get() = emptyList<Scene>()
  }

  data class One(val scene: Scene) : StageView {
    override val scenes get() = listOf(scene)
  }

  /** [progress] 0..1, already eased. */
  data class Between(val from: Scene, val to: Scene, val transition: Transition, val progress: Float) : StageView {
    override val scenes get() = listOf(from, to)
  }
}

/**
 * Decides which scene shows: timers, time and battery rules, unlock intros, double-taps and "tilt to switch".
 * Holds no Android or drawing objects. Times are milliseconds on the wallpaper's own clock ([clockMs]), which
 * the renderer moves forward and which stands still while the wallpaper is frozen.
 */
internal class SceneDirector(
  private val conditions: () -> Conditions,
  /** Whether the scene's pictures and videos have loaded. */
  private val isLoaded: (Scene) -> Boolean,
  private val onSceneShown: (String) -> Unit = {},
) {
  /** A scene on screen and when it started. */
  private class Shown(val sceneId: String, val startedAt: Double)

  private sealed interface Phase {
    data object Empty : Phase
    class Showing(val scene: Shown) : Phase

    /** [to] is loading; [from] keeps showing. */
    class Loading(val from: Shown, val toId: String, val transition: Transition, val since: Double) : Phase
    class Switching(val from: Shown, val to: Shown, val transition: Transition) : Phase
  }

  /** An unlock intro: where to go afterwards, and when (null until it is fully on screen). */
  private class Intro(val returnTo: String, val endsAt: Double?)

  var clockMs = 0.0
  var project: Project? = null; private set

  /** Off in the editor: scenes only change through [show]. */
  var auto = true

  private var phase: Phase = Phase.Empty
  private var intro: Intro? = null
  private var lastSwitchAt = 0.0
  private var rulesCheckedAt = 0.0

  /** The scene that is fully on screen, or on its way out. */
  val currentSceneId: String?
    get() = when (val f = phase) {
      Phase.Empty -> null
      is Phase.Showing -> f.scene.sceneId
      is Phase.Loading -> f.from.sceneId
      is Phase.Switching -> f.from.sceneId
    }

  val inTransition: Boolean get() = phase is Phase.Loading || phase is Phase.Switching

  private val targetSceneId: String?
    get() = when (val f = phase) {
      is Phase.Loading -> f.toId
      is Phase.Switching -> f.to.sceneId
      else -> currentSceneId
    }

  fun setProject(p: Project?) {
    val sameProject = project?.id == p?.id
    project = p
    if (p == null || !sameProject) {
      phase = Phase.Empty
      intro = null
      if (p == null) return
    }
    // Keep showing the same scene while the project is edited.
    when (val f = phase) {
      is Phase.Loading -> if (p.scene(f.toId) == null) phase = Phase.Showing(f.from)
      is Phase.Switching -> if (p.scene(f.to.sceneId) == null) phase = Phase.Showing(f.from)
      else -> Unit
    }
    if (currentSceneId?.let(p::scene) == null) {
      val first = if (auto) SceneLogic.pickScene(p, conditions(), null) else p.scenes.firstOrNull()
      phase = Phase.Empty
      first?.let { showing(it.id) }
    }
  }

  /** Editor: jump to a scene, playing its transition if [animate] is set. */
  fun show(sceneId: String, animate: Boolean) {
    val scene = project?.scene(sceneId) ?: return
    if (animate) return goTo(scene)
    finishSwitch()
    if (currentSceneId != sceneId) showing(sceneId)
  }

  // ---------------- Tilt to switch ----------------

  private fun tiltScenes(p: Project): List<Scene>? {
    if (!auto || p.switching.byTilt == null) return null
    return SceneLogic.tiltScenes(p, conditions()).takeIf { it.size >= 2 }
  }

  val byTilt: Boolean get() = project?.let(::tiltScenes) != null

  private fun tiltView(sw: TiltSwitch, scenes: List<Scene>, tiltDeg: Float): StageView {
    val (i, blend) = SceneLogic.tiltPosition(sw, scenes.size, tiltDeg)
    if (blend <= BLEND_EPS) return StageView.One(scenes[i])
    if (blend >= 1f - BLEND_EPS) return StageView.One(scenes[i + 1])
    val look = if (sw.look == TransitionType.CUT) TransitionType.CROSSFADE else sw.look
    return StageView.Between(scenes[i], scenes[i + 1], Transition(look, direction = Direction.LEFT), Geometry.ease(Easing.EASE_IN_OUT, blend))
  }

  // ---------------- Every frame ----------------

  /** Every scene that has to be loaded now. */
  fun scenesNeeded(): List<Scene> {
    val p = project ?: return emptyList()
    return tiltScenes(p) ?: listOfNotNull(currentSceneId, targetSceneId).distinct().mapNotNull(p::scene)
  }

  /** Moves switches, intros and timers on to [clockMs], then says what to draw. [tiltDeg]: see [TiltSwitch.forward]. */
  fun advance(tiltDeg: Float): StageView {
    val p = project ?: return StageView.Nothing
    tiltScenes(p)?.let { scenes ->
      finishSwitch()
      return tiltView(p.switching.byTilt!!, scenes, tiltDeg)
    }
    when (val f = phase) {
      is Phase.Loading -> beginSwitch(f, p)
      is Phase.Switching -> if (progress(f) >= 1f) finishSwitch()
      is Phase.Showing -> if (auto) followRules(f, p)
      Phase.Empty -> Unit
    }
    return view(p)
  }

  private fun view(p: Project): StageView {
    val current = currentSceneId?.let(p::scene) ?: return StageView.Nothing
    val f = phase as? Phase.Switching ?: return StageView.One(current)
    val to = p.scene(f.to.sceneId) ?: return StageView.One(current)
    return StageView.Between(current, to, f.transition, Geometry.ease(Easing.EASE_IN_OUT, progress(f)))
  }

  private fun progress(f: Phase.Switching): Float =
    ((clockMs - f.to.startedAt) / f.transition.durationMs.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)

  private fun beginSwitch(f: Phase.Loading, p: Project) {
    val scene = p.scene(f.toId)
    if (scene != null && !isLoaded(scene) && clockMs - f.since <= LOAD_TIMEOUT_MS) return
    phase = Phase.Switching(f.from, Shown(f.toId, clockMs), f.transition)
    if (f.transition.type == TransitionType.CUT || f.transition.durationMs <= 0) finishSwitch()
  }

  private fun followRules(f: Phase.Showing, p: Project) {
    val i = intro
    if (i != null && p.scene(f.scene.sceneId)?.isIntro == true) {
      if (i.endsAt == null || clockMs < i.endsAt) return
      intro = null
      (p.scene(i.returnTo) ?: SceneLogic.pickScene(p, conditions(), null))?.let(::goTo)
      return
    }
    val timerMs = p.switching.timerSec * 1000.0
    if (timerMs > 0 && clockMs - lastSwitchAt >= timerMs) {
      SceneLogic.nextScene(p, f.scene.sceneId, conditions())?.let(::goTo)
      lastSwitchAt = clockMs
    } else if (clockMs - rulesCheckedAt >= RULE_CHECK_MS) {
      checkRules(visible = true)
    }
  }

  /** Milliseconds until something happens by itself in a scene that is otherwise still, or null. */
  fun nextEventInMs(): Double? {
    val p = project ?: return null
    if (!auto || byTilt) return null
    val introEnd = intro?.endsAt
    val timerMs = p.switching.timerSec * 1000.0
    val timerEnd = if (timerMs > 0 && SceneLogic.eligibleScenes(p, conditions()).size > 1) lastSwitchAt + timerMs else null
    return listOfNotNull(introEnd, timerEnd).minOrNull()?.minus(clockMs)
  }

  /** How long the scene has been showing, in milliseconds. Null for a scene that isn't on screen. */
  fun sceneTimeMs(sceneId: String, view: StageView): Double? {
    if (byTilt) return clockMs.takeIf { view.scenes.any { it.id == sceneId } } // tilt scenes share one clock
    val shown = when (val f = phase) {
      is Phase.Showing -> listOf(f.scene)
      is Phase.Loading -> listOf(f.from, Shown(f.toId, f.since))
      is Phase.Switching -> listOf(f.to, f.from)
      Phase.Empty -> emptyList()
    }
    return shown.firstOrNull { it.sceneId == sceneId }?.let { (clockMs - it.startedAt).coerceAtLeast(0.0) }
  }

  // ---------------- Events ----------------

  /**
   * Leaves the current scene if its rules no longer allow it. While not [visible] (screen off) there is no
   * transition, so the right scene is already there when the screen comes on.
   */
  fun checkRules(visible: Boolean) {
    val p = project ?: return
    rulesCheckedAt = clockMs
    if (!auto || inTransition || byTilt) return
    val current = currentSceneId ?: return
    if (p.scene(current)?.isIntro != false) return
    val allowed = SceneLogic.eligibleScenes(p, conditions())
    if (allowed.any { it.id == current }) return
    val scene = allowed.firstOrNull() ?: return
    if (visible) goTo(scene) else showing(scene.id)
  }

  fun onUnlock(visible: Boolean) {
    val p = project ?: return
    if (!auto || byTilt) return
    // After the intro, go to the scene meant for the home screen (it may differ from the lock-screen one).
    val introScene = SceneLogic.introScene(p)
    if (introScene != null && targetSceneId == introScene.id) return // unlocked again while it plays
    val home = SceneLogic.pickScene(p, conditions(), targetSceneId)?.id ?: targetSceneId
    when {
      introScene != null && home != null && home != introScene.id -> {
        goTo(introScene)
        intro = Intro(home, null)
      }
      p.switching.onUnlock -> next(p)
      else -> checkRules(visible)
    }
  }

  fun onDoubleTap() {
    val p = project ?: return
    if (auto && !byTilt && p.switching.onDoubleTap) next(p)
  }

  private fun next(p: Project) {
    SceneLogic.nextScene(p, currentSceneId, conditions())?.let(::goTo)
  }

  // ---------------- Changing scene ----------------

  private fun showing(sceneId: String) {
    phase = Phase.Showing(Shown(sceneId, clockMs))
    lastSwitchAt = clockMs
  }

  private fun goTo(scene: Scene) {
    finishSwitch()
    val f = phase as? Phase.Showing ?: return showing(scene.id)
    if (f.scene.sceneId == scene.id) return
    phase = Phase.Loading(f.scene, scene.id, scene.transitionIn, clockMs)
    lastSwitchAt = clockMs
  }

  private fun finishSwitch() {
    val to = when (val f = phase) {
      is Phase.Loading -> Shown(f.toId, clockMs)
      is Phase.Switching -> f.to
      else -> return
    }
    phase = Phase.Showing(to)
    lastSwitchAt = clockMs
    val p = project
    val scene = p?.scene(to.sceneId)
    intro = if (scene?.isIntro == true) intro?.let { Intro(it.returnTo, clockMs + SceneLogic.introDurationMs(scene, p)) } else null
    onSceneShown(to.sceneId)
  }

  companion object {
    const val BLEND_EPS = 0.004f
    const val LOAD_TIMEOUT_MS = 2500.0
    const val RULE_CHECK_MS = 15_000.0
  }
}
