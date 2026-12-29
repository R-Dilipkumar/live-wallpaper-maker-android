package io.github.rdilipkumar.livewallpapermaker.engine

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.Choreographer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Energy
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionInput
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneLogic
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.TouchKind
import io.github.rdilipkumar.livewallpapermaker.engine.render.BackgroundLoader
import io.github.rdilipkumar.livewallpapermaker.engine.render.Graphics
import io.github.rdilipkumar.livewallpapermaker.engine.render.SourceStore
import io.github.rdilipkumar.livewallpapermaker.engine.render.TiltSensor
import io.github.rdilipkumar.livewallpapermaker.engine.render.TouchFx
import io.github.rdilipkumar.livewallpapermaker.engine.render.TouchTracker
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.min

enum class TriggerEvent { UNLOCK, DOUBLE_TAP, POWER_CHANGED, SCREEN_ON, SCREEN_OFF }

/** Where this wallpaper instance shows: both screens, or only one (Android 14+ can use separate wallpapers). */
enum class ScreenMode { BOTH, LOCK_ONLY, HOME_ONLY }

/** Something the user should know about, because the picture won't look as designed. */
sealed interface RendererProblem {
  /** The phone's graphics could not be started, after several tries. */
  data object GraphicsUnavailable : RendererProblem

  /** The graphics chip refused these effects; everything else works. */
  data class EffectsUnavailable(val effects: List<String>) : RendererProblem
}

/**
 * Plays a [Project] on a surface (the wallpaper's, or the editor's preview).
 *
 * Owns the drawing thread and the frame loop; [SceneDirector] decides which scene shows, [FramePacer] when to
 * draw, and [Graphics] holds everything OpenGL. Frames are drawn only while visible, and only when something
 * changed or moves on its own. Public methods are safe to call from any thread.
 */
