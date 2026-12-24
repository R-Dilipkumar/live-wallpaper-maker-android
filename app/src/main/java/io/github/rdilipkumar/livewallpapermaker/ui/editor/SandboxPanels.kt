package io.github.rdilipkumar.livewallpapermaker.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.rdilipkumar.livewallpapermaker.engine.model.Easing
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.ReactInput
import io.github.rdilipkumar.livewallpapermaker.engine.model.ReactOutput
import io.github.rdilipkumar.livewallpapermaker.engine.model.Reaction
import io.github.rdilipkumar.livewallpapermaker.engine.model.TiltSwitch
import io.github.rdilipkumar.livewallpapermaker.engine.model.TransitionType
import io.github.rdilipkumar.livewallpapermaker.ui.ChipRow
import io.github.rdilipkumar.livewallpapermaker.ui.Help
import io.github.rdilipkumar.livewallpapermaker.ui.HelpIcon
import io.github.rdilipkumar.livewallpapermaker.ui.Hint
import io.github.rdilipkumar.livewallpapermaker.ui.LabeledSlider
import io.github.rdilipkumar.livewallpapermaker.ui.SectionTitle
import io.github.rdilipkumar.livewallpapermaker.ui.SwitchRow
import io.github.rdilipkumar.livewallpapermaker.ui.nice
import io.github.rdilipkumar.livewallpapermaker.ui.percent
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------- Reactions ----------------

private fun inputLabel(i: ReactInput) = when (i) {
  ReactInput.TILT_SIDE -> "Tilt left / right"
  ReactInput.TILT_FORWARD -> "Tilt forward / back"
  ReactInput.SWIPE -> "Page swipe"
  ReactInput.TIME_OF_DAY -> "Time of day"
}

private fun outputLabel(o: ReactOutput) = when (o) {
  ReactOutput.OPACITY -> "Opacity"
  ReactOutput.SIZE -> "Size"
  ReactOutput.TURN -> "Turn"
  ReactOutput.MOVE_X -> "Move left / right"
  ReactOutput.MOVE_Y -> "Move up / down"
  ReactOutput.BLUR -> "Blur"
  ReactOutput.BRIGHTNESS -> "Brightness"
  ReactOutput.HUE -> "Colour (hue)"
  ReactOutput.SATURATION -> "Colour strength"
}

private fun inputRange(i: ReactInput) = when (i) {
  ReactInput.TILT_SIDE, ReactInput.TILT_FORWARD -> -1f..1f
  ReactInput.SWIPE -> 0f..1f
  ReactInput.TIME_OF_DAY -> 0f..24f
}

private fun inputFormat(i: ReactInput, v: Float): String = when (i) {
  ReactInput.TILT_SIDE -> if (v == 0f) "upright" else "${(abs(v) * 24).roundToInt()}° ${if (v < 0) "left" else "right"}"
  ReactInput.TILT_FORWARD -> if (v == 0f) "upright" else "${(abs(v) * 24).roundToInt()}° ${if (v < 0) "back" else "forward"}"
  ReactInput.SWIPE -> if (v <= 0f) "first page" else if (v >= 1f) "last page" else percent(v)
  ReactInput.TIME_OF_DAY -> "%02d:%02d".format(v.toInt() % 24, ((v - v.toInt()) * 60).roundToInt().coerceAtMost(59))
}

private fun outputRange(o: ReactOutput) = when (o) {
  ReactOutput.OPACITY, ReactOutput.BLUR -> 0f..1f
  ReactOutput.SIZE -> 0.2f..3f
  ReactOutput.TURN, ReactOutput.HUE -> -180f..180f
  ReactOutput.MOVE_X, ReactOutput.MOVE_Y, ReactOutput.BRIGHTNESS -> -1f..1f
  ReactOutput.SATURATION -> 0f..2f
}

private fun outputFormat(o: ReactOutput, v: Float): String = when (o) {
  ReactOutput.OPACITY, ReactOutput.BLUR -> percent(v)
  ReactOutput.SIZE, ReactOutput.SATURATION -> "%.2fx".format(v)
  ReactOutput.TURN, ReactOutput.HUE -> "${v.roundToInt()}°"
  ReactOutput.MOVE_X, ReactOutput.MOVE_Y, ReactOutput.BRIGHTNESS -> percent(v)
}

private fun defaultsFor(i: ReactInput): Pair<Float, Float> = when (i) {
  ReactInput.TILT_SIDE, ReactInput.TILT_FORWARD -> -1f to 1f
  ReactInput.SWIPE -> 0f to 1f
  ReactInput.TIME_OF_DAY -> 18f to 21f
}

