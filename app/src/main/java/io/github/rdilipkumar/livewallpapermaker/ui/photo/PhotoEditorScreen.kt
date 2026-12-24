package io.github.rdilipkumar.livewallpapermaker.ui.photo

import android.content.Context
import android.graphics.Matrix
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.setFrom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rdilipkumar.livewallpapermaker.ui.ChipRow
import io.github.rdilipkumar.livewallpapermaker.ui.ColorPickerDialog
import io.github.rdilipkumar.livewallpapermaker.ui.Help
import io.github.rdilipkumar.livewallpapermaker.ui.HelpIcon
import io.github.rdilipkumar.livewallpapermaker.ui.Hint
import io.github.rdilipkumar.livewallpapermaker.ui.LabeledSlider
import io.github.rdilipkumar.livewallpapermaker.ui.SectionTitle
import io.github.rdilipkumar.livewallpapermaker.ui.ShowMessages
import io.github.rdilipkumar.livewallpapermaker.ui.SwitchRow
import io.github.rdilipkumar.livewallpapermaker.ui.editor.liveLabel
import io.github.rdilipkumar.livewallpapermaker.ui.percent
import io.github.rdilipkumar.livewallpapermaker.ui.screenAspect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Zoom and pan of the photo on screen. */
private class ViewState {
  var zoom by mutableFloatStateOf(1f)
  var panX by mutableFloatStateOf(0f)
  var panY by mutableFloatStateOf(0f)
}

/** Where the turned photo sits on screen: top-left and scale. */
private class Placement(val ox: Float, val oy: Float, val s: Float, val tw: Float, val th: Float) {
  fun rect() = Rect(ox, oy, ox + tw * s, oy + th * s)
}

private fun placement(session: PhotoEditSession, size: IntSize, view: ViewState): Placement {
  val tw = session.turnedW.toFloat()
  val th = session.turnedH.toFloat()
  val s = min(size.width / tw, size.height / th) * 0.92f * view.zoom
  return Placement((size.width - tw * s) / 2f + view.panX, (size.height - th * s) / 2f + view.panY, s, tw, th)
}

/** Photo pixels -> screen. */
private fun matrixOf(session: PhotoEditSession, p: Placement): Matrix {
  val m = Matrix()
  val w = session.w.toFloat()
  val h = session.h.toFloat()
  when (session.geo.rotation) {
    90 -> { m.postRotate(90f); m.postTranslate(h, 0f) }
    180 -> { m.postRotate(180f); m.postTranslate(w, h) }
    270 -> { m.postRotate(270f); m.postTranslate(0f, w) }
  }
  if (session.geo.flipH) { m.postScale(-1f, 1f); m.postTranslate(p.tw, 0f) }
  m.postScale(p.s, p.s)
  m.postTranslate(p.ox, p.oy)
  return m
}

private val SEL_TINT = Color(0xFFB44CFF)
private val FOUND_TINTS = listOf(Color(0xFF26D0CE), Color(0xFFFFB300), Color(0xFFFF5252), Color(0xFF8BC34A), Color(0xFF2196F3))