class WallpaperRenderer(
  context: Context,
  private val storage: StorageLayout,
  private val callbacks: Callbacks = object : Callbacks {},
) {
  /** Called on the drawing thread. */
  interface Callbacks {
    /** A scene is fully on screen. */
    fun onSceneShown(sceneId: String) {}
    fun onProblem(problem: RendererProblem) {}
  }

  /** The tilt, swipe and time used for the last frame (the editor draws its selection box with it). */
  @Volatile var lastMotion = MotionInput()
    private set

  @Volatile var currentSceneId: String? = null
    private set

  /** Current scene time in seconds, for the editor's keyframe tools. */
  val sceneTimeSec: Float get() = lastMotion.timeSec

  /** How often the drawing thread woke up for a frame, and how many of those it drew (for tests). */
  @Volatile internal var framesWoken = 0L
    private set
  @Volatile internal var framesDrawn = 0L
    private set

  private val appContext = context.applicationContext
  private val thread = HandlerThread("lwm-render", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
  private val handler = Handler(thread.looper)

  // ---- Drawing-thread state ----
  private var graphics: Graphics? = null
  private var surface: Any? = null
  private var width = 0
  private var height = 0
  private var graphicsFailures = 0
  private var frameFailures = 0
  private var released = false

  private var project: Project? = null
  private var visible = false
  private var userPaused = false
  private var swipe = 0.5f
  private var shadeZoom = 0f
  private var tiltAllowed = true
  private var manualTilt: Pair<Float, Float>? = null
  private var batterySaverOn = false
  private var thermal = PowerManager.THERMAL_STATUS_NONE

  private val conditions = DeviceConditions(appContext)
  private val pacer = FramePacer()
  private val screenRate = ScreenRate(handler) {
    val fps = frameInterval()?.let { (FramePacer.SECOND / it).toInt() }
    if (fps != null && (wasMoving || isInteractive())) ScreenRate.wishFor(fps) else ScreenRate.NO_WISH
  }
  private val touches = TouchTracker()
  private val loader = BackgroundLoader(handler) { handOver ->
    withGraphics { handOver() }
    redrawNow()
  }
  // A tilt changes the picture: mark it for redrawing (a still scene doesn't redraw on its own).
  private val tilt = TiltSensor(appContext, handler) { markInteractive() }
  private val director = SceneDirector(
    conditions = conditions::current,
    isLoaded = { scene -> project?.let { graphics?.sources?.sceneSettled(scene, it) } != false },
    onSceneShown = { id ->
      currentSceneId = id
      callbacks.onSceneShown(id)
    },
  )

  /** Scenes whose pictures and videos are loaded or loading. */
  private var loadedScenes = emptyList<String>()

  /** While the phone is moving or pages are swiped, draw up to 60 fps even if the scene's cap is lower. */
  private var interactiveUntilMs = 0L

  /** Last time someone moved, touched, swiped or unlocked (battery saver lets animations rest after a while). */
  private var lastInteractionMs = SystemClock.uptimeMillis()

  private var clockMovedAt = 0L
  private var scheduledForNanos = NOT_SCHEDULED
  private var dirty = true
  private var refreshAllTexts = false
  private var wasMoving = false
  private var waitingForMediaSince = 0L

  private val frameCallback = Choreographer.FrameCallback { t ->
    scheduledForNanos = NOT_SCHEDULED
    onFrame(t)
  }
  private val stopDecoders = Runnable { withGraphics { if (it.hasWindow) it.sources.parkVideos() else it.sources.stopVideos() } }
  private val wake = Runnable { requestFrame() }
  private val recover = Runnable { recoverGraphics() }
  private val minuteTick = Runnable {
    changeScenes { director.checkRules(visible) }
    redrawNow()
    scheduleMinuteTick()
  }

  // ---------------- Public API ----------------

  /** [surface] is a Surface or SurfaceTexture. */
  fun setSurface(surface: Any, w: Int, h: Int) = post {
    this.surface = surface
    width = w
    height = h
    graphicsFailures = 0
    attachSurface()
  }

  /**
   * The surface is going away and must not be touched once this returns, so it waits for the drawing thread.
   * That thread never does slow loading, so the wait is short; if it still takes longer than
   * [SURFACE_WAIT_MS] this gives up (blocking longer would make Android report the app as frozen) and logs it.
   */
  fun clearSurface() {
    val done = CountDownLatch(1)
    if (!clearSurface { done.countDown() }) return
    if (!done.await(SURFACE_WAIT_MS, TimeUnit.MILLISECONDS)) {
      Log.e(TAG, "The drawing thread still used the surface after $SURFACE_WAIT_MS ms")
    }
  }

  /** Like the blocking version, but calls [onDone] (on the drawing thread) when the surface is free. False if already released. */
  fun clearSurface(onDone: () -> Unit): Boolean = handler.post {
    surface = null
    cancelFrame()
    screenRate.attach(null)
    graphics?.detach()
    onDone()
  }

  fun setSize(w: Int, h: Int) = post {
    if (w > 0 && h > 0 && (w != width || h != height)) {
      width = w
      height = h
      loadScenes()
      redrawNow()
    }
  }

  fun setVisible(v: Boolean) = post { applyVisible(v) }

  fun setProject(p: Project?) = post {
    project = p
    director.setProject(p)
    currentSceneId = director.currentSceneId
    loadScenes()
    redrawNow()
  }

  /** Editor: jump to a scene. [animate] plays its transition. */
  fun showScene(sceneId: String, animate: Boolean) = post { changeScenes { director.show(sceneId, animate) } }

  /** Launcher page offset, 0..1. */
  fun setSwipe(x: Float) = post {
    if (x != swipe) {
      swipe = x.coerceIn(0f, 1f)
      if (project?.let(SceneLogic::usesSwipe) == true) markInteractive()
    }
  }

  fun setScreenMode(mode: ScreenMode) = post {
    if (mode != conditions.screenMode) {
      conditions.screenMode = mode
      recheckRules()
    }
  }

  /** Editor: pretend the lock screen is (true) or isn't (false) showing; null = real state. */
  fun setSimulatedLock(locked: Boolean?) = post {
    conditions.simulatedLock = locked
    recheckRules()
  }

  /** Editor: pretend it is this minute of the day (null = real time). Affects time rules and day colours. */
  fun setTimeOverride(minuteOfDay: Int?) = post {
    conditions.timeOverride = minuteOfDay
    recheckRules()
  }

  /** Editor: pretend the battery is at this level (null = real). */
  fun setBatteryOverride(percent: Int?) = post {
    conditions.batteryOverride = percent
    recheckRules()
  }

  /** A tap at [x],[y] (surface pixels): plays the project's tap effect. */
  fun touch(x: Float, y: Float) = post {
    lastInteractionMs = SystemClock.uptimeMillis()
    if ((project?.settings?.touch?.kind ?: TouchKind.NONE) == TouchKind.NONE) return@post
    moveClock()
    touches.add(x, y, director.clockMs)
    requestFrame()
  }

  /** How far the notification shade is pulled down (0..1). The wallpaper zooms in a little when enabled. */
  fun setShadeZoom(zoom: Float) = post {
    val z = zoom.coerceIn(0f, 1f)
    if (z != shadeZoom) {
      shadeZoom = z
      redrawNow()
    }
  }

  /**
   * Editor: when false, scenes only change when asked ([showScene]); no timers, time-of-day rules,
   * intros or triggers. The wallpaper always runs with it on.
   */
  fun setAutoScenes(enabled: Boolean) = post {
    handler.removeCallbacks(wake)
    changeScenes { director.auto = enabled }
    redrawNow()
  }

  /** Editor: turn the real tilt sensor on or off. */
  fun setTiltAllowed(allowed: Boolean) = post {
    tiltAllowed = allowed
    updateTiltSensor()
    redrawNow()
  }

  /** Editor: fake a tilt (-1..1); null returns to the sensor. */
  fun setManualTilt(x: Float?, y: Float?) = post {
    manualTilt = if (x == null || y == null) null else x to y
    updateTiltSensor()
    redrawNow()
  }

  fun setPaused(paused: Boolean) = post {
    userPaused = paused
    redrawNow()
  }

  fun setPowerState(batterySaver: Boolean, thermalStatus: Int) = post {
    batterySaverOn = batterySaver
    thermal = thermalStatus
    redrawNow()
  }

  fun trigger(event: TriggerEvent) = post {
    lastInteractionMs = SystemClock.uptimeMillis()
    conditions.refresh()
    if (event == TriggerEvent.UNLOCK && conditions.simulatedLock == true) conditions.simulatedLock = false
    changeScenes {
      when (event) {
        TriggerEvent.UNLOCK -> director.onUnlock(visible)
        TriggerEvent.DOUBLE_TAP -> director.onDoubleTap()
        TriggerEvent.POWER_CHANGED, TriggerEvent.SCREEN_ON, TriggerEvent.SCREEN_OFF -> director.checkRules(visible)
      }
    }
  }

  /** Frees everything, in the background. The surface must be gone or going ([clearSurface]). */
  fun release() {
    handler.post {
      released = true
      surface = null
      screenRate.attach(null)
      visible = false
      tilt.stop()
      cancelFrame()
      for (r in listOf(stopDecoders, wake, recover, minuteTick)) handler.removeCallbacks(r)
      dropGraphics()
      loader.close()
      thread.quitSafely()
    }
  }

  // ---------------- Graphics ----------------

  private fun post(block: () -> Unit) {
    handler.post { if (!released) block() }
  }

  /** Runs [block] with the OpenGL context active, if there is one. */
  private inline fun withGraphics(block: (Graphics) -> Unit) {
    val g = graphics ?: return
    if (!g.enter()) return onFrameFailed(IllegalStateException("The graphics context can't be used"))
    block(g)
    if (g.painter.unavailable.isNotEmpty() && !effectsReported) {
      effectsReported = true
      callbacks.onProblem(RendererProblem.EffectsUnavailable(g.painter.unavailable.toList()))
    }
  }
  private var effectsReported = false

  private fun createGraphics() {
    if (graphics != null) return
    graphics = Graphics { SourceStore(appContext, storage, handler, loader) { if (visible) requestFrame() else withGraphics { it.sources.finishParking() } } }
    loadedScenes = emptyList()
    if (!visible) graphics?.sources?.stopVideos()
  }

  private fun attachSurface() {
    try {
      createGraphics()
      surface?.let { graphics?.attach(it) }
      screenRate.attach(surface as? Surface)
      graphicsFailures = 0
      loadScenes()
      redrawNow()
    } catch (e: RuntimeException) {
      graphicsFailures++
      dropGraphics()
      val pause = backOff(graphicsFailures)
      Log.e(TAG, "Graphics could not start ($graphicsFailures in a row), next try in $pause ms", e)
      if (graphicsFailures == FAILURES_BEFORE_TELLING) callbacks.onProblem(RendererProblem.GraphicsUnavailable)
      handler.removeCallbacks(recover)
      if (visible) handler.postDelayed(recover, pause)
    }
  }

  /** Tries again after a failure: a few bad frames only need another go, more than that needs a fresh context. */
  private fun recoverGraphics() {
    if (surface == null || !visible) return
    if (graphics?.hasWindow == true && frameFailures % FAILURES_BEFORE_RESTART != 0) return redrawNow()
    dropGraphics()
    attachSurface()
  }

  private fun dropGraphics() {
    cancelFrame()
    val g = graphics ?: return
    graphics = null
    loadedScenes = emptyList()
    try {
      g.release()
    } catch (e: RuntimeException) {
      Log.w(TAG, "The old graphics context did not close cleanly", e)
    }
  }

  private fun backOff(failures: Int): Long = min(MAX_RETRY_MS, FIRST_RETRY_MS shl min(failures - 1, 10))

  // ---------------- What is on screen ----------------

  private fun applyVisible(v: Boolean) {
    if (v == visible) return
    visible = v
    if (!v) {
      tilt.stop()
      cancelFrame()
      screenRate.pause()
      for (r in listOf(minuteTick, wake, recover)) handler.removeCallbacks(r)
      handler.postDelayed(stopDecoders, HIDDEN_DECODER_TIMEOUT_MS)
      return
    }
    handler.removeCallbacks(stopDecoders)
    lastInteractionMs = SystemClock.uptimeMillis()
    clockMovedAt = 0L
    refreshAllTexts = true
    frameFailures = 0
    graphicsFailures = 0
    if (surface != null && graphics?.hasWindow != true) attachSurface()
    withGraphics { it.sources.startVideos() }
    updateTiltSensor()
    scheduleMinuteTick()
    conditions.refresh()
    recheckRules()
  }

  private fun recheckRules() {
    changeScenes { director.checkRules(visible) }
    redrawNow()
  }

  /** Runs [change] on the director, then loads what is needed now. */
  private inline fun changeScenes(change: () -> Unit) {
    moveClock()
    change()
    currentSceneId = director.currentSceneId
    loadScenesIfChanged()
    dirty = true
    requestFrame()
  }

  private fun loadScenesIfChanged() {
    if (graphics != null && director.scenesNeeded().map { it.id } != loadedScenes) loadScenes()
  }

  /** Loads the media of every scene needed now and frees the rest. */
  private fun loadScenes() {
    withGraphics { g ->
      g.sources.screenW = width
      g.sources.screenH = height
      val p = project
      if (p == null) {
        g.sources.releaseAll()
      } else {
        g.sources.imageScale = if (p.settings.energy == Energy.SAVER) 1.0f else 1.5f
        val scenes = director.scenesNeeded()
        scenes.forEach { g.sources.prepare(it, p) }
        g.sources.retainOnly(scenes, p)
      }
      loadedScenes = director.scenesNeeded().map { it.id }
      g.drawer.retainBlurs(loadedScenes.toSet())
    }
    updateTiltSensor()
    scheduleMinuteTick()
  }

  private fun updateTiltSensor() {
    val p = project
    val byTilt = director.byTilt
    val wanted = visible && tiltAllowed && manualTilt == null && p != null &&
      (byTilt || director.scenesNeeded().any { SceneLogic.sceneUsesTilt(it) })
    // Tilt scenes keep a held angle; otherwise the rest pose slowly follows how the phone is held.
    tilt.follow = !byTilt
    tilt.lowRate = p?.settings?.energy == Energy.SAVER
    if (wanted) tilt.start() else tilt.stop()
  }

  /** Wakes a still wallpaper once a minute when it shows the time or has scenes with time or battery rules. */
  private fun scheduleMinuteTick() {
    handler.removeCallbacks(minuteTick)
    val p = project ?: return
    if (!visible) return
    val sources = graphics?.sources
    val needed = p.settings.dayCycle > 0f ||
      (director.auto && p.scenes.any { it.timeWindow != null || it.batteryBelow > 0 }) ||
      director.scenesNeeded().any { s -> sources?.hasClockText(s.id) == true || SceneLogic.sceneUsesClock(s) }
    if (!needed) return
    val now = System.currentTimeMillis()
    handler.postDelayed(minuteTick, 60_000L - now % 60_000L + 50L)
  }

  // ---------------- Frame loop ----------------

  private fun markInteractive() {
    lastInteractionMs = SystemClock.uptimeMillis()
    interactiveUntilMs = lastInteractionMs + INTERACTIVE_MS
    redrawNow()
  }

  private fun redrawNow() {
    dirty = true
    requestFrame()
  }

  /** Asks for a frame at the next refresh that may be drawn, sleeping through the ones before it. */
  private fun requestFrame() {
    if (!visible || released || graphics?.hasWindow != true) return
    val at = pacer.wakeAt(frameInterval())
    if (scheduledForNanos != NOT_SCHEDULED && scheduledForNanos <= at + 1_000_000L) return
    cancelFrame()
    scheduledForNanos = at
    val delayMs = (at.coerceAtLeast(0L) - ASK_AHEAD_NANOS - System.nanoTime()) / 1_000_000L
    if (delayMs > 0) Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, delayMs)
    else Choreographer.getInstance().postFrameCallback(frameCallback)
  }

  private fun cancelFrame() {
    if (scheduledForNanos == NOT_SCHEDULED) return
    Choreographer.getInstance().removeFrameCallback(frameCallback)
    scheduledForNanos = NOT_SCHEDULED
  }

  /** Null while the wallpaper is frozen (battery saver "pause", overheating). */
  private fun frameInterval(): Long? {
    val settings = project?.settings ?: return null
    return FrameRate.choose(settings, batterySaverOn, thermal, isInteractive())?.let { FramePacer.SECOND / it }
  }

  private fun isInteractive() = SystemClock.uptimeMillis() < interactiveUntilMs

  private fun onFrame(frameNanos: Long) {
    val g = graphics ?: return
    if (!visible || !g.hasWindow) return
    if (!pacer.isDue(frameNanos, frameInterval())) return requestFrame() // one refresh early: nothing to do yet
    framesWoken++
    try {
      check(g.enter()) { "The graphics context can't be used" }
      frame(g, frameNanos)
      frameFailures = 0
    } catch (e: RuntimeException) {
      onFrameFailed(e)
    } catch (e: OutOfMemoryError) {
      onFrameFailed(e)
    }
  }

  private fun onFrameFailed(e: Throwable) {
    frameFailures++
    val pause = backOff(frameFailures)
    Log.e(TAG, "Frame failed ($frameFailures in a row), next try in $pause ms", e)
    handler.removeCallbacks(recover)
    handler.postDelayed(recover, pause)
  }

  private fun frame(g: Graphics, frameNanos: Long) {
    val p = project
    val interval = frameInterval()
    val frozen = p == null || isFrozen(p)
    moveClock(frameNanos)

    loadScenesIfChanged()
    val view = director.advance(tiltDegrees())
    currentSceneId = director.currentSceneId
    loadScenesIfChanged()

    // Take the picture asked for last time, then ask for the next one. The other way round the next picture would
    // often not have arrived yet, and a 60 fps video would show every other frame twice.
    if (g.sources.latchVideos()) dirty = true
    if (!frozen) g.sources.tickVideos { id -> director.sceneTimeMs(id, view)?.let { (it * 1000.0).toLong() } }
    if (g.sources.refreshTexts(System.currentTimeMillis(), loadedScenes.toSet(), refreshAllTexts)) dirty = true
    refreshAllTexts = false

    val taps = touches.active(p?.settings?.touch?.kind ?: TouchKind.NONE, director.clockMs)
    val moving = !frozen &&
      (director.inTransition || taps.isNotEmpty() || view.scenes.any { SceneLogic.sceneIsAnimated(it, p, timeSec(it, view)) })
    // Whatever just stopped gets one more frame, in its final place.
    if (wasMoving && !moving) dirty = true
    wasMoving = moving

    val waiting = isWaitingForMedia(g, p, view)
    if ((dirty || moving) && !waiting && pacer.isDue(frameNanos, interval)) {
      pacer.drawn(frameNanos, interval)
      // While the picture follows a hand, showing it sooner matters more than showing it evenly.
      draw(g, p, view, taps, if (moving && !isInteractive()) pacer.showAtNanos() else null)
      framesDrawn++
      dirty = false
    }
    screenRate.update()
    if (moving || dirty) requestFrame() else if (!frozen) scheduleWake()
  }

  private fun isFrozen(p: Project): Boolean = frameInterval() == null || userPaused || isResting(p)

  /**
   * Real time while visible, stopped while frozen. A still wallpaper draws no frames, so the clock also has to catch
   * up when something happens: a tap or a scene change must start now, not when the last frame was drawn.
   */
  private fun moveClock(nowNanos: Long = System.nanoTime()) {
    val p = project
    if (!visible || p == null || isFrozen(p)) {
      clockMovedAt = 0L
      return
    }
    if (clockMovedAt != 0L) director.clockMs += (nowNanos - clockMovedAt).coerceAtLeast(0L) / 1_000_000.0
    clockMovedAt = maxOf(nowNanos, clockMovedAt)
  }

  /** Battery saver: once the phone has been still for a while, animations rest until it's used again. */
  private fun isResting(p: Project): Boolean =
    p.settings.energy == Energy.SAVER && director.auto && !director.inTransition &&
      SystemClock.uptimeMillis() - lastInteractionMs > REST_AFTER_MS

  /** Keeps the last picture up (for a moment) while a new scene's media loads, instead of flashing black. */
  private fun isWaitingForMedia(g: Graphics, p: Project?, view: StageView): Boolean {
    val loaded = p == null || view.scenes.all { g.sources.sceneSettled(it, p) }
    if (loaded) {
      waitingForMediaSince = 0L
      return false
    }
    val now = SystemClock.uptimeMillis()
    if (waitingForMediaSince == 0L) waitingForMediaSince = now
    return now - waitingForMediaSince < MEDIA_WAIT_MS
  }

  /** While idle, wake up in time for the next timed event (scene timer, end of an intro). */
  private fun scheduleWake() {
    handler.removeCallbacks(wake)
    val waitMs = director.nextEventInMs() ?: return
    handler.postDelayed(wake, waitMs.toLong().coerceIn(16L, 3_600_000L))
  }

  private fun tiltDegrees(): Float {
    val forward = project?.switching?.byTilt?.forward == true
    val manual = manualTilt ?: return if (forward) tilt.degY else tilt.degX
    return (if (forward) manual.second else manual.first) * MANUAL_TILT_DEG
  }

  private fun timeSec(scene: Scene, view: StageView): Float = ((director.sceneTimeMs(scene.id, view) ?: 0.0) / 1000.0).toFloat()

  private fun motionFor(scene: Scene, view: StageView): MotionInput {
    val (tx, ty) = manualTilt ?: (tilt.x to tilt.y)
    return MotionInput(timeSec = timeSec(scene, view), swipe = swipe, tiltX = tx, tiltY = ty, hour = conditions.minuteOfDay / 60f)
  }

  private fun draw(g: Graphics, p: Project?, view: StageView, taps: List<TouchFx>, notBeforeNanos: Long?) {
    if (width <= 0 || height <= 0) return
    val painter = g.painter
    val day = p?.settings?.dayCycle ?: 0f
    painter.setScreenWidth(width)
    painter.screenZoom = if (p?.settings?.zoomOnShade == true) 1f + 0.07f * shadeZoom else 1f
    painter.dayTint = if (day > 0f) SceneLogic.dayTint(conditions.minuteOfDay, day) else null
    g.composer.draw(view, p ?: EMPTY, width, height, { motionFor(it, view) }, taps)
    view.scenes.firstOrNull()?.let { lastMotion = motionFor(it, view) }
    g.show(notBeforeNanos)
  }

  // Last in the class so every field above is set before the drawing thread starts using them.
  init {
    post { attachSurface() }
  }

  private companion object {
    const val TAG = "LwmRenderer"
    const val NOT_SCHEDULED = Long.MAX_VALUE

    /** Android plans refreshes ahead: asked later than this, it often skips the one we want. */
    const val ASK_AHEAD_NANOS = 10_000_000L
    const val HIDDEN_DECODER_TIMEOUT_MS = 10_000L
    const val INTERACTIVE_MS = 450L
    const val REST_AFTER_MS = 20_000L
    const val MEDIA_WAIT_MS = 1500L
    const val SURFACE_WAIT_MS = 2000L
    const val FIRST_RETRY_MS = 250L
    const val MAX_RETRY_MS = 15_000L
    const val FAILURES_BEFORE_RESTART = 3
    const val FAILURES_BEFORE_TELLING = 4

    /** The editor's fake tilt (-1..1) counts as this many degrees for tilt scenes. */
    const val MANUAL_TILT_DEG = 40f
    val EMPTY = Project(id = "", scenes = emptyList())
  }
}