private fun defaultsFor(o: ReactOutput): Pair<Float, Float> = when (o) {
  ReactOutput.OPACITY -> 0f to 1f
  ReactOutput.SIZE -> 0.85f to 1.2f
  ReactOutput.TURN -> -25f to 25f
  ReactOutput.MOVE_X, ReactOutput.MOVE_Y -> -0.1f to 0.1f
  ReactOutput.BLUR -> 0.6f to 0f
  ReactOutput.BRIGHTNESS -> 0f to -0.35f
  ReactOutput.HUE -> -90f to 90f
  ReactOutput.SATURATION -> 0f to 1.4f
}

/** Ready-made reactions, so people can start from something that works. */
private val REACTION_PRESETS = listOf(
  "Appear when tilted right" to Reaction(ReactInput.TILT_SIDE, ReactOutput.OPACITY, 0.1f, 0.8f, 0f, 1f),
  "Disappear when tilted right" to Reaction(ReactInput.TILT_SIDE, ReactOutput.OPACITY, 0.1f, 0.8f, 1f, 0f),
  "Turn with the tilt" to Reaction(ReactInput.TILT_SIDE, ReactOutput.TURN, -1f, 1f, -25f, 25f),
  "Grow when tilted forward" to Reaction(ReactInput.TILT_FORWARD, ReactOutput.SIZE, -1f, 1f, 0.85f, 1.25f),
  "Colours shift with the tilt" to Reaction(ReactInput.TILT_SIDE, ReactOutput.HUE, -1f, 1f, -90f, 90f),
  "Blurry until tilted" to Reaction(ReactInput.TILT_SIDE, ReactOutput.BLUR, 0f, 0.8f, 0.6f, 0f),
  "Fade in across pages" to Reaction(ReactInput.SWIPE, ReactOutput.OPACITY, 0f, 1f, 0f, 1f),
  "Slide across pages" to Reaction(ReactInput.SWIPE, ReactOutput.MOVE_X, 0f, 1f, 0.25f, -0.25f),
  "Fade in each evening (18–20 h)" to Reaction(ReactInput.TIME_OF_DAY, ReactOutput.OPACITY, 18f, 20f, 0f, 1f),
  "Darker at night" to Reaction(ReactInput.TIME_OF_DAY, ReactOutput.BRIGHTNESS, 17f, 21f, 0f, -0.35f),
  "Make my own" to Reaction(ReactInput.TILT_SIDE, ReactOutput.OPACITY, -1f, 1f, 0f, 1f),
)

/** Sandbox rules for one layer: "when this input moves, change that". */
@Composable
fun ReactionsSection(editor: ProjectEditor, layer: Layer) {
  val id = layer.id
  var menu by remember { mutableStateOf(false) }
  fun setAt(i: Int, key: String?, f: (Reaction) -> Reaction) =
    editor.updateLayer(id, key?.let { "r$i-$it" }) { l -> l.copy(reactions = l.reactions.toMutableList().also { it[i] = f(it[i]) }) }

  Row(verticalAlignment = Alignment.CenterVertically) {
    SectionTitle("Reactions", Modifier.weight(1f), help = Help.REACTIONS)
    Box {
      OutlinedButton(onClick = { menu = true }) {
        Icon(Icons.Default.Add, null)
        Text("Add")
      }
      DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        REACTION_PRESETS.forEach { (name, r) ->
          DropdownMenuItem(text = { Text(name) }, onClick = {
            menu = false
            editor.updateLayer(id, null) { it.copy(reactions = it.reactions + r) }
          })
        }
      }
    }
  }
  if (layer.reactions.isEmpty()) Hint("Make this layer react: fade in when you tilt, turn with the tilt, change across pages or with the time of day.")
  layer.reactions.forEachIndexed { i, r ->
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
      Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("When…", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
          HelpIcon(Help.REACT_INPUT, about = "What it reacts to")
          IconButton(onClick = { editor.updateLayer(id, null) { l -> l.copy(reactions = l.reactions.filterIndexed { j, _ -> j != i }) } }) {
            Icon(Icons.Default.Delete, "Remove this reaction")
          }
        }
        ChipRow(ReactInput.entries, r.input, ::inputLabel, { inp ->
          val (a, b) = defaultsFor(inp)
          setAt(i, null) { it.copy(input = inp, inFrom = a, inTo = b) }
        })
        val ir = inputRange(r.input)
        LabeledSlider("goes from", r.inFrom, ir, { v -> setAt(i, "if") { it.copy(inFrom = v) } }, format = { inputFormat(r.input, it) })
        LabeledSlider("to", r.inTo, ir, { v -> setAt(i, "it") { it.copy(inTo = v) } }, format = { inputFormat(r.input, it) })
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("…change", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
          HelpIcon(Help.REACT_OUTPUT, about = "What changes")
        }
        ChipRow(ReactOutput.entries, r.output, ::outputLabel, { out ->
          val (a, b) = defaultsFor(out)
          setAt(i, null) { it.copy(output = out, outFrom = a, outTo = b) }
        })
        val or = outputRange(r.output)
        LabeledSlider("from", r.outFrom, or, { v -> setAt(i, "of") { it.copy(outFrom = v) } }, format = { outputFormat(r.output, it) })
        LabeledSlider("to", r.outTo, or, { v -> setAt(i, "ot") { it.copy(outTo = v) } }, format = { outputFormat(r.output, it) })
        Row(verticalAlignment = Alignment.CenterVertically) {
          ChipRow(
            Easing.entries, r.easing, { it.name.lowercase().replace('_', ' ').replaceFirstChar { c -> c.uppercase() } },
            { e -> setAt(i, null) { it.copy(easing = e) } }, Modifier.weight(1f),
          )
          HelpIcon(Help.KEY_EASING, about = "Easing")
        }
      }
    }
  }
}