private val ERASE_TOOLS = listOf(PeTool.ERASE, PeTool.RESTORE, PeTool.MAGIC_ERASE)
private val SELECT_TOOLS = listOf(PeTool.SEL_BRUSH, PeTool.SEL_LASSO, PeTool.SEL_WAND, PeTool.SEL_AUTO)
private fun toolLabel(t: PeTool) = when (t) {
  PeTool.ERASE -> "Erase"
  PeTool.RESTORE -> "Restore"
  PeTool.MAGIC_ERASE -> "Magic erase"
  PeTool.SEL_BRUSH -> "Brush"
  PeTool.SEL_LASSO -> "Lasso"
  PeTool.SEL_WAND -> "Magic wand"
  PeTool.SEL_AUTO -> "Auto"
  else -> ""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorScreen(photos: PhotoEditing, session: PhotoEditSession, messages: Flow<String>, say: (String) -> Unit) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val snackbar = remember { SnackbarHostState() }
  val view = remember(session) { ViewState() }
  var confirmClose by remember { mutableStateOf(false) }
  var newLayerDialog by remember { mutableStateOf(false) }
  var colourDialog by remember { mutableStateOf(false) }
  var lastEraseTool by remember { mutableStateOf(PeTool.ERASE) }
  var lastSelectTool by remember { mutableStateOf(PeTool.SEL_BRUSH) }
  val foundPreviews = remember(session.found) { session.found.map { session.maskPreview(it.mask) } }
  val saving by photos.saving.collectAsStateWithLifecycle()

  ShowMessages(messages, snackbar)
  val close = { if (session.hasChanges) confirmClose = true else photos.close(save = false) }
  BackHandler(enabled = session.busy == null && !saving) { close() }

  fun run(block: suspend () -> Unit) = scope.launch {
    try {
      block()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e("LwmPhoto", "Photo editor action failed", e)
      say(e.message ?: "That didn't work")
    }
  }

  fun autoSplit() = run {
    val n = session.autoSplit(context)
    say(
      if (n == 0) "No clear person, animal or thing was found. Choose the parts yourself in Select."
      else "Made $n new layer${if (n == 1) "" else "s"} and filled in the background. Tap Done to add them.",
    )
  }
  LaunchedEffect(session) {
    if (session.startWithAutoSplit) {
      session.startWithAutoSplit = false
      session.tab = PeTab.LAYERS
      session.tool = PeTool.PAN
      autoSplit()
    }
  }

  fun setTab(t: PeTab) {
    session.tab = t
    session.tool = when (t) {
      PeTab.CROP -> PeTool.CROP
      PeTab.ERASE -> lastEraseTool
      PeTab.SELECT -> lastSelectTool
      else -> PeTool.PAN
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        navigationIcon = { IconButton(onClick = { close() }) { Icon(Icons.Default.Close, "Close") } },
        title = { Text(if (session.areaMode != null) "Paint what moves" else "Edit photo") },
        actions = {
          IconButton(onClick = { session.undo() }, enabled = session.canUndo && session.busy == null) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
          IconButton(onClick = { session.redo() }, enabled = session.canRedo && session.busy == null) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
          Button(
            onClick = { photos.close(save = session.hasChanges) },
            enabled = session.busy == null && !saving,
            modifier = Modifier.padding(end = 8.dp),
          ) { Text("Done") }
        },
      )
    },
    snackbarHost = { SnackbarHost(snackbar) },
  ) { padding ->
    Column(Modifier.fillMaxSize().padding(padding)) {
      Box(Modifier.fillMaxWidth().weight(1f)) {
        PhotoCanvas(session, view, foundPreviews, onTap = { x, y ->
          when (session.tool) {
            PeTool.MAGIC_ERASE -> run { session.wandAt(x, y, erase = true) }
            PeTool.SEL_WAND -> run { session.wandAt(x, y, erase = false) }
            PeTool.SEL_AUTO -> {
              val f = session.foundAt(x, y)
              if (f != null) session.useFound(f) else if (session.found.isEmpty()) say("Tap \"Find subjects\" first")
            }
            else -> Unit
          }
        })
        IconButton(
          onClick = { view.zoom = 1f; view.panX = 0f; view.panY = 0f },
          modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)),
        ) { Icon(Icons.Default.FitScreen, "Fit the photo", tint = Color.White) }
        val busy = session.busy ?: if (saving) "Saving" else null
        if (busy != null) {
          Box(
            Modifier.fillMaxSize().background(Color(0x88000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } },
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              CircularProgressIndicator()
              Spacer(Modifier.height(8.dp))
              Text("$busy…", color = Color.White)
            }
          }
        }
      }
      if (session.areaMode == null) ScrollableTabRow(selectedTabIndex = session.tab.ordinal, edgePadding = 8.dp) {
        PeTab.entries.forEach { t ->
          val label = if (t == PeTab.LAYERS && session.parts.isNotEmpty()) "${t.label} (${session.parts.size})" else t.label
          Tab(selected = session.tab == t, onClick = { setTab(t) }, text = { Text(label) })
        }
      }
      Column(Modifier.fillMaxWidth().height(250.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (session.areaMode != null) AreaPaintPanel(session, onFind = { run { session.findSubjects(context) } }) else when (session.tab) {
          PeTab.CROP -> CropPanel(session, context)
          PeTab.ERASE -> ErasePanel(session, onTool = { lastEraseTool = it })
          PeTab.SELECT -> SelectPanel(
            session, onTool = { lastSelectTool = it }, onNewLayer = { newLayerDialog = true }, onColour = { colourDialog = true },
            onFind = { run { session.findSubjects(context); if (session.found.isEmpty()) say("Nothing clear was found; try the brush or magic wand") } },
            onFill = { run { session.fillSelection() } },
          )
          PeTab.EDGES -> EdgesPanel(session) { block -> run(block) }
          PeTab.LAYERS -> PartsPanel(session, onAutoSplit = { autoSplit() })
        }
      }
    }
  }

  if (confirmClose) {
    AlertDialog(
      onDismissRequest = { confirmClose = false },
      title = { Text("Leave without saving?") },
      text = { Text("Your changes to this photo will be lost.") },
      confirmButton = { TextButton(onClick = { confirmClose = false; photos.close(save = false) }) { Text("Leave") } },
      dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("Keep editing") } },
    )
  }
  if (newLayerDialog) {
    NewLayerDialog("Part ${session.parts.size + 1}", onDismiss = { newLayerDialog = false }) { name, takeOut ->
      run {
        say(
          if (session.newLayerFromSelection(name, takeOut)) "\"$name\" will be added as a layer when you tap Done"
          else "That part is empty or already erased",
        )
      }
    }
  }
  if (colourDialog) {
    ColorPickerDialog(0xFF000000.toInt(), onDismiss = { colourDialog = false }, onPick = { c -> colourDialog = false; session.colourSelection(c) })
  }
}

