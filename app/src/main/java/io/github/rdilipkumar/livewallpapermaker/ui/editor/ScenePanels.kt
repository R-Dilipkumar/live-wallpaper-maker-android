package io.github.rdilipkumar.livewallpapermaker.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.rdilipkumar.livewallpapermaker.engine.model.AnimProperty
import io.github.rdilipkumar.livewallpapermaker.engine.model.BatteryBehavior
import io.github.rdilipkumar.livewallpapermaker.engine.model.Direction
import io.github.rdilipkumar.livewallpapermaker.engine.model.Easing
import io.github.rdilipkumar.livewallpapermaker.engine.model.Energy
import io.github.rdilipkumar.livewallpapermaker.engine.model.Keyframe
import io.github.rdilipkumar.livewallpapermaker.engine.model.KeyframeTrack
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Motion
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionPreset
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneLogic
import io.github.rdilipkumar.livewallpapermaker.engine.model.ScreenFilter
import io.github.rdilipkumar.livewallpapermaker.engine.model.TimeWindow
import io.github.rdilipkumar.livewallpapermaker.engine.model.TouchKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType
import io.github.rdilipkumar.livewallpapermaker.ui.ChipRow
import io.github.rdilipkumar.livewallpapermaker.ui.ColorPickerDialog
import io.github.rdilipkumar.livewallpapermaker.ui.ColorSwatch
import io.github.rdilipkumar.livewallpapermaker.ui.Help
import io.github.rdilipkumar.livewallpapermaker.ui.HelpIcon
import io.github.rdilipkumar.livewallpapermaker.ui.HelpLabel
import io.github.rdilipkumar.livewallpapermaker.ui.Hint
import io.github.rdilipkumar.livewallpapermaker.ui.LabeledSlider
import io.github.rdilipkumar.livewallpapermaker.ui.SectionTitle
import io.github.rdilipkumar.livewallpapermaker.ui.SwitchRow
import io.github.rdilipkumar.livewallpapermaker.ui.nice
import io.github.rdilipkumar.livewallpapermaker.ui.percent
import io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

private fun propRange(p: AnimProperty): ClosedFloatingPointRange<Float> = when (p) {
  AnimProperty.X, AnimProperty.Y -> -1f..1f
  AnimProperty.SCALE -> 0.1f..4f
  AnimProperty.ROTATION -> -360f..360f
  AnimProperty.OPACITY -> 0f..1f
}

private fun propDefault(p: AnimProperty): Float = when (p) {
  AnimProperty.SCALE, AnimProperty.OPACITY -> 1f
  else -> 0f
}

/** Keyframe values in the same units as the rest of the app. */
private fun propFormat(p: AnimProperty): (Float) -> String = when (p) {
  AnimProperty.X, AnimProperty.Y, AnimProperty.OPACITY -> ::percent
  AnimProperty.SCALE -> { v -> "%.2fx".format(v) }
  AnimProperty.ROTATION -> { v -> "${v.roundToInt()}°" }
}

private fun propLabel(p: AnimProperty) = when (p) {
  AnimProperty.X -> "Move left/right"
  AnimProperty.Y -> "Move up/down"
  AnimProperty.SCALE -> "Size"
  AnimProperty.ROTATION -> "Turn"
  AnimProperty.OPACITY -> "Opacity"
}

/** Sliders rarely stop exactly on 0, so values that show as 0% become a real 0 (no movement). */
private fun snapZero(v: Float) = if (abs(v) < 0.005f) 0f else v

private fun depthLabel(v: Float) = if (v == 0f) "Off" else percent(v)

