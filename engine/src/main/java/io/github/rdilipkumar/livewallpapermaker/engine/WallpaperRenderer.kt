package io.github.rdilipkumar.livewallpapermaker.engine

import android.app.KeyguardManager
import android.content.Context
import android.opengl.EGLSurface
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore
import io.github.rdilipkumar.livewallpapermaker.engine.gl.Fbo
import io.github.rdilipkumar.livewallpapermaker.engine.model.BatteryBehavior
import io.github.rdilipkumar.livewallpapermaker.engine.model.Conditions
import io.github.rdilipkumar.livewallpapermaker.engine.model.Direction
import io.github.rdilipkumar.livewallpapermaker.engine.model.Energy
import io.github.rdilipkumar.livewallpapermaker.engine.model.TouchKind
import io.github.rdilipkumar.livewallpapermaker.engine.render.TouchFx
import io.github.rdilipkumar.livewallpapermaker.engine.model.Geometry
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionInput
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneLogic
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transition
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType
import io.github.rdilipkumar.livewallpapermaker.engine.render.Painter
import io.github.rdilipkumar.livewallpapermaker.engine.render.SceneDrawer
import io.github.rdilipkumar.livewallpapermaker.engine.render.SourceStore
import io.github.rdilipkumar.livewallpapermaker.engine.render.Target
import io.github.rdilipkumar.livewallpapermaker.engine.render.TiltSensor
import java.util.Calendar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

enum class TriggerEvent { UNLOCK, DOUBLE_TAP, POWER_CHANGED, SCREEN_ON, SCREEN_OFF }

/** Where this wallpaper instance shows: both screens, or only one (Android 14+ can use separate wallpapers). */
enum class ScreenMode { BOTH, LOCK_ONLY, HOME_ONLY }

/**
 * Plays a [Project] on a surface (the wallpaper's, or the editor's preview).
 *
 * Everything runs on one render thread. Frames are drawn only while visible, and only when something
 * changed or moves on its own; a still scene costs nothing after its first frame. Public methods are
 * safe to call from any thread.
 */
