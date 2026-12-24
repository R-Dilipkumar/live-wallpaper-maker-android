package io.github.rdilipkumar.livewallpapermaker.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveArea
import io.github.rdilipkumar.livewallpapermaker.engine.model.LiveKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.MotionPreset
import io.github.rdilipkumar.livewallpapermaker.engine.model.ParticleKind
import io.github.rdilipkumar.livewallpapermaker.ui.ChipRow
import io.github.rdilipkumar.livewallpapermaker.ui.Help
import io.github.rdilipkumar.livewallpapermaker.ui.HelpIcon
import io.github.rdilipkumar.livewallpapermaker.ui.Hint
import io.github.rdilipkumar.livewallpapermaker.ui.LabeledSlider
import io.github.rdilipkumar.livewallpapermaker.ui.SectionTitle
import io.github.rdilipkumar.livewallpapermaker.ui.percent
import io.github.rdilipkumar.livewallpapermaker.ui.photo.PhotoEditing
import kotlin.math.roundToInt

fun liveLabel(k: LiveKind) = when (k) {
  LiveKind.FLOW -> "Flowing"
  LiveKind.SWAY -> "Swaying"
  LiveKind.SHIMMER -> "Shimmering"
  LiveKind.GLOW -> "Glowing"
  LiveKind.TWINKLE -> "Twinkling"
}

private fun liveExamples(k: LiveKind) = when (k) {
  LiveKind.FLOW -> "aura, smoke, water, clouds, hair"
  LiveKind.SWAY -> "wind chimes, leaves, lanterns, flowers"
  LiveKind.SHIMMER -> "heat haze, magic, a pool's surface"
  LiveKind.GLOW -> "lights, eyes, a glowing sword"
  LiveKind.TWINKLE -> "stars, sparkles, city lights"
}

private fun direction(deg: Float): String {
  val d = ((deg % 360f) + 360f) % 360f
  return when {
    d < 22.5f || d >= 337.5f -> "right"
    d < 67.5f -> "down-right"
    d < 112.5f -> "down"
    d < 157.5f -> "down-left"
    d < 202.5f -> "left"
    d < 247.5f -> "up-left"
    d < 292.5f -> "up"
    else -> "up-right"
  }
}

/** One recipe in "Bring to life". */
private class Recipe(val name: String, val detail: String, val apply: (ProjectEditor, Layer) -> Unit)

private fun particles(kind: ParticleKind, count: Int, color: Long, blend: BlendMode, name: String) =
  Templates.particles(kind, count, color, blend = blend).copy(name = name)

private val WHOLE_PICTURE = listOf(
  Recipe("Shooting stars", "Streaks across the sky now and then") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.SHOOTING_STARS, 6, 0xFFFFFFFF, BlendMode.ADD, "Shooting stars")) },
  Recipe("Rising embers", "Glowing sparks drifting up (fire, aura)") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.EMBERS, 70, 0xFFFF9A3C, BlendMode.ADD, "Embers")) },
  Recipe("Falling petals", "Blossoms floating down") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.PETALS, 40, 0xFFFFB7C9, BlendMode.NORMAL, "Petals")) },
  Recipe("Snow", "Soft snowflakes") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.SNOW, 160, 0xFFFFFFFF, BlendMode.NORMAL, "Snow")) },
  Recipe("Rain", "Streaks of rain") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.RAIN, 260, 0xFFDDE7F0, BlendMode.NORMAL, "Rain")) },
  Recipe("Fireflies", "Little lights wandering about") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.FIREFLIES, 60, 0xFFE9FF70, BlendMode.ADD, "Fireflies")) },
  Recipe("Bokeh lights", "Soft out-of-focus circles") { editor, l -> editor.addLayerAbove(l.id, particles(ParticleKind.BOKEH, 24, 0xFFFFC56E, BlendMode.SCREEN, "Bokeh")) },
  Recipe("Slow zoom", "The whole photo slowly zooms and pans") { editor, l ->
    editor.updateLayer(l.id, null) { it.copy(motion = it.motion.copy(preset = MotionPreset.KEN_BURNS, presetAmount = 0.3f, presetPeriodSec = 24f)) }
  },
  Recipe("Gentle drift", "The whole photo wanders a little") { editor, l ->
    editor.updateLayer(l.id, null) { it.copy(motion = it.motion.copy(preset = MotionPreset.DRIFT, presetAmount = 0.3f, presetPeriodSec = 14f)) }
  },
)