@Composable
fun MotionPanel(editor: ProjectEditor, photos: PhotoEditing, layer: Layer?, controller: PreviewController, all: Boolean) {
  if (layer == null) return NoLayer()
  val id = layer.id
  val m = layer.motion
  fun set(key: String?, f: (Motion) -> Motion) =
    editor.updateLayer(id, key) { it.copy(motion = f(it.motion)) }

  SectionTitle("Depth", help = Help.DEPTH)
  Row(verticalAlignment = Alignment.CenterVertically) {
    val level = DEPTH_LEVELS.firstOrNull { (_, v) -> abs(v.first - m.swipeDepth) < 0.002f && abs(v.second - m.tiltDepth) < 0.002f }
    ChipRow(DEPTH_LEVELS, level, { it.first }, { (_, v) -> set(null) { it.copy(swipeDepth = v.first, tiltDepth = v.second) } }, Modifier.weight(1f))
    HelpIcon(Help.DEPTH_LEVEL, about = "Depth level")
  }
  if (all) LabeledSlider(
    "Swipe parallax", m.swipeDepth, -0.3f..0.3f, { v -> set("swipe") { it.copy(swipeDepth = snapZero(v)) } }, format = ::depthLabel,
    help = Help.SWIPE_PARALLAX,
  )
  if (all) LabeledSlider(
    "Tilt parallax", m.tiltDepth, -0.2f..0.2f, { v -> set("tilt") { it.copy(tiltDepth = snapZero(v)) } }, format = ::depthLabel,
    help = Help.TILT_PARALLAX,
  )
  if (layer.particles?.followTilt == true) Hint("\"Fall with gravity\" is on in the Edit tab, so tilting still blows these sideways.")

  SectionTitle("Animation", help = Help.ANIMATION)
  ChipRow(MotionPreset.entries, m.preset, { if (it == MotionPreset.NONE) "None" else nice(it.name) }, { p -> set(null) { it.copy(preset = p) } })
  if (m.preset != MotionPreset.NONE) {
    val spin = m.preset == MotionPreset.SPIN // turns steadily: it has a direction and a speed, but no strength
    if (spin) SwitchRow("Spin the other way", m.presetReverse, { v -> set(null) { it.copy(presetReverse = v) } })
    else LabeledSlider("Amount", m.presetAmount, 0f..1f, { v -> set("pa") { it.copy(presetAmount = v) } }, format = ::percent, help = Help.ANIM_AMOUNT)
    if (all || spin) LabeledSlider(
      "Cycle length", m.presetPeriodSec, 1f..60f, { v -> set("pp") { it.copy(presetPeriodSec = v) } }, format = { "%.1f s".format(it) },
      help = Help.ANIM_CYCLE,
    )
  }

  if (layer.type == LayerType.MEDIA) MovingPartsSection(editor, photos, layer)
  ReactionsSection(editor, layer)

  if (all) {
  SectionTitle("Keyframes", help = Help.KEYFRAMES)
  m.keyframes.forEachIndexed { ti, track ->
    fun setTrack(key: String?, f: (KeyframeTrack) -> KeyframeTrack) =
      set(key) { mo -> mo.copy(keyframes = mo.keyframes.toMutableList().also { it[ti] = f(it[ti]) }) }
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
      Column(Modifier.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(propLabel(track.property), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
          IconButton(onClick = { set(null) { mo -> mo.copy(keyframes = mo.keyframes.filterIndexed { i, _ -> i != ti }) } }) { Icon(Icons.Default.Delete, "Remove track") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          ChipRow(LoopMode.entries, track.loop, { nice(it.name) }, { l -> setTrack(null) { it.copy(loop = l) } }, Modifier.weight(1f))
          HelpIcon(Help.KEY_LOOP, about = "Keyframe loop")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          ChipRow(Easing.entries, track.easing, { nice(it.name) }, { e -> setTrack(null) { it.copy(easing = e) } }, Modifier.weight(1f))
          HelpIcon(Help.KEY_EASING, about = "Easing")
        }
        track.keys.forEachIndexed { ki, key ->
          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              LabeledSlider("Key ${ki + 1} time", key.timeSec, 0f..30f, { v ->
                setTrack("k$ti-$ki-t") { tr -> tr.copy(keys = tr.keys.toMutableList().also { it[ki] = key.copy(timeSec = (v * 10).roundToInt() / 10f) }) }
              }, format = { "%.1f s".format(it) })
              LabeledSlider("Value", key.value, propRange(track.property), { v ->
                setTrack("k$ti-$ki-v") { tr -> tr.copy(keys = tr.keys.toMutableList().also { it[ki] = key.copy(value = v) }) }
              }, format = propFormat(track.property))
            }
            IconButton(onClick = { setTrack(null) { tr -> tr.copy(keys = tr.keys.filterIndexed { i, _ -> i != ki }) } }) { Icon(Icons.Default.Delete, "Remove key") }
          }
        }
        TextButton(onClick = {
          setTrack(null) { tr ->
            val last = tr.keys.maxOfOrNull { it.timeSec } ?: -2f
            tr.copy(keys = tr.keys + Keyframe((last + 2f).coerceAtMost(30f), tr.keys.lastOrNull()?.value ?: propDefault(tr.property)))
          }
        }) {
          Icon(Icons.Default.Add, null)
          Text("Add key")
        }
      }
    }
  }
  Hint("Add a track:")
  ChipRow(AnimProperty.entries, null, { propLabel(it) }, { p ->
    val d = propDefault(p)
    val end = when (p) {
      AnimProperty.X, AnimProperty.Y -> 0.1f
      AnimProperty.SCALE -> 1.2f
      AnimProperty.ROTATION -> 30f
      AnimProperty.OPACITY -> 0.3f
    }
    set(null) { it.copy(keyframes = it.keyframes + KeyframeTrack(p, listOf(Keyframe(0f, d), Keyframe(3f, end)), LoopMode.PING_PONG)) }
  })
  }
  PreviewTime(controller)
}