class WallpaperRenderer(
  context: Context,
  private val storage: StorageLayout,
  private val callbacks: Callbacks = object : Callbacks {},
) {
  interface Callbacks {
    /** Called on the render thread when a scene is fully on screen. */
    fun onSceneShown(sceneId: String) {}
  }

  /** The tilt, swipe and time used for the last frame (the editor draws its selection box with it). */
  @Volatile var lastMotion = MotionInput()
    private set

  private val appContext = context.applicationContext
  private val thread = HandlerThread("lwm-render", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  // ---- Render-thread state ----
  private var egl: EglCore? = null
  private var pbuffer: EGLSurface? = null
  private var window: EGLSurface? = null
  private var painter: Painter? = null
  private var sources: SourceStore? = null
  private var drawer: SceneDrawer? = null
  private var fboFrom: Fbo? = null
  private var fboTo: Fbo? = null
  private var width = 0
  private var height = 0
  private var broken = false

  private var project: Project? = null
  private var visible = false
  private var userPaused = false
  private var swipe = 0.5f
  private var shadeZoom = 0f
  private var autoScenes = true
  private var screenMode = ScreenMode.BOTH
  private var simulatedLock: Boolean? = null
  private var timeOverride: Int? = null
  private var batteryOverride: Int? = null
  private val keyguard = appContext.getSystemService(KeyguardManager::class.java)
  private class Touch(val x: Float, val y: Float, val startClock: Double)
  private val touches = ArrayList<Touch>()
  private var fboScene: Fbo? = null
  private var tiltAllowed = true
  private var manualTilt: Pair<Float, Float>? = null
  // A tilt changes the picture: mark it for redrawing (a still scene doesn't redraw on its own).
  private val tilt = TiltSensor(appContext, handler) { markInteractive() }

  /** While the phone is moving or pages are swiped, draw up to 60 fps even if the scene's cap is lower. */
  private var interactiveUntilMs = 0L

  /** Last time someone moved, touched, swiped or unlocked (battery saver lets animations rest after a while). */
  private var lastInteractionMs = android.os.SystemClock.uptimeMillis()

  private fun markInteractive() {
    interactiveUntilMs = android.os.SystemClock.uptimeMillis() + INTERACTIVE_MS
    lastInteractionMs = android.os.SystemClock.uptimeMillis()
    dirty = true
    requestFrame()
  }
  private var powerSave = false
  private var thermal = PowerManager.THERMAL_STATUS_NONE

  private var clockMs = 0.0
  private var lastFrameNanos = 0L
  private var lastDrawNanos = 0L
  private var frameScheduled = false
  private var dirty = true

  private class Showing(val sceneId: String, var startClock: Double)
  private var current: Showing? = null
  private var next: Showing? = null
  private var transition: Transition? = null
  private var transitionStart = -1.0
  private var preparingSince = 0.0
  private var lastSwitchClock = 0.0
  private var introReturnId: String? = null
  private var introEndsAt = -1.0
  private var lastRuleCheckMs = 0L

  private val frameCallback = Choreographer.FrameCallback { t ->
    frameScheduled = false
    onFrame(t)
  }
  private val stopDecodersRunnable = Runnable { sources?.stopVideos() }
  private val minuteTick = Runnable {
    dirty = true
    requestFrame()
    scheduleMinuteTick()
  }

  // ---------------- Public API ----------------

  /** [surface] is a Surface or SurfaceTexture; null means it was destroyed (this call then waits until it is released). */
  fun setSurface(surface: Any?, w: Int, h: Int) {
    if (surface == null) {
      runSync { destroyWindow() }
    } else {
      handler.post { createWindow(surface, w, h) }
    }
  }

  fun setSize(w: Int, h: Int) = handler.post {
    if (w > 0 && h > 0 && (w != width || h != height)) {
      width = w
      height = h
      sources?.screenW = w
      sources?.screenH = h
      project?.let { p -> scenesOnScreen(p).forEach { sources?.prepare(it, p) } }
      dirty = true
      requestFrame()
    }
  }

  fun setVisible(v: Boolean) = handler.post { applyVisible(v) }

  fun setProject(p: Project?) = handler.post { applyProject(p) }

  /** Editor: jump to a scene. [animate] plays its transition. */
  fun showScene(sceneId: String, animate: Boolean) = handler.post {
    val p = project ?: return@post
    val scene = p.scene(sceneId) ?: return@post
    if (animate) goTo(scene, p) else {
      finishTransitionNow(p)
      if (current?.sceneId != scene.id) {
        current = Showing(scene.id, clockMs)
        currentSceneId = scene.id
        sources?.prepare(scene, p)
        releaseUnused(p)
        updateTiltSensor()
        dirty = true
      }
      requestFrame()
    }
  }

  /** Launcher page offset, 0..1. */
  fun setSwipe(x: Float) = handler.post {
    if (x != swipe) {
      swipe = x.coerceIn(0f, 1f)
      markInteractive()
    }
  }

  fun setScreenMode(mode: ScreenMode) = handler.post {
    if (mode != screenMode) {
      screenMode = mode
      project?.let { checkSceneRules(it, force = true) }
      requestFrame()
    }
  }

  /** Editor: pretend the lock screen is (true) or isn't (false) showing; null = real state. */
  fun setSimulatedLock(locked: Boolean?) = handler.post {
    simulatedLock = locked
    project?.let { checkSceneRules(it, force = true) }
    requestFrame()
  }

  /** Editor: pretend it is this minute of the day (null = real time). Affects time rules and day colours. */
  fun setTimeOverride(minuteOfDay: Int?) = handler.post {
    timeOverride = minuteOfDay
    project?.let { checkSceneRules(it, force = true) }
    dirty = true
    requestFrame()
  }

  /** Editor: pretend the battery is at this level (null = real). */
  fun setBatteryOverride(percent: Int?) = handler.post {
    batteryOverride = percent
    project?.let { checkSceneRules(it, force = true) }
    requestFrame()
  }

  /** A tap at [x],[y] (surface pixels): plays the project's tap effect. */
  fun touch(x: Float, y: Float) = handler.post {
    lastInteractionMs = android.os.SystemClock.uptimeMillis()
    val p = project ?: return@post
    if (p.settings.touch.kind == TouchKind.NONE) return@post
    touches += Touch(x, y, clockMs)
    while (touches.size > 6) touches.removeAt(0)
    requestFrame()
  }

  /** How far the notification shade is pulled down (0..1). The wallpaper zooms in a little when enabled. */
  fun setShadeZoom(zoom: Float) = handler.post {
    val z = zoom.coerceIn(0f, 1f)
    if (z != shadeZoom) {
      shadeZoom = z
      dirty = true
      requestFrame()
    }
  }

  /**
   * Editor: when false, scenes only change when asked ([showScene]); no timers, time-of-day rules,
   * intros or triggers. The wallpaper always runs with it on.
   */
  fun setAutoScenes(enabled: Boolean) = handler.post {
    autoScenes = enabled
    handler.removeCallbacks(wakeRunnable)
    // Tilt scenes need every scene loaded, not just the one being edited.
    project?.let { p ->
      makeCurrent()
      scenesOnScreen(p).forEach { sources?.prepare(it, p) }
      releaseUnused(p)
      updateTiltSensor()
    }
    dirty = true
    requestFrame()
  }

  /** Editor: turn the real tilt sensor on or off. */
  fun setTiltAllowed(allowed: Boolean) = handler.post {
    tiltAllowed = allowed
    updateTiltSensor()
    dirty = true
    requestFrame()
  }

  /** Editor: fake a tilt (-1..1); null returns to the sensor. */
  fun setManualTilt(x: Float?, y: Float?) = handler.post {
    manualTilt = if (x == null || y == null) null else x to y
    dirty = true
    requestFrame()
  }

  fun setPaused(paused: Boolean) = handler.post {
    userPaused = paused
    dirty = true
    requestFrame()
  }

  fun setPowerState(batterySaver: Boolean, thermalStatus: Int) = handler.post {
    powerSave = batterySaver
    thermal = thermalStatus
    dirty = true
    requestFrame()
  }

  fun trigger(event: TriggerEvent) = handler.post { onTrigger(event) }

  fun redraw() = handler.post {
    dirty = true
    requestFrame()
  }

  /** Current scene time in seconds, for the editor's keyframe tools. */
  @Volatile
  var sceneTimeSec: Float = 0f
    private set

  @Volatile
  var currentSceneId: String? = null
    private set

  fun release() {
    runSync {
      tilt.stop()
      handler.removeCallbacksAndMessages(null)
      if (frameScheduled) Choreographer.getInstance().removeFrameCallback(frameCallback)
      frameScheduled = false
      releaseGl()
    }
    thread.quitSafely()
  }

  // ---------------- Render thread ----------------

  private fun runSync(block: () -> Unit) {
    if (Thread.currentThread() == thread) {
      block()
      return
    }
    val latch = CountDownLatch(1)
    val posted = handler.post {
      try {
        block()
      } finally {
        latch.countDown()
      }
    }
    if (posted) latch.await(2, TimeUnit.SECONDS)
  }

  private fun initGl() {
    try {
      val core = EglCore()
      egl = core
      pbuffer = core.createPbuffer(1, 1).also { core.makeCurrent(it) }
      painter = Painter()
      val store = SourceStore(appContext, storage, handler) { requestFrame() }
      sources = store
      drawer = SceneDrawer(painter!!, store)
    } catch (t: Throwable) {
      Log.e(TAG, "GL init failed", t)
      broken = true
    }
  }

  private fun makeCurrent(): Boolean {
    val core = egl ?: return false
    val s = window ?: pbuffer ?: return false
    return core.makeCurrent(s)
  }

  private fun createWindow(surface: Any, w: Int, h: Int) {
    if (broken) return
    destroyWindow()
    try {
      window = egl?.createWindowSurface(surface)
      makeCurrent()
      width = w
      height = h
      sources?.screenW = w
      sources?.screenH = h
      project?.let { p -> scenesOnScreen(p).forEach { sources?.prepare(it, p) } }
      dirty = true
      requestFrame()
    } catch (t: Throwable) {
      Log.e(TAG, "Window surface failed", t)
      window = null
    }
  }

  private fun destroyWindow() {
    val w = window ?: return
    if (frameScheduled) Choreographer.getInstance().removeFrameCallback(frameCallback)
    frameScheduled = false
    egl?.let { core ->
      pbuffer?.let { core.makeCurrent(it) }
      core.releaseSurface(w)
    }
    window = null
  }

  private fun releaseGl() {
    destroyWindow()
    if (egl != null && pbuffer != null) {
      makeCurrent()
      sources?.releaseAll()
      drawer?.release()
      fboFrom?.release()
      fboTo?.release()
      fboScene?.release()
      painter?.release()
      egl?.releaseSurface(pbuffer!!)
      egl?.release()
    }
    egl = null
    pbuffer = null
    painter = null
    sources = null
    drawer = null
  }

  private fun applyVisible(v: Boolean) {
    if (v == visible) return
    visible = v
    if (v) {
      handler.removeCallbacks(stopDecodersRunnable)
      lastInteractionMs = android.os.SystemClock.uptimeMillis()
      makeCurrent()
      sources?.startVideos()
      lastFrameNanos = 0L
      project?.let { checkSceneRules(it, force = true) }
      updateTiltSensor()
      scheduleMinuteTick()
      dirty = true
      requestFrame()
    } else {
      tilt.stop()
      handler.removeCallbacks(minuteTick)
      handler.removeCallbacks(wakeRunnable)
      if (frameScheduled) Choreographer.getInstance().removeFrameCallback(frameCallback)
      frameScheduled = false
      handler.postDelayed(stopDecodersRunnable, HIDDEN_DECODER_TIMEOUT_MS)
    }
  }

  private fun applyProject(p: Project?) {
    makeCurrent()
    val old = project
    project = p
    if (p == null) {
      current = null
      currentSceneId = null
      next = null
      transition = null
      sources?.releaseAll()
      drawer?.retainBlurs(emptySet())
      dirty = true
      requestFrame()
      return
    }
    if (old?.id != p.id) {
      current = null
      next = null
      transition = null
      transitionStart = -1.0
      introReturnId = null
    }
    // Keep showing the same scene when the project is edited.
    val cur = current
    if (cur != null && p.scene(cur.sceneId) == null) current = null
    val nx = next
    if (nx != null && p.scene(nx.sceneId) == null) {
      next = null
      transition = null
    }
    if (current == null) {
      val scene = if (autoScenes) SceneLogic.pickScene(p, conditions(), null) else p.scenes.firstOrNull()
      if (scene != null) {
        current = Showing(scene.id, clockMs)
        lastSwitchClock = clockMs
      }
    }
    currentSceneId = current?.sceneId
    sources?.imageScale = if (p.settings.energy == Energy.SAVER) 1.0f else 1.5f
    scenesOnScreen(p).forEach { sources?.prepare(it, p) }
    releaseUnused(p)
    updateTiltSensor()
    scheduleMinuteTick()
    dirty = true
    requestFrame()
  }

  private fun scenesOnScreen(p: Project): List<Scene> =
    if (tiltMode(p)) SceneLogic.tiltScenes(p, conditions())
    else listOfNotNull(current?.let { p.scene(it.sceneId) }, next?.let { p.scene(it.sceneId) })

  /** "Tilt to switch scenes" is on and the wallpaper picks scenes itself (while editing, the chosen scene shows). */
  private fun tiltMode(p: Project): Boolean =
    autoScenes && p.switching.byTilt != null && SceneLogic.tiltScenes(p, conditions()).size >= 2

  /** This frame's tilt scenes: the list, the first visible one and how far towards the next (null when off). */
  private class TiltView(val scenes: List<Scene>, val index: Int, val blend: Float) {
    val visible: List<Scene> get() = if (blend > BLEND_EPS) listOf(scenes[index], scenes[index + 1]) else listOf(scenes[index])
  }
  private var tiltView: TiltView? = null

  private fun computeTiltView(p: Project): TiltView? {
    val sw = p.switching.byTilt ?: return null
    if (!autoScenes) return null
    val scenes = SceneLogic.tiltScenes(p, conditions())
    if (scenes.size < 2) return null
    val manual = manualTilt
    val deg = if (manual != null) (if (sw.forward) manual.second else manual.first) * MANUAL_TILT_DEG
    else if (sw.forward) tilt.degY else tilt.degX
    val (i, k) = SceneLogic.tiltPosition(sw, scenes.size, deg)
    return if (k >= 1f - BLEND_EPS) TiltView(scenes, i + 1, 0f) else TiltView(scenes, i, k)
  }

  private fun releaseUnused(p: Project) {
    val on = scenesOnScreen(p)
    sources?.retainOnly(on, p)
    drawer?.retainBlurs(on.map { it.id }.toSet())
  }

  private fun updateTiltSensor() {
    val p = project
    val byTilt = p != null && tiltMode(p)
    val wanted = visible && tiltAllowed && manualTilt == null && p != null &&
      (byTilt || scenesOnScreen(p).any { SceneLogic.sceneUsesTilt(it) })
    // Tilt scenes keep a held angle; otherwise the rest pose slowly follows how the phone is held.
    tilt.follow = !byTilt
    tilt.lowRate = p?.settings?.energy == Energy.SAVER
    if (wanted) tilt.start() else tilt.stop()
  }

  private fun requestFrame() {
    if (frameScheduled || !visible || window == null || broken) return
    frameScheduled = true
    Choreographer.getInstance().postFrameCallback(frameCallback)
  }

  private fun scheduleMinuteTick() {
    handler.removeCallbacks(minuteTick)
    val p = project ?: return
    if (!visible) return
    val clockText = scenesOnScreen(p).any { s -> sources?.hasClockText(s.id) == true || SceneLogic.sceneUsesClock(s) }
    if (!clockText && p.settings.dayCycle <= 0f) return
    val now = System.currentTimeMillis()
    handler.postDelayed(minuteTick, 60_000L - now % 60_000L + 50L)
  }

  /** Frame interval in ns, or null when the wallpaper should freeze (battery saver "pause", overheating). */
  private fun frameIntervalNanos(p: Project): Long? {
    var fps = when (p.settings.energy) {
      Energy.SAVER -> min(p.settings.fpsCap, 24)
      Energy.BALANCED -> p.settings.fpsCap
      Energy.SMOOTH -> 60
    }.coerceIn(10, 60)
    if (powerSave) when (p.settings.batterySaver) {
      BatteryBehavior.KEEP -> Unit
      BatteryBehavior.REDUCE -> fps = min(fps, 15)
      BatteryBehavior.PAUSE -> return null
    }
    if (thermal >= PowerManager.THERMAL_STATUS_CRITICAL) return null
    if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) fps = min(fps, 15)
    else if (!powerSave && android.os.SystemClock.uptimeMillis() < interactiveUntilMs) {
      fps = max(fps, if (p.settings.energy == Energy.SAVER) 40 else 60)
    }
    return 1_000_000_000L / fps
  }

  private fun onFrame(frameNanos: Long) {
    if (!visible || window == null || broken) return
    try {
      frame(frameNanos)
    } catch (t: Throwable) {
      Log.e(TAG, "Frame failed", t)
      dirty = false
    }
  }

  private fun frame(frameNanos: Long) {
    val p = project
    if (p == null) {
      if (dirty && makeCurrent()) {
        painter?.use(Target(null, width, height))
        painter?.clear(0xFF000000.toInt())
        egl?.swap(window!!)
        dirty = false
      }
      return
    }
    val interval = frameIntervalNanos(p)
    // Battery saver: once the phone has been still for a while, animations rest until it's used again.
    val resting = p.settings.energy == Energy.SAVER && autoScenes && next == null &&
      android.os.SystemClock.uptimeMillis() - lastInteractionMs > REST_AFTER_MS
    val frozen = interval == null || userPaused || resting
    // Real time while visible (also across idle gaps, so scene timers fire); stopped while frozen.
    if (lastFrameNanos != 0L && !frozen) clockMs += (frameNanos - lastFrameNanos) / 1_000_000.0
    lastFrameNanos = if (frozen) 0L else frameNanos
    makeCurrent()

    tiltView = computeTiltView(p)
    if (tiltView == null) updateDirector(p)
    val src = sources ?: return
    if (!frozen) src.tickVideos { id -> sceneTimeUs(id) }
    val newFrame = src.latchVideos()
    val onScreen = tiltView?.visible ?: scenesOnScreen(p)
    if (src.refreshTexts(System.currentTimeMillis(), onScreen.map { it.id }.toSet())) dirty = true

    val transitioning = next != null
    touches.removeAll { clockMs - it.startClock > touchLifeMs(p) }
    val animated = !frozen && (transitioning || touches.isNotEmpty() || onScreen.any { SceneLogic.sceneIsAnimated(it, p) })
    val due = interval == null || frameNanos - lastDrawNanos >= interval - 2_000_000L
    if ((dirty || newFrame || animated) && due) {
      draw(p)
      lastDrawNanos = frameNanos
      dirty = false
    }
    if (animated || dirty || (next != null && !frozen) || newFrame) {
      requestFrame()
    } else if (!frozen) {
      scheduleWake(p)
    }
  }

  /** While idle, wake up in time for the next timed event (scene timer, end of an intro). */
  private fun scheduleWake(p: Project) {
    handler.removeCallbacks(wakeRunnable)
    if (!autoScenes) return
    var waitMs = Double.MAX_VALUE
    val timer = p.switching.timerSec
    if (timer > 0 && SceneLogic.eligibleScenes(p, conditions()).size > 1) {
      waitMs = minOf(waitMs, lastSwitchClock + timer * 1000.0 - clockMs)
    }
    if (introReturnId != null && introEndsAt >= 0) waitMs = minOf(waitMs, introEndsAt - clockMs)
    if (waitMs == Double.MAX_VALUE) return
    handler.postDelayed(wakeRunnable, waitMs.toLong().coerceIn(16L, 3_600_000L))
  }

  private val wakeRunnable = Runnable { requestFrame() }

  private fun sceneTimeUs(sceneId: String): Long? {
    tiltView?.let { tv ->
      // Tilt scenes share one clock; videos in scenes out of view wait.
      return if (tv.visible.any { it.id == sceneId }) (clockMs * 1000.0).toLong() else null
    }
    val s = when (sceneId) {
      current?.sceneId -> current
      next?.sceneId -> next
      else -> null
    } ?: return null
    return ((clockMs - s.startClock) * 1000.0).toLong().coerceAtLeast(0L)
  }

  private fun motionFor(sceneId: String): MotionInput {
    val s = if (current?.sceneId == sceneId) current else next
    val t = if (tiltView != null) (clockMs / 1000.0).toFloat() else ((clockMs - (s?.startClock ?: clockMs)) / 1000.0).toFloat()
    val (tx, ty) = manualTilt ?: (tilt.x to tilt.y)
    return MotionInput(timeSec = t, swipe = swipe, tiltX = tx, tiltY = ty, hour = minuteOfDay() / 60f)
  }

  private fun draw(p: Project) {
    val pt = painter ?: return
    val dr = drawer ?: return
    val core = egl ?: return
    val win = window ?: return
    if (width <= 0 || height <= 0) return
    pt.setScreenWidth(width)
    pt.screenZoom = if (p.settings.zoomOnShade) 1f + 0.07f * shadeZoom else 1f
    pt.dayTint = if (p.settings.dayCycle > 0f) SceneLogic.dayTint(minuteOfDay(), p.settings.dayCycle) else null
    val touch = p.settings.touch
    val fx = activeTouches(p)
    val ripple = touch.kind == TouchKind.RIPPLE && fx.isNotEmpty()
    // With water ripples the finished picture goes to a buffer first, then gets bent on the way to the screen.
    val out = if (ripple) {
      val f = ensureFbo(fboScene, false).also { fboScene = it }
      Target(f, width, height)
    } else Target(null, width, height)

    val cur = current?.let { p.scene(it.sceneId) }
    val nxt = next?.let { p.scene(it.sceneId) }
    val tr = transition
    val progress = transitionProgress()
    val tv = tiltView
    if (tv != null) {
      val a = tv.scenes[tv.index]
      if (tv.blend <= BLEND_EPS) {
        pt.use(out)
        dr.draw(a, p, motionFor(a.id), width, height)
      } else {
        // Between two tilt scenes: draw both and blend them with the chosen look.
        val b = tv.scenes[tv.index + 1]
        val look = p.switching.byTilt?.look ?: TransitionType.CROSSFADE
        val needMips = look == TransitionType.BLUR
        val from = ensureFbo(fboFrom, needMips).also { fboFrom = it }
        val to = ensureFbo(fboTo, needMips).also { fboTo = it }
        pt.use(Target(from, width, height))
        dr.draw(a, p, motionFor(a.id), width, height)
        pt.use(Target(to, width, height))
        dr.draw(b, p, motionFor(b.id), width, height)
        if (needMips) { from.generateMipmaps(); to.generateMipmaps() }
        pt.use(out)
        drawTransition(pt, Transition(type = if (look == TransitionType.CUT) TransitionType.CROSSFADE else look, direction = Direction.LEFT), tv.blend, from, to)
      }
    } else if (cur != null && nxt != null && tr != null && progress != null) {
      val needMips = tr.type == TransitionType.BLUR
      val from = ensureFbo(fboFrom, needMips).also { fboFrom = it }
      val to = ensureFbo(fboTo, needMips).also { fboTo = it }
      pt.use(Target(from, width, height))
      dr.draw(cur, p, motionFor(cur.id), width, height)
      pt.use(Target(to, width, height))
      dr.draw(nxt, p, motionFor(nxt.id), width, height)
      if (needMips) {
        from.generateMipmaps()
        to.generateMipmaps()
      }
      pt.use(out)
      drawTransition(pt, tr, progress, from, to)
    } else if (cur != null) {
      pt.use(out)
      dr.draw(cur, p, motionFor(cur.id), width, height)
    } else {
      pt.use(out)
      pt.clear(0xFF000000.toInt())
    }
    if (ripple) {
      pt.use(Target(null, width, height))
      pt.drawRipples(out.fbo!!.texture, fx, touch.size.coerceIn(0.3f, 2.5f))
    } else if (fx.isNotEmpty()) {
      pt.use(Target(null, width, height))
      for (t in fx) when (touch.kind) {
        TouchKind.SPARKLES -> pt.drawSparkles(t, touch.color, touch.size)
        TouchKind.GLOW -> pt.drawGlow(t, touch.color, touch.size)
        else -> Unit
      }
    }
    lastMotion = motionFor(current?.sceneId ?: "")
    sceneTimeSec = lastMotion.timeSec
    core.swap(win)
  }

  private fun touchLifeMs(p: Project): Double = when (p.settings.touch.kind) {
    TouchKind.RIPPLE -> 1800.0
    TouchKind.SPARKLES -> 1500.0
    TouchKind.GLOW -> 1300.0
    TouchKind.NONE -> 0.0
  }

  private fun activeTouches(p: Project): List<TouchFx> {
    val life = touchLifeMs(p)
    if (life <= 0.0 || touches.isEmpty()) return emptyList()
    return touches.mapNotNull { t ->
      val age = clockMs - t.startClock
      if (age < 0 || age > life) null else TouchFx(t.x, t.y, (age / life).toFloat(), (age / 1000.0).toFloat())
    }
  }

  private fun ensureFbo(existing: Fbo?, mipmap: Boolean): Fbo {
    if (existing != null && existing.width == width && existing.height == height && (!mipmap || mipmapped.contains(existing))) {
      return existing
    }
    existing?.release()
    mipmapped.remove(existing)
    return Fbo(width, height, mipmap).also { if (mipmap) mipmapped += it }
  }

  private val mipmapped = HashSet<Fbo>()

  private fun drawTransition(pt: Painter, tr: Transition, rawProgress: Float, from: Fbo, to: Fbo) {
    val p = Geometry.ease(io.github.rdilipkumar.livewallpapermaker.engine.model.Easing.EASE_IN_OUT, rawProgress)
    val (dx, dy) = when (tr.direction) {
      Direction.LEFT -> -1f to 0f
      Direction.RIGHT -> 1f to 0f
      Direction.UP -> 0f to 1f
      Direction.DOWN -> 0f to -1f
    }
    when (tr.type) {
      TransitionType.FLIP_3D -> {
        pt.clear(0xFF000000.toInt())
        val vertical = tr.direction == Direction.UP || tr.direction == Direction.DOWN
        val sign = if (tr.direction == Direction.LEFT || tr.direction == Direction.DOWN) 1f else -1f
        val angle = p * 180f
        val shade = kotlin.math.sin(Math.toRadians(angle.toDouble())).toFloat() * 0.35f
        if (angle < 90f) pt.drawTilted(from.texture, sign * angle, vertical, 0f, shade)
        else pt.drawTilted(to.texture, sign * (angle - 180f), vertical, 0f, shade)
      }
      TransitionType.CUBE -> {
        pt.clear(0xFF000000.toInt())
        val vertical = tr.direction == Direction.UP || tr.direction == Direction.DOWN
        val sign = if (tr.direction == Direction.LEFT || tr.direction == Direction.DOWN) 1f else -1f
        val half = (if (vertical) height else width) / 2f
        val angle = p * 90f
        pt.drawTilted(from.texture, sign * angle, vertical, half, p * 0.45f)
        pt.drawTilted(to.texture, sign * (angle - 90f), vertical, half, (1f - p) * 0.45f)
      }
      else -> pt.drawTransition(from.texture, to.texture, transitionCode(tr.type), p, dx, dy, tr.color)
    }
  }

  private fun transitionCode(type: TransitionType): Int = when (type) {
    TransitionType.CUT, TransitionType.CROSSFADE -> 1
    TransitionType.FADE_COLOR -> 2
    TransitionType.SLIDE -> 3
    TransitionType.PUSH -> 4
    TransitionType.ZOOM_IN -> 5
    TransitionType.ZOOM_OUT -> 6
    TransitionType.FLIP_3D -> 7
    TransitionType.CUBE -> 8
    TransitionType.CIRCLE -> 9
    TransitionType.WIPE -> 10
    TransitionType.DISSOLVE -> 11
    TransitionType.BLUR -> 12
  }

  /** null while the next scene is still loading. */
  private fun transitionProgress(): Float? {
    val tr = transition ?: return null
    if (transitionStart < 0) return null
    val d = tr.durationMs.coerceAtLeast(1)
    return ((clockMs - transitionStart) / d).toFloat().coerceIn(0f, 1f)
  }

  // ---------------- Scene director ----------------

  private fun updateDirector(p: Project) {
    val nx = next
    if (nx != null) {
      val nextScene = p.scene(nx.sceneId)
      if (transitionStart < 0) {
        val ready = nextScene == null || sources?.sceneReady(nextScene) != false
        if (ready || clockMs - preparingSince > PREPARE_TIMEOUT_MS) {
          val tr = transition
          if (tr == null || tr.type == TransitionType.CUT || tr.durationMs <= 0) {
            finishTransitionNow(p)
          } else {
            transitionStart = clockMs
            nx.startClock = clockMs
          }
        }
      } else if ((transitionProgress() ?: 0f) >= 1f) {
        finishTransitionNow(p)
      }
      return
    }
    if (!autoScenes) return
    val cur = current ?: return
    val curScene = p.scene(cur.sceneId) ?: return

    val returnId = introReturnId
    if (curScene.isIntro && returnId != null) {
      if (introEndsAt >= 0 && clockMs >= introEndsAt) {
        introReturnId = null
        introEndsAt = -1.0
        val back = p.scene(returnId) ?: SceneLogic.pickScene(p, conditions(), null)
        if (back != null) goTo(back, p)
      }
      return
    }

    val timer = p.switching.timerSec
    if (timer > 0 && clockMs - lastSwitchClock >= timer * 1000.0) {
      SceneLogic.nextScene(p, cur.sceneId, conditions())?.let { goTo(it, p) }
      lastSwitchClock = clockMs
      return
    }
    checkSceneRules(p, force = false)
  }

  /** Moves away from the current scene when its time window / charging rule no longer allows it. */
  private fun checkSceneRules(p: Project, force: Boolean) {
    if (!autoScenes) return
    val now = SystemClock.uptimeMillis()
    if (!force && now - lastRuleCheckMs < RULE_CHECK_MS) return
    lastRuleCheckMs = now
    if (next != null) return
    val cur = current ?: return
    val curScene = p.scene(cur.sceneId) ?: return
    if (curScene.isIntro) return
    val eligible = SceneLogic.eligibleScenes(p, conditions())
    if (eligible.none { it.id == cur.sceneId }) eligible.firstOrNull()?.let { if (visible) goTo(it, p) else switchInstantly(it, p) }
  }

  /** Changes scene with no transition (used while the wallpaper can't be seen, e.g. screen off). */
  private fun switchInstantly(scene: Scene, p: Project) {
    finishTransitionNow(p)
    if (current?.sceneId == scene.id) return
    current = Showing(scene.id, clockMs)
    currentSceneId = scene.id
    lastSwitchClock = clockMs
    sources?.prepare(scene, p)
    releaseUnused(p)
    updateTiltSensor()
    dirty = true
  }

  private fun goTo(scene: Scene, p: Project) {
    finishTransitionNow(p)
    if (current?.sceneId == scene.id) return
    sources?.prepare(scene, p)
    next = Showing(scene.id, clockMs)
    transition = scene.transitionIn
    transitionStart = -1.0
    preparingSince = clockMs
    lastSwitchClock = clockMs
    updateTiltSensor()
    dirty = true
    requestFrame()
  }

  private fun finishTransitionNow(p: Project) {
    val nx = next ?: return
    if (transitionStart < 0) nx.startClock = clockMs
    current = nx
    next = null
    transition = null
    transitionStart = -1.0
    lastSwitchClock = clockMs
    val scene = p.scene(nx.sceneId)
    if (scene != null && scene.isIntro && introReturnId != null) {
      introEndsAt = clockMs + SceneLogic.introDurationMs(scene, p)
    }
    releaseUnused(p)
    updateTiltSensor()
    scheduleMinuteTick()
    currentSceneId = nx.sceneId
    callbacks.onSceneShown(nx.sceneId)
    dirty = true
  }

  private fun onTrigger(event: TriggerEvent) {
    lastInteractionMs = android.os.SystemClock.uptimeMillis()
    val p = project ?: return
    if (!autoScenes) return
    when (event) {
      TriggerEvent.UNLOCK -> {
        if (simulatedLock == true) simulatedLock = false
        val intro = SceneLogic.introScene(p)
        if (intro != null) {
          // After the intro, go to the scene meant for the home screen (it may differ from the lock-screen one).
          val home = SceneLogic.pickScene(p, conditions(), next?.sceneId ?: current?.sceneId)?.id
            ?: next?.sceneId ?: current?.sceneId
          if (home != null && home != intro.id) {
            introReturnId = home
            introEndsAt = -1.0
            goTo(intro, p)
            return
          }
        }
        if (p.switching.onUnlock) {
          SceneLogic.nextScene(p, current?.sceneId, conditions())?.let { goTo(it, p) }
        } else {
          checkSceneRules(p, force = true)
        }
      }
      TriggerEvent.DOUBLE_TAP -> if (p.switching.onDoubleTap) {
        SceneLogic.nextScene(p, current?.sceneId, conditions())?.let { goTo(it, p) }
      }
      TriggerEvent.POWER_CHANGED, TriggerEvent.SCREEN_ON, TriggerEvent.SCREEN_OFF -> checkSceneRules(p, force = true)
    }
    requestFrame()
  }

  private fun minuteOfDay(): Int {
    timeOverride?.let { return it }
    val c = Calendar.getInstance()
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
  }

  private fun isLocked(): Boolean = simulatedLock ?: when (screenMode) {
    ScreenMode.LOCK_ONLY -> true
    ScreenMode.HOME_ONLY -> false
    ScreenMode.BOTH -> runCatching { keyguard?.isKeyguardLocked == true }.getOrDefault(false)
  }

  private fun batteryLevel(): Int = batteryOverride ?: runCatching {
    appContext.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
  }.getOrNull()?.takeIf { it in 0..100 } ?: 100

  private fun conditions(): Conditions = Conditions(minuteOfDay(), isCharging(), isLocked(), batteryLevel())

  private fun isCharging(): Boolean =
    runCatching { appContext.getSystemService(BatteryManager::class.java)?.isCharging == true }.getOrDefault(false)

  // Last in the class so every field above is initialised before the render thread starts using them.
  init {
    handler.post { initGl() }
  }

  private companion object {
    const val TAG = "LwmRenderer"
    const val HIDDEN_DECODER_TIMEOUT_MS = 30_000L
    const val INTERACTIVE_MS = 450L
    const val REST_AFTER_MS = 20_000L
    const val BLEND_EPS = 0.004f

    /** The editor's fake tilt (-1..1) counts as this many degrees for tilt scenes. */
    const val MANUAL_TILT_DEG = 40f
    const val PREPARE_TIMEOUT_MS = 900.0
    const val RULE_CHECK_MS = 15_000L
  }
}
