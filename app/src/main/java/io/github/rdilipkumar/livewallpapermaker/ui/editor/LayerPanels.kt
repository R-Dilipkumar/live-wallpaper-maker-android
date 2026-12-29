package io.github.rdilipkumar.livewallpapermaker.ui.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Image as ImageIcon
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.data.Thumbnails
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.BlendMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.EdgeMode
import io.github.rdilipkumar.livewallpapermaker.engine.model.Effects
import io.github.rdilipkumar.livewallpapermaker.engine.model.Fit
import io.github.rdilipkumar.livewallpapermaker.engine.model.GradientSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.LoopStyle
import io.github.rdilipkumar.livewallpapermaker.engine.model.MaskShape
import io.github.rdilipkumar.livewallpapermaker.engine.model.ParticleKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.ParticleSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextFont
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import io.github.rdilipkumar.livewallpapermaker.engine.model.Transform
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
import io.github.rdilipkumar.livewallpapermaker.ui.rememberImageFile
import io.github.rdilipkumar.livewallpapermaker.ui.signedPercent
import io.github.rdilipkumar.livewallpapermaker.ui.times
import io.github.rdilipkumar.livewallpapermaker.ui.vsNormal
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

/** Wind: "None", "Left 40%", "Right 25%". */
private fun windLabel(v: Float): String {
  val p = abs(v * 100).roundToInt()
  return when {
    p == 0 -> "None"
    v < 0f -> "Left $p%"
    else -> "Right $p%"
  }
}

@Composable
private fun LayerThumb(storage: StorageLayout, project: Project, layer: Layer) {
  val mod = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
  when (layer.type) {
    LayerType.MEDIA -> {
      val asset = project.asset(layer.assetId)
      val img = rememberImageFile(asset?.let { Thumbnails.file(storage, it.id) })
      if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = mod)
      else Box(mod.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.primary)
      }
    }
    LayerType.GRADIENT -> {
      val colors = (layer.gradient ?: GradientSpec()).colors.map { Color(it) }.let { if (it.size < 2) it + it else it }
      Box(mod.background(Brush.verticalGradient(colors)))
    }
    LayerType.PARTICLES -> Box(mod.background(Color(0xFF1B1F2A)), contentAlignment = Alignment.Center) {
      Icon(Icons.Default.AcUnit, null, tint = Color.White)
    }
    LayerType.TEXT -> Box(mod.background(Color(0xFF1B1F2A)), contentAlignment = Alignment.Center) {
      Icon(Icons.Default.TextFields, null, tint = Color.White)
    }
  }
}