/** "Bring to life": ready-made ways to make a still photo move, in two groups. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BringToLifeSheet(editor: ProjectEditor, photos: PhotoEditing, say: (String) -> Unit, layer: Layer, onDismiss: () -> Unit) {
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Bring it to life", style = MaterialTheme.typography.titleLarge)
        HelpIcon(Help.BRING_TO_LIFE, about = "Bring to life")
      }
      SectionTitle("Make a part move", help = Help.LIVE_AREAS)
      Hint("You paint the part, then pick how fast and how much it moves.")
      LiveKind.entries.forEach { k ->
        RecipeRow(liveLabel(k), liveExamples(k)) {
          onDismiss()
          photos.paintLiveArea(layer.id, k)
        }
      }
      SectionTitle("Add over the whole picture")
      WHOLE_PICTURE.forEach { r ->
        RecipeRow(r.name, r.detail) {
          onDismiss()
          r.apply(editor, layer)
          say("${r.name} added. Change it in the Edit and Motion tabs.")
        }
      }
    }
  }
}

@Composable
private fun RecipeRow(title: String, detail: String, onClick: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
  ) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Motion tab: the painted moving parts of a photo layer, tuned live in the preview. */
@Composable
fun MovingPartsSection(editor: ProjectEditor, photos: PhotoEditing, layer: Layer) {
  val id = layer.id
  var menu by remember { mutableStateOf(false) }
  fun setAt(i: Int, key: String?, f: (LiveArea) -> LiveArea) =
    editor.updateLayer(id, key?.let { "live$i-$it" }) { l -> l.copy(live = l.live.toMutableList().also { it[i] = f(it[i]) }) }

  Row(verticalAlignment = Alignment.CenterVertically) {
    SectionTitle("Moving parts", Modifier.weight(1f), help = Help.LIVE_AREAS)
    Box {
      OutlinedButton(onClick = { menu = true }, enabled = layer.live.size < LiveArea.MAX) {
        Icon(Icons.Default.Add, null)
        Text("Paint one")
      }
      DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        LiveKind.entries.forEach { k ->
          DropdownMenuItem(text = { Text("${liveLabel(k)} (${liveExamples(k)})") }, onClick = { menu = false; photos.paintLiveArea(id, k) })
        }
      }
    }
  }
  if (layer.live.isEmpty()) Hint("Paint a part of the photo, like a sword's aura or wind chimes, and make it move.")
  layer.live.forEachIndexed { i, a ->
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
      Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Part ${i + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
          IconButton(onClick = { photos.paintLiveArea(id, a.kind, replaceIndex = i) }) { Icon(Icons.Default.Brush, "Paint this part again") }
          IconButton(onClick = { editor.updateLayer(id, null) { l -> l.copy(live = l.live.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Default.Delete, "Stop this part moving") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          ChipRow(LiveKind.entries, a.kind, ::liveLabel, { k -> setAt(i, null) { it.copy(kind = k) } }, Modifier.weight(1f))
          HelpIcon(Help.LIVE_KIND, about = "Kind of movement")
        }
        if (a.kind == LiveKind.FLOW) {
          LabeledSlider(
            "Direction", a.angleDeg, 0f..359f, { v -> setAt(i, "dir") { it.copy(angleDeg = (v / 15f).roundToInt() * 15f) } },
            format = { "${it.roundToInt()}° ${direction(it)}" }, help = Help.LIVE_DIRECTION,
          )
        }
        LabeledSlider("Speed", a.speed, 0.1f..3f, { v -> setAt(i, "speed") { it.copy(speed = v) } }, format = { "%.1fx".format(it) }, help = Help.LIVE_SPEED)
        LabeledSlider("Strength", a.amount, 0f..1f, { v -> setAt(i, "amount") { it.copy(amount = v) } }, format = ::percent, help = Help.LIVE_AMOUNT)
      }
    }
  }
  Spacer(Modifier.height(4.dp))
}