/** The renderer's clock isn't something Compose can watch, so look at it a few times a second. */
@Composable
private fun PreviewTime(controller: PreviewController) {
  val seconds by produceState(controller.renderer.sceneTimeSec) {
    while (true) {
      value = controller.renderer.sceneTimeSec
      delay(100)
    }
  }
  Hint("Preview time: %.1f s".format(seconds))
}

private val TIMERS = listOf(0, 10, 20, 30, 60, 120, 300, 600, 1800, 3600)
private fun timerLabel(s: Int) = when {
  s == 0 -> "Off"
  s < 60 -> "${s}s"
  s < 3600 -> "${s / 60} min"
  else -> "${s / 3600} h"
}

/** Quick depth choices (swipe, tilt); the exact sliders are under All options. */
private val DEPTH_LEVELS = listOf("Off" to (0f to 0f), "Subtle" to (0.03f to 0.025f), "Medium" to (0.06f to 0.05f), "Strong" to (0.1f to 0.09f))

private fun hourLabel(minute: Int): String = "%02d:%02d".format(minute / 60 % 24, minute % 60)

@Composable
fun ScenesPanel(
  editor: ProjectEditor,
  say: (String) -> Unit,
  project: Project,
  scene: Scene?,
  controller: PreviewController,
  sim: PreviewSim,
  playing: Boolean,
  all: Boolean,
  onPlay: () -> Unit,
) {
  if (scene == null) return
  val scope = rememberCoroutineScope()
  var colorPicker by remember { mutableStateOf<String?>(null) }
  SectionTitle("Scenes", help = Help.SCENES)
  ChipRow(project.scenes, scene, { s -> (if (s.isIntro) "▶ " else "") + s.name }, { s ->
    editor.selectedSceneId.value = s.id
    editor.selectedLayerId.value = s.layers.lastOrNull()?.id
  })
  Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { editor.addScene() }) { Icon(Icons.Default.Add, "New scene") }
    IconButton(onClick = { editor.addScene(scene) }) { Icon(Icons.Default.ContentCopy, "Duplicate scene") }
    IconButton(onClick = { editor.moveScene(scene.id, forward = false) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Move earlier") }
    IconButton(onClick = { editor.moveScene(scene.id, forward = true) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Move later") }
    IconButton(onClick = { editor.deleteScene(scene.id) }) { Icon(Icons.Default.Delete, "Delete scene") }
  }
  if (all) OutlinedTextField(
    scene.name, { v -> editor.updateScene(scene.id, "name") { it.copy(name = v.take(30)) } }, label = { Text("Scene name") }, singleLine = true,
    modifier = Modifier.fillMaxWidth(),
  )
  if (all) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
    HelpLabel("Background colour", Help.SCENE_BG, Modifier.weight(1f))
    ColorSwatch(scene.background, onClick = { colorPicker = "bg" })
  }

  SectionTitle("Transition into this scene", help = Help.TRANSITION)
  val tr = scene.transitionIn
  ChipRow(
    TransitionType.entries, tr.type, { if (it == TransitionType.FLIP_3D) "3D flip" else nice(it.name) },
    { t -> editor.updateScene(scene.id, null) { it.copy(transitionIn = tr.copy(type = t)) } },
  )
  if (all && tr.type != TransitionType.CUT) {
    LabeledSlider(
      "Duration", tr.durationMs.toFloat(), 150f..4000f,
      { v -> editor.updateScene(scene.id, "tdur") { it.copy(transitionIn = tr.copy(durationMs = v.roundToInt())) } },
      format = { "%.1f s".format(it / 1000f) }, help = Help.TRANSITION_DURATION,
    )
  }
  if (all && tr.type in setOf(TransitionType.SLIDE, TransitionType.PUSH, TransitionType.WIPE, TransitionType.FLIP_3D, TransitionType.CUBE)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      ChipRow(
        Direction.entries, tr.direction, { nice(it.name) },
        { d -> editor.updateScene(scene.id, null) { it.copy(transitionIn = tr.copy(direction = d)) } }, Modifier.weight(1f),
      )
      HelpIcon(Help.TRANSITION_DIRECTION, about = "Transition direction")
    }
  }
  if (all && tr.type == TransitionType.FADE_COLOR) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Fade colour", Modifier.weight(1f))
      ColorSwatch(tr.color, onClick = { colorPicker = "fade" })
    }
  }
  OutlinedButton(onClick = {
    val other = project.scenes.firstOrNull { it.id != scene.id }
    if (other == null) say("Add another scene to see transitions") else scope.launch {
      controller.renderer.showScene(other.id, animate = false)
      delay(500)
      controller.renderer.showScene(scene.id, animate = true)
    }
  }) {
    Icon(Icons.Default.PlayArrow, null)
    Spacer(Modifier.width(4.dp))
    Text("Preview transition")
  }

  TiltScenesSection(editor, project, sim, playing, onPlay)

  if (all) {
  SectionTitle("When this scene plays", help = Help.WHEN_SCENE)
  val window = scene.timeWindow
  SwitchRow(
    "Only at certain hours", window != null, { on -> editor.updateScene(scene.id, null) { it.copy(timeWindow = if (on) TimeWindow() else null) } },
    help = Help.ONLY_HOURS,
  )
  if (window != null) {
    LabeledSlider(
      "From", window.startMinute.toFloat(), 0f..1410f,
      { v -> editor.updateScene(scene.id, "tw1") { it.copy(timeWindow = window.copy(startMinute = (v / 30).roundToInt() * 30)) } },
      format = { hourLabel(it.roundToInt()) },
    )
    LabeledSlider(
      "Until", window.endMinute.toFloat(), 0f..1410f,
      { v -> editor.updateScene(scene.id, "tw2") { it.copy(timeWindow = window.copy(endMinute = (v / 30).roundToInt() * 30)) } },
      format = { hourLabel(it.roundToInt()) },
    )
  }
  SwitchRow(
    "Only while charging", scene.onlyWhileCharging, { v -> editor.updateScene(scene.id, null) { it.copy(onlyWhileCharging = v) } },
    help = Help.ONLY_CHARGING,
  )
  HelpLabel("Show on", Help.SHOW_ON, Modifier.padding(top = 4.dp))
  ChipRow(ScreenFilter.entries, scene.showOn, {
    when (it) {
      ScreenFilter.ANY -> "Both screens"
      ScreenFilter.LOCK_SCREEN -> "Lock screen"
      ScreenFilter.HOME_SCREEN -> "Home screen"
    }
  }, { f -> editor.updateScene(scene.id, null) { it.copy(showOn = f) } })
  LabeledSlider("Only when battery is below", scene.batteryBelow.toFloat(), 0f..60f, { v ->
    editor.updateScene(scene.id, "battery") { it.copy(batteryBelow = ((v / 5).roundToInt() * 5)) }
  }, format = { if (it < 1f) "Off" else "${it.roundToInt()}%" }, help = Help.BATTERY_BELOW)
  SwitchRow(
    "Unlock intro", scene.isIntro, { v -> editor.updateScene(scene.id, null) { it.copy(isIntro = v) } },
    "Plays once each time you unlock, then the normal scene returns", help = Help.UNLOCK_INTRO,
  )
  if (scene.isIntro) {
    LabeledSlider(
      "Intro length", scene.introDurationSec, 0f..30f,
      { v -> editor.updateScene(scene.id, "intro") { it.copy(introDurationSec = (v * 2).roundToInt() / 2f) } },
      format = { if (it == 0f) "One loop" else "%.1f s".format(it) }, help = Help.INTRO_LENGTH,
    )
  }
  Hint("Tap \"Play as wallpaper\" on the preview to try timers, intros, the lock screen and these rules.")
  TryInPreview(sim, playing)
  }

  SectionTitle("Switching scenes", help = Help.SWITCHING)
  val sw = project.switching
  HelpLabel("Next scene every", Help.TIMER)
  ChipRow(TIMERS, TIMERS.minByOrNull { abs(it - sw.timerSec) }, ::timerLabel, { t -> editor.updateSwitching("timer") { it.copy(timerSec = t) } })
  if (all) SwitchRow("Next scene when unlocking", sw.onUnlock, { v -> editor.updateSwitching("unlock") { it.copy(onUnlock = v) } }, help = Help.NEXT_UNLOCK)
  if (all) SwitchRow(
    "Next scene on double-tap", sw.onDoubleTap, { v -> editor.updateSwitching("tap") { it.copy(onDoubleTap = v) } },
    "Double-tap an empty spot on the home screen (works on most launchers)", help = Help.NEXT_DOUBLE_TAP,
  )
  if (all) SwitchRow("Random order", sw.shuffle, { v -> editor.updateSwitching("shuffle") { it.copy(shuffle = v) } }, help = Help.SHUFFLE)

  colorPicker?.let { which ->
    ColorPickerDialog(if (which == "bg") scene.background else tr.color, onDismiss = { colorPicker = null }, onPick = { c ->
      editor.updateScene(scene.id, null) { if (which == "bg") it.copy(background = c) else it.copy(transitionIn = it.transitionIn.copy(color = c)) }
      colorPicker = null
    })
  }
}