// ---------------- Tilt to switch scenes ----------------

private val TILT_LOOKS = listOf(
  TransitionType.CROSSFADE, TransitionType.DISSOLVE, TransitionType.WIPE, TransitionType.CIRCLE, TransitionType.SLIDE,
  TransitionType.PUSH, TransitionType.ZOOM_IN, TransitionType.BLUR, TransitionType.FLIP_3D, TransitionType.CUBE,
)

@Composable
fun TiltScenesSection(editor: ProjectEditor, project: Project, sim: PreviewSim, playing: Boolean, onPlay: () -> Unit) {
  val t = project.switching.byTilt
  SectionTitle("Tilt to switch scenes", help = Help.TILT_SCENES)
  SwitchRow("Tilt the phone to change the wallpaper", t != null, { on -> editor.updateSwitching("tilt") { it.copy(byTilt = if (on) TiltSwitch() else null) } })
  if (t == null) return
  fun set(key: String?, f: (TiltSwitch) -> TiltSwitch) = editor.updateSwitching("tilt-${key ?: "x"}") { it.copy(byTilt = f(it.byTilt ?: TiltSwitch())) }
  val count = project.scenes.count { !it.isIntro }
  if (count < 2) Hint("Add at least two scenes (+ above). The first shows upright, the next ones as you tilt further.")
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(
      listOf(false, true), t.bothWays, { if (it) "Left to right" else "Further = next" }, { v -> set(null) { it.copy(bothWays = v) } },
      Modifier.weight(1f),
    )
    HelpIcon(Help.TILT_WAY, about = "How tilting switches")
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(listOf(false, true), t.forward, { if (it) "Forward / back" else "Sideways" }, { v -> set(null) { it.copy(forward = v) } }, Modifier.weight(1f))
    HelpIcon(Help.TILT_AXIS, about = "Which way to tilt")
  }
  LabeledSlider(
    "Tilt to reach the last scene", t.angleDeg, 10f..60f, { v -> set("angle") { it.copy(angleDeg = v.roundToInt().toFloat()) } },
    format = { "${it.roundToInt()}°" }, help = Help.TILT_ANGLE,
  )
  LabeledSlider(
    "Blend", t.softness, 0f..1f, { v -> set("soft") { it.copy(softness = v) } }, format = { if (it < 0.03f) "Snap" else percent(it) },
    help = Help.TILT_SOFT,
  )
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(
      TILT_LOOKS, t.look, { if (it == TransitionType.FLIP_3D) "3D flip" else nice(it.name) }, { l -> set(null) { it.copy(look = l) } },
      Modifier.weight(1f),
    )
    HelpIcon(Help.TILT_LOOK, about = "Switch look")
  }
  if (!playing) {
    TextButton(onClick = onPlay) {
      Icon(Icons.Default.PlayArrow, null)
      Text("Try it in the preview")
    }
  } else {
    LabeledSlider("Pretend tilt", sim.tilt ?: 0f, -1f..1f, { v -> sim.tilt = v }, format = { "${(it * 40).roundToInt()}°" }, help = Help.TILT_TRY)
    if (sim.tilt != null) TextButton(onClick = { sim.tilt = null }) { Text("Use the real tilt") }
  }
}