@Composable
fun LayersPanel(
  editor: ProjectEditor,
  photos: PhotoEditing,
  onEffects: (Layer) -> Unit,
  storage: StorageLayout,
  project: Project,
  scene: Scene?,
  selectedId: String?,
  pick: (String?) -> Unit,
  pickDepth: () -> Unit,
  onEdit: () -> Unit,
  onFilters: () -> Unit,
  onLife: (String) -> Unit,
) {
  if (scene == null) return
  var addMenu by remember { mutableStateOf(false) }
  var particleMenu by remember { mutableStateOf(false) }
  Row(verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
      Text("Scene: ${scene.name}", style = MaterialTheme.typography.titleSmall)
      HelpIcon(Help.LAYERS, about = "Layers")
    }
    HelpIcon(Help.ADD_LAYER, about = "Add layer")
    Box {
      OutlinedButton(onClick = { addMenu = true }) {
        Icon(Icons.Default.Add, null)
        Spacer(Modifier.width(4.dp))
        Text("Add layer")
      }
      DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
        DropdownMenuItem(text = { Text("Photo, GIF or video") }, leadingIcon = { Icon(Icons.Default.Movie, null) }, onClick = { addMenu = false; pick(null) })
        DropdownMenuItem(
          text = { Text("3D photo (cut out the subject)") },
          leadingIcon = { Icon(Icons.Default.ViewInAr, null) },
          onClick = { addMenu = false; pickDepth() },
        )
        DropdownMenuItem(text = { Text("Empty media slot") }, leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, null) }, onClick = {
          addMenu = false
          editor.addLayer(Templates.slot("Media slot"))
        })
        DropdownMenuItem(text = { Text("Gradient") }, leadingIcon = { Icon(Icons.Default.Gradient, null) }, onClick = {
          addMenu = false
          editor.addLayer(Templates.gradient(listOf(0xFF1A2980, 0xFF26D0CE)))
        })
        DropdownMenuItem(text = { Text("Particles…") }, leadingIcon = { Icon(Icons.Default.AcUnit, null) }, onClick = { addMenu = false; particleMenu = true })
        DropdownMenuItem(text = { Text("Text / clock") }, leadingIcon = { Icon(Icons.Default.TextFields, null) }, onClick = {
          addMenu = false
          editor.addLayer(Templates.text("{time}", -0.25f, 0.1f))
        })
      }
      DropdownMenu(expanded = particleMenu, onDismissRequest = { particleMenu = false }) {
        ParticleKind.entries.forEach { k ->
          DropdownMenuItem(text = { Text(nice(k.name)) }, onClick = {
            particleMenu = false
            val color = when (k) {
              ParticleKind.FIREFLIES -> 0xFFE9FF70
              ParticleKind.BOKEH -> 0xFFFFC56E
              ParticleKind.EMBERS -> 0xFFFF9A3C
              ParticleKind.PETALS -> 0xFFFFB7C9
              else -> 0xFFFFFFFF
            }
            val count = when (k) {
              ParticleKind.BOKEH -> 24
              ParticleKind.FIREFLIES -> 60
              ParticleKind.RAIN -> 260
              ParticleKind.SHOOTING_STARS -> 6
              ParticleKind.EMBERS -> 70
              ParticleKind.PETALS -> 40
              else -> 160
            }
            editor.addLayer(Templates.particles(k, count, color, blend = when (k) {
              ParticleKind.BOKEH, ParticleKind.FIREFLIES -> BlendMode.SCREEN
              ParticleKind.EMBERS, ParticleKind.SHOOTING_STARS -> BlendMode.ADD
              else -> BlendMode.NORMAL
            }))
          })
        }
      }
    }
  }
  if (scene.layers.isEmpty()) Hint("No layers yet. Add a photo or video, or a gradient with particles.")
  Hint("Top of the list = front.")
  scene.layers.asReversed().forEach { layer ->
    val selected = layer.id == selectedId
    Row(
      Modifier
        .fillMaxWidth()
        .padding(vertical = 3.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
        .clickable { editor.selectedLayerId.value = layer.id }
        .padding(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LayerThumb(storage, project, layer)
      Column(Modifier.weight(1f).padding(start = 10.dp)) {
        Text(layer.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub = when (layer.type) {
          LayerType.MEDIA -> project.asset(layer.assetId)?.let { a ->
            when {
              a.kind == AssetKind.IMAGE -> if (a.hasAlpha) "Photo · transparent" else "Photo"
              a.kind == AssetKind.STICKER -> "Sticker · ${a.sticker?.delays?.size ?: 1} frames"
              a.prep?.fromGif == true -> "GIF · %.1f s".format(a.durationMs / 1000f)
              else -> "Video · %.1f s".format(a.durationMs / 1000f)
            }
          } ?: "Empty slot – tap to add media"
          LayerType.GRADIENT -> "Gradient"
          LayerType.PARTICLES -> nice(layer.particles?.kind?.name ?: "particles")
          LayerType.TEXT -> "Text"
        }
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      IconButton(onClick = { editor.updateLayer(layer.id, null) { it.copy(visible = !it.visible) } }) {
        Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, "Show or hide")
      }
      if (selected) {
        IconButton(onClick = { editor.moveLayer(layer.id, up = true) }) { Icon(Icons.Default.KeyboardArrowUp, "Move forward") }
        IconButton(onClick = { editor.moveLayer(layer.id, up = false) }) { Icon(Icons.Default.KeyboardArrowDown, "Move back") }
      }
    }
    if (selected) {
      FlowRow(Modifier.padding(start = 56.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip(onClick = onEdit, label = { Text("Edit") }, leadingIcon = { Icon(Icons.Default.Edit, null, Modifier.size(16.dp)) })
        if (layer.type == LayerType.MEDIA && layer.assetId != null) {
          AssistChip(onClick = onFilters, label = { Text("Filters") }, leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(16.dp)) })
        }
        if (project.asset(layer.assetId)?.effects != null) {
          AssistChip(
            onClick = { onEffects(layer) }, label = { Text("Change the effects") },
            leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp)) },
          )
        }
        if (project.asset(layer.assetId)?.kind == AssetKind.IMAGE) {
          AssistChip(
            onClick = { photos.open(layer.id) }, label = { Text("Edit photo") },
            leadingIcon = { Icon(Icons.Default.AutoFixHigh, null, Modifier.size(16.dp)) },
          )
          AssistChip(
            onClick = { photos.open(layer.id, autoSplit = true) }, label = { Text("Make 3D") },
            leadingIcon = { Icon(Icons.Default.ViewInAr, null, Modifier.size(16.dp)) },
          )
          HelpIcon(Help.MAKE_3D, Modifier.align(Alignment.CenterVertically), about = "Make 3D")
          AssistChip(
            onClick = { onLife(layer.id) }, label = { Text("Bring to life") },
            leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp)) },
          )
          HelpIcon(Help.BRING_TO_LIFE, Modifier.align(Alignment.CenterVertically), about = "Bring to life")
        }
        if (layer.type == LayerType.MEDIA && layer.assetId == null) {
          AssistChip(
            onClick = { pick(layer.id) }, label = { Text("Add media") },
            leadingIcon = { Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(16.dp)) },
          )
        }
        AssistChip(
          onClick = { editor.duplicateLayer(layer.id) }, label = { Text("Copy") },
          leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp)) },
        )
        AssistChip(
          onClick = { editor.deleteLayer(layer.id) }, label = { Text("Delete") },
          leadingIcon = { Icon(Icons.Default.Delete, null, Modifier.size(16.dp)) },
        )
      }
    }
  }
}