@Composable
fun WallpaperPanel(editor: ProjectEditor, project: Project, sim: PreviewSim, all: Boolean) {
  val s = project.settings
  var tapColour by remember { mutableStateOf(false) }
  SectionTitle("Battery use", help = Help.ENERGY)
  ChipRow(Energy.entries, s.energy, {
    when (it) {
      Energy.SAVER -> "Battery saver"
      Energy.BALANCED -> "Balanced"
      Energy.SMOOTH -> "Smooth"
    }
  }, { e -> editor.updateSettings("energy") { it.copy(energy = e) } })
  val moving = project.scenes.filter { SceneLogic.sceneIsAnimated(it, project) }
  val tilts = project.switching.byTilt != null || project.scenes.any { SceneLogic.sceneUsesTilt(it) }
  Hint(
    if (moving.isEmpty() && tilts) "This wallpaper is still: it only redraws when you tilt or swipe. While you can see it, it also reads the motion sensor, which uses a little battery."
    else if (moving.isEmpty()) "This wallpaper is still: it's drawn once, then only again when something changes."
    else "Moving scenes (${moving.joinToString { it.name }}) redraw while you can see them, and stop when the screen is off or an app covers them.",
  )
  SectionTitle("When you tap the home screen", help = Help.TAP_EFFECT)
  ChipRow(TouchKind.entries, s.touch.kind, {
    when (it) {
      TouchKind.NONE -> "Nothing"
      TouchKind.RIPPLE -> "Water ripple"
      TouchKind.SPARKLES -> "Sparkles"
      TouchKind.GLOW -> "Glow"
    }
  }, { k -> editor.updateSettings("touch") { it.copy(touch = it.touch.copy(kind = k)) } })
  if (s.touch.kind != TouchKind.NONE) {
    LabeledSlider(
      "Size", s.touch.size, 0.5f..2f, { v -> editor.updateSettings("touchsize") { it.copy(touch = it.touch.copy(size = v)) } },
      format = { "%.1fx".format(it) }, help = Help.TAP_SIZE,
    )
    if (s.touch.kind != TouchKind.RIPPLE) Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Colour", Modifier.weight(1f))
      ColorSwatch(s.touch.color, onClick = { tapColour = true })
    }
    Hint("Tap \"Play as wallpaper\" on the preview, then tap the preview to try. On the phone, tap an empty spot of the home screen.")
  }
  SectionTitle("Colours that follow the day", help = Help.DAY_COLOURS)
  LabeledSlider(
    "Strength", s.dayCycle, 0f..1f, { v -> editor.updateSettings("day") { it.copy(dayCycle = v) } },
    format = { if (it == 0f) "Off" else percent(it) },
  )
  Hint("Warm mornings, golden evenings, cool blue nights.")
  if (s.dayCycle > 0f) TimeSlider(sim)
  if (tapColour) {
    ColorPickerDialog(s.touch.color, onDismiss = { tapColour = false }, onPick = { c ->
      editor.updateSettings("touchcolour") { it.copy(touch = it.touch.copy(color = c)) }
      tapColour = false
    })
  }
  if (!all) return
  SectionTitle("Smoothness", help = Help.FPS)
  ChipRow(listOf(15, 24, 30, 60), s.fpsCap, { "$it fps" }, { f -> editor.updateSettings("fps") { it.copy(fpsCap = f) } })
  Hint("30 fps looks smooth and saves battery. Videos never play faster than they were made.")
  SectionTitle("Battery Saver on", help = Help.BATTERY_SAVER)
  ChipRow(BatteryBehavior.entries, s.batterySaver, {
    when (it) {
      BatteryBehavior.KEEP -> "Keep playing"
      BatteryBehavior.REDUCE -> "Slow down"
      BatteryBehavior.PAUSE -> "Pause"
    }
  }, { b -> editor.updateSettings("battery") { it.copy(batterySaver = b) } })
  SwitchRow(
    "Zoom in when the notification shade opens", s.zoomOnShade, { v -> editor.updateSettings("zoom") { it.copy(zoomOnShade = v) } },
    help = Help.SHADE_ZOOM,
  )
  SectionTitle("Good to know")
  Hint("• The wallpaper only draws while you can see it, and still scenes are only redrawn when something changes.")
  Hint("• Swipe parallax and double-tap depend on your launcher.")
  Hint("• Keep to 2 videos per scene; more can be too much for some phones.")
  Hint("• Videos play without sound.")
  Spacer(Modifier.padding(8.dp))
  Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
    Column(Modifier.padding(12.dp)) {
      Text(
        "${project.scenes.size} scenes · ${project.scenes.sumOf { it.layers.size }} layers · ${project.assets.size} media files",
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

/** Lets the time of day be faked in the preview (for day colours and time rules). */
@Composable
fun TimeSlider(sim: PreviewSim) {
  val minute = sim.minute
  LabeledSlider(
    if (minute == null) "Preview time: now" else "Preview time",
    (minute ?: Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }).toFloat(),
    0f..1439f,
    { v -> sim.minute = ((v / 15).roundToInt() * 15).coerceAtMost(1439) },
    format = { hourLabel(it.roundToInt()) },
  )
  if (minute != null) TextButton(onClick = { sim.minute = null }) { Text("Back to the real time") }
}

@Composable
private fun TryInPreview(sim: PreviewSim, playing: Boolean) {
  Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
    Column(Modifier.padding(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Try it in the preview", style = MaterialTheme.typography.titleSmall)
        HelpIcon(Help.TRY_PREVIEW, about = "Try it in the preview")
      }
      if (!playing) Hint("These only matter while \"Play as wallpaper\" is on.")
      TimeSlider(sim)
      val battery = sim.battery
      LabeledSlider(
        if (battery == null) "Battery: real" else "Battery",
        (battery ?: 100).toFloat(), 1f..100f,
        { v -> sim.battery = v.roundToInt() },
        format = { "${it.roundToInt()}%" },
      )
      if (battery != null) TextButton(onClick = { sim.battery = null }) { Text("Back to the real battery") }
    }
  }
}