@Composable
private fun ErasePanel(session: PhotoEditSession, onTool: (PeTool) -> Unit) {
  SectionTitle("Erase", help = Help.PE_ERASE)
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(ERASE_TOOLS, session.tool, ::toolLabel, { session.tool = it; onTool(it) }, Modifier.weight(1f))
    HelpIcon("• Erase: ${Help.PE_ERASE_BRUSH}\n• Restore: ${Help.PE_RESTORE_BRUSH}\n• Magic erase: ${Help.PE_MAGIC_ERASE}", about = "Erase tools")
  }
  ToolOptions(session)
  SwitchRow("Show erased parts faintly", session.ghost, { session.ghost = it }, help = Help.PE_GHOST)
  OutlinedButton(onClick = { session.restoreAll() }) { Text("Bring everything back") }
}

@Composable
private fun SelectPanel(
  session: PhotoEditSession, onTool: (PeTool) -> Unit, onNewLayer: () -> Unit, onColour: () -> Unit, onFind: () -> Unit, onFill: () -> Unit,
) {
  SectionTitle("Choose a part", help = Help.PE_SELECT)
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(SELECT_TOOLS, session.tool, ::toolLabel, { session.tool = it; onTool(it) }, Modifier.weight(1f))
    HelpIcon(
      "• Brush: ${Help.PE_SEL_BRUSH}\n• Lasso: ${Help.PE_SEL_LASSO}\n• Magic wand: ${Help.PE_SEL_WAND}\n• Auto: ${Help.PE_SEL_AUTO}",
      about = "Selection tools",
    )
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(listOf(true, false), session.selAdd, { if (it) "Add" else "Remove" }, { session.selAdd = it }, Modifier.weight(1f))
    HelpIcon(Help.PE_SEL_MODE, about = "Add or remove")
  }
  if (session.tool == PeTool.SEL_AUTO) {
    OutlinedButton(onClick = onFind) { Text("Find subjects") }
    if (session.found.isNotEmpty()) {
      Hint("Tap a found part in the photo, or here:")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        session.found.forEachIndexed { i, f -> OutlinedButton(onClick = { session.useFound(f) }) { Text("Subject ${i + 1}", color = FOUND_TINTS[i % FOUND_TINTS.size]) } }
      }
    }
  } else ToolOptions(session)
  Row(verticalAlignment = Alignment.CenterVertically) {
    TextButton(onClick = { session.selectAll() }) { Text("All") }
    TextButton(onClick = { session.selectNone() }) { Text("None") }
    TextButton(onClick = { session.invertSelection() }) { Text("Swap") }
    TextButton(onClick = { session.selectVisible() }) { Text("What shows") }
    HelpIcon(Help.PE_SEL_ALL + " What shows: chooses everything that's visible in this layer now.", about = "All, none, swap")
  }
  val on = !session.selectionEmpty
  Action("New layer from this", Help.PE_NEW_LAYER, on, primary = true) { onNewLayer() }
  FlowRow {
    Action("Erase it", Help.PE_ERASE_SEL, on) { session.eraseSelection() }
    Action("Keep only it", Help.PE_KEEP_SEL, on) { session.keepOnlySelection() }
    Action("Fill it in", Help.PE_FILL_SEL, on) { onFill() }
    Action("Paint a colour", Help.PE_COLOUR_SEL, on) { onColour() }
  }
  if (!on) Hint("Choose a part first: paint, draw around it, or tap it.")
}