@Composable
fun NoLayer() = Hint("Select a layer in the Layers tab, or tap it in the preview.")

@Composable
fun EditPanel(
  editor: ProjectEditor,
  media: MediaActions,
  photos: PhotoEditing,
  project: Project,
  layer: Layer?,
  pick: (String?) -> Unit,
  pickFont: (String) -> Unit,
  all: Boolean,
) {
  if (layer == null) return NoLayer()
  val id = layer.id
  var colorTarget by remember(id) { mutableStateOf<Pair<Int, (Int) -> Unit>?>(null) }

  if (all) OutlinedTextField(
    value = layer.name,
    onValueChange = { v -> editor.updateLayer(id, "name") { it.copy(name = v.take(40)) } },
    label = { Text("Layer name") },
    singleLine = true,
    trailingIcon = { HelpIcon(Help.LAYER_NAME, about = "Layer name") },
    modifier = Modifier.fillMaxWidth(),
  )

  when (layer.type) {
    LayerType.MEDIA -> MediaSection(editor, media, photos, project, layer, pick, all)
    LayerType.GRADIENT -> {
      val g = layer.gradient ?: GradientSpec()
      SectionTitle("Gradient", help = Help.GRADIENT)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        g.colors.forEachIndexed { i, c ->
          ColorSwatch(c, onClick = {
            colorTarget = c to { picked -> editor.updateLayer(id, null) { l -> l.copy(gradient = g.copy(colors = g.colors.toMutableList().also { it[i] = picked })) } }
          })
        }
        if (g.colors.size < 4) IconButton(onClick = { editor.updateLayer(id, null) { it.copy(gradient = g.copy(colors = g.colors + g.colors.last())) } }) { Icon(Icons.Default.Add, "Add colour") }
        if (g.colors.size > 2) IconButton(onClick = { editor.updateLayer(id, null) { it.copy(gradient = g.copy(colors = g.colors.dropLast(1))) } }) { Icon(Icons.Default.Remove, "Remove colour") }
      }
      if (all) SwitchRow(
        "Round (radial)", g.radial, { v -> editor.updateLayer(id, null) { it.copy(gradient = g.copy(radial = v)) } }, help = Help.GRADIENT_RADIAL,
      )
      if (all && !g.radial) LabeledSlider(
        "Angle", g.angleDeg, 0f..360f, { v -> editor.updateLayer(id, "angle") { it.copy(gradient = g.copy(angleDeg = v)) } },
        format = { "${it.roundToInt()}°" }, help = Help.GRADIENT_ANGLE,
      )
      LabeledSlider(
        "Flowing colours", g.flowSpeed, 0f..12f, { v -> editor.updateLayer(id, "flow") { it.copy(gradient = g.copy(flowSpeed = v)) } },
        format = { if (it == 0f) "Off" else "%.1f/min".format(it) }, help = Help.GRADIENT_FLOW,
      )
    }
    LayerType.PARTICLES -> {
      val p = layer.particles ?: ParticleSpec()
      SectionTitle("Particles", help = Help.PARTICLES)
      ChipRow(ParticleKind.entries, p.kind, { nice(it.name) }, { k -> editor.updateLayer(id, null) { it.copy(particles = p.copy(kind = k)) } })
      LabeledSlider(
        "Amount", p.count.toFloat(), 5f..1000f, { v -> editor.updateLayer(id, "count") { it.copy(particles = p.copy(count = v.roundToInt())) } },
        format = { it.roundToInt().toString() }, help = Help.PARTICLE_AMOUNT,
      )
      if (all) LabeledSlider(
        "Size", p.size, 0.25f..3f, { v -> editor.updateLayer(id, "psize") { it.copy(particles = p.copy(size = v)) } }, format = ::times,
        help = Help.PARTICLE_SIZE,
      )
      if (all) LabeledSlider(
        "Speed", p.speed, 0f..3f, { v -> editor.updateLayer(id, "pspeed") { it.copy(particles = p.copy(speed = v)) } },
        format = { if (it < 0.05f) "Still" else times(it) }, help = Help.PARTICLE_SPEED,
      )
      if (all) LabeledSlider(
        "Wind", p.wind, -1f..1f, { v -> editor.updateLayer(id, "wind") { it.copy(particles = p.copy(wind = v)) } }, format = ::windLabel,
        help = Help.PARTICLE_WIND,
      )
      if (all) LabeledSlider(
        "Strength", p.opacity, 0f..1f, { v -> editor.updateLayer(id, "popac") { it.copy(particles = p.copy(opacity = v)) } }, format = ::percent,
        help = Help.PARTICLE_STRENGTH,
      )
      if (all) SwitchRow(
        "Fall with gravity", p.followTilt, { v -> editor.updateLayer(id, null) { it.copy(particles = p.copy(followTilt = v)) } },
        "Tilt the phone and they drift that way", help = Help.PARTICLE_GRAVITY,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Colour", Modifier.weight(1f))
        ColorSwatch(p.color, onClick = { colorTarget = p.color to { c -> editor.updateLayer(id, null) { it.copy(particles = p.copy(color = c)) } } })
      }
    }
    LayerType.TEXT -> {
      val t = layer.text ?: TextSpec()
      SectionTitle("Text", help = Help.TEXT)
      OutlinedTextField(
        value = t.text,
        onValueChange = { v -> editor.updateLayer(id, "text") { it.copy(text = t.copy(text = v.take(200))) } },
        label = { Text("Text") },
        modifier = Modifier.fillMaxWidth(),
      )
      Hint("Live tokens: tap to insert")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val nextYear = Calendar.getInstance().get(Calendar.YEAR) + 1
        listOf(
          "{time}", "{date}", "{day}", "{month}", "{year}", "{hour}", "{minute}", "{battery}", "{quote}",
          "{countdown:$nextYear-01-01}",
        ).forEach { token ->
          AssistChip(onClick = { editor.updateLayer(id, null) { it.copy(text = t.copy(text = t.text + token)) } }, label = { Text(token) })
        }
      }
      Hint("{quote} shows a new short saying each day. {countdown:YYYY-MM-DD} counts the days to a date; change the date in the text.")
      LabeledSlider(
        "Size", t.size, 0.015f..0.3f, { v -> editor.updateLayer(id, "tsize") { it.copy(text = t.copy(size = v)) } },
        format = { "${(it * 1000).roundToInt() / 10f}%" }, help = Help.TEXT_SIZE,
      )
      val custom = t.fontAsset?.let { project.asset(it) }
      if (all) ChipRow(
        TextFont.entries, if (custom == null) t.font else null, { nice(it.name) },
        { f -> editor.updateLayer(id, null) { it.copy(text = t.copy(font = f, fontAsset = null)) } },
      )
      if (all) Row(verticalAlignment = Alignment.CenterVertically) {
        HelpLabel(if (custom != null) "Font: ${custom.label}" else "Your own font", Help.TEXT_FONT, Modifier.weight(1f))
        OutlinedButton(onClick = { pickFont(id) }) { Text(if (custom != null) "Change" else "Font file…") }
      }
      if (all) SwitchRow("Bold", t.bold, { v -> editor.updateLayer(id, null) { it.copy(text = t.copy(bold = v)) } })
      if (all) SwitchRow("Shadow", t.shadow, { v -> editor.updateLayer(id, null) { it.copy(text = t.copy(shadow = v)) } }, help = Help.TEXT_SHADOW)
      if (all) LabeledSlider(
        "Outline", t.outline, 0f..0.3f, { v -> editor.updateLayer(id, "outline") { it.copy(text = t.copy(outline = v)) } },
        format = { if (it == 0f) "Off" else percent(it / 0.3f) }, help = Help.TEXT_OUTLINE,
      )
      if (all && t.outline > 0f) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Outline colour", Modifier.weight(1f))
        ColorSwatch(
          t.outlineColor,
          onClick = { colorTarget = t.outlineColor to { c -> editor.updateLayer(id, null) { it.copy(text = t.copy(outlineColor = c)) } } },
        )
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Colour", Modifier.weight(1f))
        ColorSwatch(t.color, onClick = { colorTarget = t.color to { c -> editor.updateLayer(id, null) { it.copy(text = t.copy(color = c)) } } })
      }
    }
  }

  if (all && layer.type != LayerType.PARTICLES) {
    SectionTitle("Shape", help = Help.SHAPE)
    ChipRow(MaskShape.entries, layer.mask, { if (it == MaskShape.NONE) "None" else nice(it.name) }, { m -> editor.updateLayer(id, null) { it.copy(mask = m) } })
    if (layer.mask != MaskShape.NONE) {
      LabeledSlider(
        "Soft edge", layer.maskFeather, 0f..1f, { v -> editor.updateLayer(id, "feather") { it.copy(maskFeather = v) } }, format = ::percent,
        help = Help.SOFT_EDGE,
      )
    }
  }

  TransformSection(editor, layer, all)

  colorTarget?.let { (initial, apply) ->
    ColorPickerDialog(initial, onDismiss = { colorTarget = null }, onPick = { c ->
      apply(c)
      colorTarget = null
    }, allowAlpha = layer.type == LayerType.GRADIENT)
  }
}

internal fun fitLabel(f: Fit) = when (f) {
  Fit.COVER -> "Fill, cut the edges"
  Fit.CONTAIN -> "Show all, plain edges"
  Fit.STRETCH -> "Squash to fit"
  Fit.BLUR_FILL -> "Show all, blurred edges"
}

/** Showing everything comes first. */
private val FITS = listOf(Fit.BLUR_FILL, Fit.COVER, Fit.STRETCH, Fit.CONTAIN)

@Composable
private fun MediaSection(
  editor: ProjectEditor, media: MediaActions, photos: PhotoEditing, project: Project, layer: Layer, pick: (String?) -> Unit, all: Boolean,
) {
  val id = layer.id
  val asset = project.asset(layer.assetId)
  var cropping by remember(id) { mutableStateOf(false) }
  SectionTitle("Media")
  if (asset == null) {
    OutlinedButton(onClick = { pick(id) }, modifier = Modifier.fillMaxWidth()) {
      Icon(Icons.Default.AddPhotoAlternate, null)
      Spacer(Modifier.width(6.dp))
      Text("Add photo, GIF or video")
    }
  } else {
    Row(verticalAlignment = Alignment.CenterVertically) {
      val img = rememberImageFile(Thumbnails.file(media.storage, asset.id))
      val m = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
      if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = m) else Box(m) { Icon(Icons.Default.ImageIcon, null, Modifier.align(Alignment.Center)) }
      Column(Modifier.weight(1f).padding(start = 10.dp)) {
        Text(asset.label.ifEmpty { "Media" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val info = if (asset.kind == AssetKind.VIDEO) {
          "${asset.width}×${asset.height} · %.1f s · %s loop".format(asset.durationMs / 1000f, loopLabel(asset.prep?.loop ?: LoopStyle.NONE))
        } else "${asset.width}×${asset.height}${if (asset.hasAlpha) " · transparent" else ""}"
        Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
      OutlinedButton(onClick = { pick(id) }) { Text("Replace") }
      if (asset.kind == AssetKind.IMAGE) {
        OutlinedButton(onClick = { photos.open(id) }) {
          Icon(Icons.Default.AutoFixHigh, null, Modifier.size(18.dp))
          Spacer(Modifier.width(4.dp))
          Text("Edit photo")
        }
        HelpIcon(Help.EDIT_PHOTO, Modifier.align(Alignment.CenterVertically), about = "Edit photo")
      }
      if (asset.kind == AssetKind.VIDEO) {
        OutlinedButton(onClick = { cropping = true }) { Text(if (layer.crop.isWhole) "Crop" else "Crop (on)") }
        HelpIcon(Help.CROP_CLIP, Modifier.align(Alignment.CenterVertically), about = "Crop")
        OutlinedButton(onClick = { media.requestReprepare(layer) }) { Text("Trim & loop") }
        HelpIcon(Help.TRIM_LOOP, Modifier.align(Alignment.CenterVertically), about = "Trim and loop")
      }
    }
  }
  if (cropping && asset != null) {
    CropDialog(asset, media.storage.assetFile(asset), layer.crop, onDismiss = { cropping = false }, onCrop = { c ->
      cropping = false
      editor.updateLayer(id, null) { it.copy(crop = c) }
    })
  }
  SectionTitle("Fit", help = Help.FIT)
  ChipRow(FITS, layer.fit, ::fitLabel, { f -> editor.updateLayer(id, null) { it.copy(fit = f) } })
  if (layer.fit == Fit.COVER) {
    SectionTitle("When it moves", help = Help.EDGES)
    ChipRow(
      listOf(EdgeMode.MIRROR, EdgeMode.ZOOM), layer.edges, { if (it == EdgeMode.MIRROR) "Keep size" else "Zoom in" },
      { m -> editor.updateLayer(id, null) { it.copy(edges = m) } },
    )
  }
  if (all && asset?.kind == AssetKind.VIDEO) {
    LabeledSlider(
      "Playback speed", layer.playbackSpeed, 0.25f..3f, { v -> editor.updateLayer(id, "speed") { it.copy(playbackSpeed = v) } },
      format = { "%.2fx".format(it) }, help = Help.PLAYBACK_SPEED,
    )
  }
}

/** The true proportions are easy to find again. */
private fun snapToOne(v: Float) = if (abs(v - 1f) < 0.03f) 1f else v

@Composable
private fun TransformSection(editor: ProjectEditor, layer: Layer, all: Boolean) {
  val id = layer.id
  val t = layer.transform
  SectionTitle("Position", help = Help.POSITION)
  Hint("Or drag, pinch and twist the layer in the preview.")
  if (all) LabeledSlider(
    "Left / right", t.x, -1f..1f, { v -> editor.updateLayer(id, "tx") { it.copy(transform = t.copy(x = v)) } }, format = ::percent,
    help = Help.POS_X,
  )
  if (all) LabeledSlider(
    "Up / down", t.y, -1f..1f, { v -> editor.updateLayer(id, "ty") { it.copy(transform = t.copy(y = v)) } }, format = ::percent, help = Help.POS_Y,
  )
  LabeledSlider(
    "Size", t.scale, 0.1f..4f, { v -> editor.updateLayer(id, "ts") { it.copy(transform = t.copy(scale = v)) } }, format = { "%.2fx".format(it) },
    help = Help.POS_SIZE,
  )
  LabeledSlider(
    "Width", t.stretchX, 0.25f..3f, { v -> editor.updateLayer(id, "tw") { it.copy(transform = t.copy(stretchX = snapToOne(v))) } },
    format = ::percent, help = Help.POS_WIDTH,
  )
  LabeledSlider(
    "Height", t.stretchY, 0.25f..3f, { v -> editor.updateLayer(id, "th") { it.copy(transform = t.copy(stretchY = snapToOne(v))) } },
    format = ::percent, help = Help.POS_HEIGHT,
  )
  if (all) LabeledSlider(
    "Turn", t.rotation, -180f..180f, { v -> editor.updateLayer(id, "tr") { it.copy(transform = t.copy(rotation = v)) } },
    format = { "${it.roundToInt()}°" }, help = Help.POS_TURN,
  )
  LabeledSlider(
    "Opacity", t.opacity, 0f..1f, { v -> editor.updateLayer(id, "to") { it.copy(transform = t.copy(opacity = v)) } }, format = ::percent,
    help = Help.OPACITY,
  )
  if (all) {
    SectionTitle("Blend", help = Help.BLEND)
    ChipRow(BlendMode.entries, layer.blend, { nice(it.name) }, { b -> editor.updateLayer(id, null) { it.copy(blend = b) } })
  }
  OutlinedButton(onClick = { editor.updateLayer(id, null) { it.copy(transform = Transform()) } }, modifier = Modifier.padding(top = 8.dp)) { Text("Reset position") }
}

private val EFFECT_PRESETS: List<Pair<String, Effects>> = listOf(
  "None" to Effects(),
  "Vivid" to Effects(contrast = 1.12f, saturation = 1.4f, brightness = 0.03f),
  "Warm" to Effects(temperature = 0.45f, saturation = 1.15f),
  "Cool" to Effects(temperature = -0.45f, saturation = 1.05f, contrast = 1.05f),
  "Golden hour" to Effects(temperature = 0.7f, saturation = 1.25f, contrast = 1.05f, brightness = 0.04f, vignette = 0.2f),
  "Cinematic" to Effects(contrast = 1.15f, saturation = 0.85f, vignette = 0.45f, grain = 0.12f),
  "Vintage" to Effects(saturation = 0.7f, tintColor = 0xFFC08A4C.toInt(), tintAmount = 0.35f, grain = 0.25f, vignette = 0.5f),
  "Dreamy" to Effects(blur = 0.12f, brightness = 0.08f, saturation = 1.2f, tintColor = 0xFFFF8FB1.toInt(), tintAmount = 0.15f),
  "Noir" to Effects(saturation = 0f, contrast = 1.35f, vignette = 0.55f, grain = 0.18f),
  "Glitch" to Effects(chromatic = 0.6f, wave = 0.08f, waveSpeed = 3f),
  "Neon" to Effects(saturation = 1.7f, contrast = 1.2f, hue = 20f),
  "Dim" to Effects(brightness = -0.35f, saturation = 0.9f),
  "Retro pixels" to Effects(pixelate = 0.25f, saturation = 1.2f),
  "Underwater" to Effects(wave = 0.25f, waveSpeed = 0.8f, tintColor = 0xFF26A6D0.toInt(), tintAmount = 0.3f),
)

@Composable
fun EffectsPanel(editor: ProjectEditor, layer: Layer?, all: Boolean) {
  if (layer == null) return NoLayer()
  if (layer.type == LayerType.GRADIENT || layer.type == LayerType.PARTICLES) {
    Hint("Filters work on photos, videos and text. Gradients and particles have their own settings in Edit.")
    return
  }
  val id = layer.id
  val e = layer.effects
  var tintPicker by remember(id) { mutableStateOf(false) }
  var outlinePicker by remember(id) { mutableStateOf(false) }
  SectionTitle("Looks", help = Help.LOOKS)
  ChipRow(EFFECT_PRESETS, EFFECT_PRESETS.firstOrNull { it.second == e }, { it.first }, { p -> editor.updateLayer(id, null) { it.copy(effects = p.second) } })
  fun set(key: String, f: (Effects) -> Effects) = editor.updateLayer(id, key) { it.copy(effects = f(it.effects)) }
  SectionTitle("Light and colour")
  LabeledSlider("Brightness", e.brightness, -1f..1f, { v -> set("br") { it.copy(brightness = v) } }, format = ::signedPercent, help = Help.BRIGHTNESS)
  LabeledSlider("Contrast", e.contrast, 0f..2f, { v -> set("co") { it.copy(contrast = v) } }, format = ::vsNormal, help = Help.CONTRAST)
  LabeledSlider("Saturation", e.saturation, 0f..2f, { v -> set("sa") { it.copy(saturation = v) } }, format = ::vsNormal, help = Help.SATURATION)
  LabeledSlider(
    "Temperature", e.temperature, -1f..1f, { v -> set("te") { it.copy(temperature = if (abs(v) < 0.02f) 0f else v) } },
    format = { if (it == 0f) "Normal" else "${if (it > 0f) "Warm" else "Cool"} ${percent(abs(it))}" }, help = Help.TEMPERATURE,
  )
  LabeledSlider("Hue", e.hue, -180f..180f, { v -> set("hu") { it.copy(hue = v) } }, format = { "${it.roundToInt()}°" }, help = Help.HUE)
  if (all) Row(verticalAlignment = Alignment.CenterVertically) {
    LabeledSlider("Tint", e.tintAmount, 0f..1f, { v -> set("ti") { it.copy(tintAmount = v) } }, Modifier.weight(1f), format = ::percent, help = Help.TINT)
    Spacer(Modifier.width(10.dp))
    ColorSwatch(e.tintColor, onClick = { tintPicker = true })
  }
  SectionTitle("Style")
  LabeledSlider("Blur", e.blur, 0f..1f, { v -> set("bl") { it.copy(blur = v) } }, format = ::percent, help = Help.BLUR)
  if (all) LabeledSlider("Vignette", e.vignette, 0f..1f, { v -> set("vi") { it.copy(vignette = v) } }, format = ::percent, help = Help.VIGNETTE)
  if (all) LabeledSlider("Film grain", e.grain, 0f..1f, { v -> set("gr") { it.copy(grain = v) } }, format = ::percent, help = Help.GRAIN)
  if (all) LabeledSlider("Pixelate", e.pixelate, 0f..1f, { v -> set("px") { it.copy(pixelate = v) } }, format = ::percent, help = Help.PIXELATE)
  if (all) LabeledSlider("Colour split", e.chromatic, 0f..1f, { v -> set("ch") { it.copy(chromatic = v) } }, format = ::percent, help = Help.COLOUR_SPLIT)
  if (all) LabeledSlider("Wave", e.wave, 0f..1f, { v -> set("wa") { it.copy(wave = v) } }, format = ::percent, help = Help.WAVE)
  if (all && e.wave > 0f) LabeledSlider(
    "Wave speed", e.waveSpeed, 0f..4f, { v -> set("ws") { it.copy(waveSpeed = v) } }, format = ::times, help = Help.WAVE_SPEED,
  )
  if (all) SectionTitle("Cut-out effects", help = Help.OUTLINE)
  if (all) Row(verticalAlignment = Alignment.CenterVertically) {
    LabeledSlider(
      "Outline / glow", e.outline, 0f..1f, { v -> set("ol") { it.copy(outline = v) } }, Modifier.weight(1f),
      format = { if (it == 0f) "Off" else percent(it) },
    )
    Spacer(Modifier.width(10.dp))
    ColorSwatch(e.outlineColor, onClick = { outlinePicker = true })
  }
  if (all && e.outline > 0f) {
    LabeledSlider("Glow softness", e.outlineSoftness, 0f..1f, { v -> set("os") { it.copy(outlineSoftness = v) } }, format = ::percent, help = Help.OUTLINE_SOFT)
  }
  if (all) LabeledSlider(
    "Shadow", e.shadow, 0f..1f, { v -> set("sh") { it.copy(shadow = v) } }, format = { if (it == 0f) "Off" else percent(it) }, help = Help.SHADOW,
  )
  if (all && e.shadow > 0f) {
    SwitchRow(
      "Shadow follows tilt", e.shadowFollowsTilt,
      { v -> editor.updateLayer(id, null) { it.copy(effects = it.effects.copy(shadowFollowsTilt = v)) } }, help = Help.SHADOW_TILT,
    )
  }
  OutlinedButton(onClick = { editor.updateLayer(id, null) { it.copy(effects = Effects()) } }, modifier = Modifier.padding(top = 8.dp)) { Text("Reset filters") }
  if (outlinePicker) {
    ColorPickerDialog(e.outlineColor, onDismiss = { outlinePicker = false }, onPick = { c ->
      set("oc") { it.copy(outlineColor = c, outline = if (it.outline == 0f) 0.3f else it.outline) }
      outlinePicker = false
    })
  }
  if (tintPicker) {
    ColorPickerDialog(e.tintColor, onDismiss = { tintPicker = false }, onPick = { c ->
      set("tc") { it.copy(tintColor = c, tintAmount = if (it.tintAmount == 0f) 0.3f else it.tintAmount) }
      tintPicker = false
    })
  }
}