@Composable
private fun NewLayerDialog(suggested: String, onDismiss: () -> Unit, onMake: (name: String, takeOut: Boolean) -> Unit) {
  var name by remember { mutableStateOf(suggested) }
  var takeOut by remember { mutableStateOf(true) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("New layer from this part") },
    text = {
      Column {
        OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true)
        SwitchRow("Take it out of this layer", takeOut, { takeOut = it }, "Fills the gap it leaves", help = Help.PE_TAKE_OUT)
      }
    },
    confirmButton = {
      TextButton(onClick = {
        onDismiss()
        onMake(name.ifBlank { "Part" }, takeOut)
      }) { Text("Make layer") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun Action(text: String, help: String, enabled: Boolean, primary: Boolean = false, onClick: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    if (primary) Button(onClick = onClick, enabled = enabled) { Text(text) } else OutlinedButton(onClick = onClick, enabled = enabled) { Text(text) }
    HelpIcon(help, about = text)
  }
}

@Composable
private fun ToolOptions(session: PhotoEditSession) {
  when (session.tool) {
    PeTool.ERASE, PeTool.RESTORE, PeTool.SEL_BRUSH -> {
      LabeledSlider("Brush size", session.brushSize, 4f..90f, { session.brushSize = it }, format = { "${it.roundToInt()}" }, help = Help.PE_BRUSH_SIZE)
      LabeledSlider("Softness", session.softness, 0f..1f, { session.softness = it }, format = ::percent, help = Help.PE_SOFTNESS)
    }
    PeTool.MAGIC_ERASE, PeTool.SEL_WAND -> {
      LabeledSlider("Tolerance", session.tolerance, 0.01f..0.6f, { session.tolerance = it }, format = { percent(it / 0.6f) }, help = Help.PE_TOLERANCE)
      SwitchRow("Only the touching area", session.connected, { session.connected = it }, help = Help.PE_CONNECTED)
    }
    PeTool.SEL_LASSO -> Hint("Draw a loop around the part with one finger. Zoom and move with two fingers.")
    else -> Unit
  }
}

@Composable
private fun CropPanel(session: PhotoEditSession, context: Context) {
  val screen = remember { screenAspect(context) }
  SectionTitle("Crop", help = Help.PE_CROP)
  val shapes = listOf<Pair<String, Float?>>("Free" to null, "Screen" to screen, "Square" to 1f, "4:5" to 0.8f, "3:4" to 0.75f, "16:9" to 16f / 9f, "9:16" to 9f / 16f)
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(shapes, shapes.firstOrNull { it.second == session.aspect }, { it.first }, { s ->
      session.checkpoint()
      session.aspect = s.second
      session.applyAspect()
      session.mainChanged = true
    }, Modifier.weight(1f))
    HelpIcon(Help.PE_ASPECT, about = "Crop shape")
  }
  FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
    OutlinedButton(onClick = { session.turn(clockwise = false) }) { Text("Turn left") }
    OutlinedButton(onClick = { session.turn(clockwise = true) }) { Text("Turn right") }
    OutlinedButton(onClick = { session.mirror() }) { Text("Mirror") }
    HelpIcon(Help.PE_TURN, Modifier.align(Alignment.CenterVertically), about = "Turn and mirror")
    TextButton(onClick = { session.resetGeo() }) { Text("Reset") }
  }
}

@Composable
private fun EdgesPanel(session: PhotoEditSession, run: (suspend () -> Unit) -> Unit) {
  var soft by remember { mutableFloatStateOf(4f) }
  var move by remember { mutableFloatStateOf(-2f) }
  SectionTitle("Edges", help = Help.PE_EDGES)
  Row(verticalAlignment = Alignment.CenterVertically) {
    LabeledSlider("Soften", soft, 1f..30f, { soft = it }, Modifier.weight(1f), format = { "${it.roundToInt()} px" }, help = Help.PE_FEATHER)
    TextButton(onClick = { run { session.feather(soft) } }) { Text("Apply") }
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    LabeledSlider(
      "Move edge", move, -20f..20f, { move = it.roundToInt().toFloat() }, Modifier.weight(1f), format = { "${it.roundToInt()} px" },
      help = Help.PE_GROW,
    )
    TextButton(onClick = { run { session.growShrink(move) } }) { Text("Apply") }
  }
  FlowRow {
    Action("Smooth jagged edges", Help.PE_SMOOTH, true) { run { session.smoothEdges() } }
    Action("Snap to the picture", Help.PE_SNAP, true) { run { session.snapEdges() } }
    Action("Clean edge colours", Help.PE_CLEAN, true) { run { session.cleanEdgeColours() } }
  }
}

@Composable
private fun PartsPanel(session: PhotoEditSession, onAutoSplit: () -> Unit) {
  SectionTitle("New layers", help = Help.PE_PARTS)
  Action("Split automatically", Help.PE_AUTO_SPLIT, enabled = session.busy == null, primary = session.parts.isEmpty()) { onAutoSplit() }
  if (session.parts.isEmpty()) {
    Hint("None yet. In Select, choose a part (the person, a monster…) and tap \"New layer from this\". Do it once per part; what's left here becomes the background.")
  } else {
    Hint("Top = front. This photo's layer stays behind them.")
    session.parts.forEachIndexed { i, part ->
      Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(part.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
        OutlinedTextField(part.name, { part.name = it.take(30) }, singleLine = true, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        IconButton(onClick = { session.movePart(part, towardsFront = true) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Move to front") }
        IconButton(onClick = { session.movePart(part, towardsFront = false) }, enabled = i < session.parts.size - 1) { Icon(Icons.Default.KeyboardArrowDown, "Move back") }
        IconButton(onClick = { session.removePart(part) }) { Icon(Icons.Default.Delete, "Don't add this layer") }
      }
    }
  }
  SwitchRow("Give them depth", session.autoDepth, { session.autoDepth = it }, "Tilt and swipe make the photo look 3D", help = Help.PE_AUTO_DEPTH)
  SectionTitle("This layer", help = Help.PE_BACKGROUND)
  ChipRow(BackgroundChoice.entries, session.background, { it.label }, { session.background = it })
}

/** The photo, what shows of it, the choice, crop frame and the brush, with all touch handling. */
@Composable
private fun PhotoCanvas(session: PhotoEditSession, view: ViewState, foundPreviews: List<ImageBitmap>, onTap: (Int, Int) -> Unit) {
  var size by remember { mutableStateOf(IntSize.Zero) }
  var touch by remember { mutableStateOf<Offset?>(null) }
  var lasso by remember { mutableStateOf<List<Offset>>(emptyList()) }
  val density = LocalDensity.current.density
  val v = session.version // read so drawing follows every change
  val place = placement(session, if (size == IntSize.Zero) IntSize(1, 1) else size, view)
  val m = matrixOf(session, place)
  val cm = remember(m) { androidx.compose.ui.graphics.Matrix().apply { setFrom(m) } }
  val dst = IntSize(session.w, session.h)
  val inSelect = session.tab == PeTab.SELECT
  val inErase = session.tab == PeTab.ERASE

  fun toPhoto(p: Offset): Offset {
    val inv = Matrix()
    matrixOf(session, placement(session, size, view)).invert(inv)
    val pts = floatArrayOf(p.x, p.y)
    inv.mapPoints(pts)
    return Offset(pts[0], pts[1])
  }

  Box(
    Modifier
      .fillMaxSize()
      .background(Color(0xFF0B0D11))
      .onSizeChanged { size = it }
      .pointerInput(session) {
        awaitEachGesture {
          val first = awaitFirstDown(requireUnconsumed = false)
          val tool = session.tool
          val brushTool = tool == PeTool.ERASE || tool == PeTool.RESTORE || tool == PeTool.SEL_BRUSH
          val radius = { session.brushSize * density / placement(session, size, view).s }
          var stroke = false
          var crop: CropDrag? = null
          val start = first.position
          var moved = false
          if (session.busy == null) {
            if (brushTool) {
              val p = toPhoto(start)
              session.beginStroke(tool, p.x, p.y, radius())
              stroke = true
              touch = start
            } else if (tool == PeTool.SEL_LASSO) {
              lasso = listOf(start)
            } else if (tool == PeTool.CROP) {
              crop = CropDrag.start(session, placement(session, size, view), start, 28f * density)
              if (crop != null) session.checkpoint()
            }
          }
          var twoFinger = false
          var lastCentroid = start
          var lastSpread = 0f
          while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            if (pressed.size >= 2) {
              if (!twoFinger) {
                twoFinger = true
                if (stroke) { session.cancelStroke(); stroke = false; touch = null }
                lasso = emptyList()
                if (crop != null) { session.cancelStroke(); crop = null }
                lastCentroid = (pressed[0].position + pressed[1].position) / 2f
                lastSpread = (pressed[0].position - pressed[1].position).getDistance()
              } else {
                val c = (pressed[0].position + pressed[1].position) / 2f
                val spread = (pressed[0].position - pressed[1].position).getDistance()
                val before = placement(session, size, view)
                val factor = if (lastSpread > 0f) spread / lastSpread else 1f
                val newZoom = (view.zoom * factor).coerceIn(0.5f, 16f)
                // Keep the photo point under the fingers in place while zooming.
                val ux = (lastCentroid.x - before.ox) / before.s
                val uy = (lastCentroid.y - before.oy) / before.s
                view.zoom = newZoom
                val after = placement(session, size, view)
                view.panX += c.x - (after.ox + ux * after.s)
                view.panY += c.y - (after.oy + uy * after.s)
                lastCentroid = c
                lastSpread = spread
              }
              event.changes.forEach { it.consume() }
              continue
            }
            if (twoFinger) continue
            val ch = pressed[0]
            val pos = ch.position
            if ((pos - start).getDistance() > 8f * density) moved = true
            when {
              stroke -> {
                val p = toPhoto(pos)
                session.strokeTo(p.x, p.y, radius())
                touch = pos
              }
              tool == PeTool.SEL_LASSO && lasso.isNotEmpty() -> lasso = lasso + pos
              crop != null -> crop!!.drag(session, placement(session, size, view), pos)
              moved && (tool == PeTool.PAN || tool == PeTool.CROP || tool == PeTool.MAGIC_ERASE || tool == PeTool.SEL_WAND || tool == PeTool.SEL_AUTO) -> {
                val d = pos - ch.previousPosition
                view.panX += d.x
                view.panY += d.y
              }
            }
            ch.consume()
          }
          if (stroke) { session.endStroke(); touch = null }
          if (lasso.size > 2 && !twoFinger) {
            val pts = FloatArray(lasso.size * 2)
            lasso.forEachIndexed { i, o -> val p = toPhoto(o); pts[i * 2] = p.x; pts[i * 2 + 1] = p.y }
            session.lasso(pts)
          }
          lasso = emptyList()
          if (!moved && !twoFinger && session.busy == null && (tool == PeTool.MAGIC_ERASE || tool == PeTool.SEL_WAND || tool == PeTool.SEL_AUTO)) {
            val p = toPhoto(start)
            onTap(p.x.toInt(), p.y.toInt())
          }
        }
      },
  ) {
    // Checkerboard where the photo is (see-through parts show it).
    Canvas(Modifier.fillMaxSize()) {
      val r = place.rect()
      clipRect(r.left, r.top, r.right, r.bottom) {
        val cell = 12f * density
        var y = max(0f, r.top)
        var row = 0
        while (y < min(size.height.toFloat(), r.bottom)) {
          var x = max(0f, r.left)
          var col = row % 2
          while (x < min(size.width.toFloat(), r.right)) {
            drawRect(if (col % 2 == 0) Color(0xFF3A3F4B) else Color(0xFF2A2E38), Offset(x, y), Size(cell, cell))
            x += cell; col++
          }
          y += cell; row++
        }
      }
    }
    // Faint erased parts.
    if (session.ghost && (inErase || session.tool == PeTool.RESTORE)) {
      Canvas(Modifier.fillMaxSize()) { withTransform({ transform(cm) }) { drawImage(session.photo, dstSize = dst, alpha = 0.22f) } }
    }
    // The photo as it shows in this layer.
    Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
      if (v < 0) return@Canvas
      withTransform({ transform(cm) }) {
        drawImage(session.photo, dstSize = dst)
        drawImage(session.keepImage, dstSize = dst, blendMode = BlendMode.DstIn)
      }
    }
    Canvas(Modifier.fillMaxSize()) {
      if (inSelect) {
        withTransform({ transform(cm) }) {
          if (session.tool == PeTool.SEL_AUTO) foundPreviews.forEachIndexed { i, img ->
            drawImage(img, dstSize = dst, colorFilter = ColorFilter.tint(FOUND_TINTS[i % FOUND_TINTS.size].copy(alpha = 0.3f), BlendMode.SrcIn))
          }
          drawImage(session.selImage, dstSize = dst, colorFilter = ColorFilter.tint(SEL_TINT.copy(alpha = 0.5f), BlendMode.SrcIn))
        }
      }
      drawCropFrame(session, place, density)
      if (lasso.size > 1) {
        val path = Path().apply { moveTo(lasso[0].x, lasso[0].y); lasso.drop(1).forEach { lineTo(it.x, it.y) } }
        drawPath(path, Color.White, style = Stroke(2f * density, cap = StrokeCap.Round))
      }
      touch?.let { t ->
        drawCircle(Color.White, session.brushSize * density, t, style = Stroke(1.5f * density))
        drawLoupe(session, cm, dst, t, density, inSelect, size)
      }
    }
  }
}

/** A magnifier in a top corner while painting, so the edge under the finger can be seen. */
private fun DrawScope.drawLoupe(session: PhotoEditSession, cm: androidx.compose.ui.graphics.Matrix, dst: IntSize, t: Offset, density: Float, inSelect: Boolean, size: IntSize) {
  val radius = 62f * density
  val k = 2.5f
  val center = if (t.x < size.width / 2f && t.y < radius * 3f) Offset(size.width - radius - 12f * density, radius + 12f * density) else Offset(radius + 12f * density, radius + 12f * density)
  val clip = Path().apply { addOval(Rect(center, radius)) }
  drawCircle(Color(0xFF2A2E38), radius, center)
  clipPath(clip) {
    withTransform({
      translate(center.x - t.x * k, center.y - t.y * k)
      scale(k, k, Offset.Zero)
      transform(cm)
    }) {
      drawContext.canvas.saveLayer(Rect(0f, 0f, dst.width.toFloat(), dst.height.toFloat()), Paint())
      drawImage(session.photo, dstSize = dst)
      drawImage(session.keepImage, dstSize = dst, blendMode = BlendMode.DstIn)
      drawContext.canvas.restore()
      if (inSelect) drawImage(session.selImage, dstSize = dst, colorFilter = ColorFilter.tint(SEL_TINT.copy(alpha = 0.5f), BlendMode.SrcIn))
    }
  }
  drawCircle(Color.White, session.brushSize * density * k, center, style = Stroke(1.5f * density))
  drawCircle(Color.White, radius, center, style = Stroke(2f * density))
}

private fun DrawScope.drawCropFrame(session: PhotoEditSession, p: Placement, density: Float) {
  val g = session.geo
  val img = p.rect()
  val crop = Rect(img.left + g.l * img.width, img.top + g.t * img.height, img.left + g.r * img.width, img.top + g.b * img.height)
  val dim = Color(0xB0000000)
  drawRect(dim, Offset(img.left, img.top), Size(img.width, crop.top - img.top))
  drawRect(dim, Offset(img.left, crop.bottom), Size(img.width, img.bottom - crop.bottom))
  drawRect(dim, Offset(img.left, crop.top), Size(crop.left - img.left, crop.height))
  drawRect(dim, Offset(crop.right, crop.top), Size(img.right - crop.right, crop.height))
  if (session.tab != PeTab.CROP) return
  drawRect(Color.White, crop.topLeft, crop.size, style = Stroke(2f * density))
  for (i in 1..2) {
    drawLine(Color(0x88FFFFFF), Offset(crop.left + crop.width * i / 3f, crop.top), Offset(crop.left + crop.width * i / 3f, crop.bottom), 1f * density)
    drawLine(Color(0x88FFFFFF), Offset(crop.left, crop.top + crop.height * i / 3f), Offset(crop.right, crop.top + crop.height * i / 3f), 1f * density)
  }
  for (c in listOf(crop.topLeft, crop.topRight, crop.bottomLeft, crop.bottomRight)) drawCircle(Color.White, 7f * density, c)
}

/** Dragging a crop corner, side or the whole frame. */
private class CropDrag(val corner: Int, val startPos: Offset, val start: Geo) {
  fun drag(session: PhotoEditSession, p: Placement, pos: Offset) {
    val dx = (pos.x - startPos.x) / (p.tw * p.s)
    val dy = (pos.y - startPos.y) / (p.th * p.s)
    var (l, t, r, b) = listOf(start.l, start.t, start.r, start.b)
    val min = 0.05f
    when (corner) {
      0 -> { l = (l + dx).coerceIn(0f, r - min); t = (t + dy).coerceIn(0f, b - min) }
      1 -> { r = (r + dx).coerceIn(l + min, 1f); t = (t + dy).coerceIn(0f, b - min) }
      2 -> { l = (l + dx).coerceIn(0f, r - min); b = (b + dy).coerceIn(t + min, 1f) }
      3 -> { r = (r + dx).coerceIn(l + min, 1f); b = (b + dy).coerceIn(t + min, 1f) }
      4 -> { // move
        val mx = dx.coerceIn(-l, 1f - r)
        val my = dy.coerceIn(-t, 1f - b)
        l += mx; r += mx; t += my; b += my
      }
      5 -> l = (l + dx).coerceIn(0f, r - min)
      6 -> r = (r + dx).coerceIn(l + min, 1f)
      7 -> t = (t + dy).coerceIn(0f, b - min)
      8 -> b = (b + dy).coerceIn(t + min, 1f)
    }
    val a = session.aspect
    if (a != null && corner in 0..3) {
      // Keep the chosen shape: height follows width.
      val wPx = (r - l) * p.tw
      val hFrac = (wPx / a) / p.th
      if (corner <= 1) t = (b - hFrac).coerceAtLeast(0f) else b = (t + hFrac).coerceAtMost(1f)
    }
    session.setCrop(l, t, r, b, record = false)
  }

  companion object {
    fun start(session: PhotoEditSession, p: Placement, pos: Offset, grab: Float): CropDrag? {
      val g = session.geo
      val img = p.rect()
      val x0 = img.left + g.l * img.width; val x1 = img.left + g.r * img.width
      val y0 = img.top + g.t * img.height; val y1 = img.top + g.b * img.height
      val corners = listOf(Offset(x0, y0), Offset(x1, y0), Offset(x0, y1), Offset(x1, y1))
      corners.forEachIndexed { i, c -> if ((c - pos).getDistance() < grab) return CropDrag(i, pos, g) }
      val inY = pos.y in y0..y1
      val inX = pos.x in x0..x1
      val edge = when {
        session.aspect != null -> -1
        inY && abs(pos.x - x0) < grab -> 5
        inY && abs(pos.x - x1) < grab -> 6
        inX && abs(pos.y - y0) < grab -> 7
        inX && abs(pos.y - y1) < grab -> 8
        else -> -1
      }
      if (edge > 0) return CropDrag(edge, pos, g)
      return if (inX && inY) CropDrag(4, pos, g) else null
    }
  }
}

/** Painting the part of the photo that will move (opened from "Bring to life" or Moving parts). */
@Composable
private fun AreaPaintPanel(session: PhotoEditSession, onFind: () -> Unit) {
  val kind = session.areaMode ?: return
  SectionTitle("Paint the part that is ${liveLabel(kind).lowercase()}", help = Help.LIVE_AREAS)
  Hint("Cover it with the purple paint, then tap Done. Zoom with two fingers for small parts.")
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(SELECT_TOOLS, session.tool, ::toolLabel, { session.tool = it }, Modifier.weight(1f))
    HelpIcon(
      "• Brush: ${Help.PE_SEL_BRUSH}\n• Lasso: ${Help.PE_SEL_LASSO}\n• Magic wand: ${Help.PE_SEL_WAND}\n• Auto: ${Help.PE_SEL_AUTO}",
      about = "Selection tools",
    )
  }
  Row(verticalAlignment = Alignment.CenterVertically) {
    ChipRow(listOf(true, false), session.selAdd, { if (it) "Add" else "Remove" }, { session.selAdd = it }, Modifier.weight(1f))
    HelpIcon(Help.PE_SEL_MODE, about = "Add or remove")
  }
  if (session.tool == PeTool.SEL_AUTO) {
    OutlinedButton(onClick = onFind) { Text("Find subjects") }
    if (session.found.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      session.found.forEachIndexed { i, f -> OutlinedButton(onClick = { session.useFound(f) }) { Text("Subject ${i + 1}", color = FOUND_TINTS[i % FOUND_TINTS.size]) } }
    }
  } else ToolOptions(session)
  Row(verticalAlignment = Alignment.CenterVertically) {
    TextButton(onClick = { session.selectAll() }) { Text("All") }
    TextButton(onClick = { session.selectNone() }) { Text("None") }
    TextButton(onClick = { session.invertSelection() }) { Text("Swap") }
    HelpIcon(Help.PE_SEL_ALL, about = "All, none, swap")
  }
}
