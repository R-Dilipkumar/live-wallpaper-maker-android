package io.github.rdilipkumar.livewallpapermaker.ui.effects

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectMaps
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EraserStroke
import io.github.rdilipkumar.livewallpapermaker.engine.effects.Pt
import io.github.rdilipkumar.livewallpapermaker.ui.JobRunner
import io.github.rdilipkumar.livewallpapermaker.ui.ShowMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/** Draw effects on a photo with arrows. The picture fills the screen; everything else sits on top of it. */
@Composable
fun EffectScreen(drawing: EffectDrawing, s: EffectSession, jobs: JobRunner, messages: Flow<String>, say: (String) -> Unit) {
  val snackbar = remember { SnackbarHostState() }
  val job by jobs.status.collectAsStateWithLifecycle()
  var drawingNow by remember { mutableStateOf(false) }
  var speed by remember { mutableStateOf("") }
  var leaving by remember { mutableStateOf(false) }
  var panelHeight by remember { mutableIntStateOf(0) }
  ShowMessages(messages, snackbar)
  KeepEdgesForDrawing()
  val leave = { if (s.hasChanges) leaving = true else drawing.close() }
  BackHandler { if (job != null) jobs.cancel() else if (s.chosen != null) s.select(-1) else leave() }
  val scope = rememberCoroutineScope()
  val prefs = LocalContext.current.getSharedPreferences("ui", Context.MODE_PRIVATE)
  LaunchedEffect(s) { s.advanced = prefs.getBoolean(ADVANCED, false) }
  val paintOutline = { strokes: List<EraserStroke> ->
    s.checkpoint()
    scope.launch {
      val o = withContext(Dispatchers.Default) { drawing.outlineFrom(strokes, s.eraserPhoto) }
      if (o == null) s.dropCheckpoint() else startOn(s, o, strokes.flatMap { q -> q.pts.flatMap { listOf(Pt(it.x - q.size, it.y - q.size), Pt(it.x + q.size, it.y + q.size)) } })
    }
    Unit
  }

  BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
    val density = LocalDensity.current
    val k = min(constraints.maxWidth / s.photo.width.toFloat(), constraints.maxHeight / s.photo.height.toFloat())
    val w = s.photo.width * k * s.zoom
    val h = s.photo.height * k * s.zoom
    val shift by animateFloatAsState(shiftFor(s, min(w, h), h, constraints.maxHeight.toFloat(), panelHeight.toFloat()), label = "picture shift")
    val move = if (s.zoom > 1f) s.pan else Offset(0f, shift)
    val view = PictureView((constraints.maxWidth - w) / 2 + move.x, (constraints.maxHeight - h) / 2 + move.y, w, h)
    Picture(
      s, Modifier.align(Alignment.Center).offset { IntOffset(move.x.roundToInt(), move.y.roundToInt()) }.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() }),
      onSpeed = { speed = it }, say = say,
    )
    ArrowLayer(s, view, rememberTint(s), { drawingNow = it }, onLoop = { loop, start -> takeLoop(drawing, s, loop, start, say) }, onOutline = paintOutline, say, Modifier.fillMaxSize())

    Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(10.dp)) {
      TopBar(s, idle = job == null, onBack = leave, onAdvanced = {
        s.advanced = !s.advanced
        prefs.edit().putBoolean(ADVANCED, s.advanced).apply()
      }, onSave = { drawing.save(s) })
      if (s.advanced) Text("$speed, ${s.arrows.size} arrow${if (s.arrows.size == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.background(Color(0xB8141518), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
      if (s.zoom > 1f) FilledTonalButton(onClick = { s.zoom = 1f; s.pan = Offset.Zero }) { Text("Whole picture") }
    }
    AnimatedVisibility(!drawingNow && job == null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
      EffectDock(drawing, s, Modifier.onSizeChanged { panelHeight = it.height })
    }
    job?.let { j ->
      Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(j.label, style = MaterialTheme.typography.titleMedium)
          LinearProgressIndicator(progress = { j.progress }, modifier = Modifier.fillMaxWidth())
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${(j.progress * 100).roundToInt()}%", Modifier.weight(1f))
            TextButton(onClick = jobs::cancel) { Text("Cancel") }
          }
        }
      }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 96.dp))
  }
  if (leaving) AlertDialog(
    onDismissRequest = { leaving = false },
    title = { Text("Leave without saving?") },
    text = { Text("The arrows on this photo will be lost.") },
    confirmButton = { TextButton(onClick = { leaving = false; drawing.close() }) { Text("Leave") } },
    dismissButton = { TextButton(onClick = { leaving = false }) { Text("Stay") } },
  )
}

/** Turns the eraser's strokes and the brushed areas into maps off the main thread, and gives the red tint of the eraser. */
@Composable
private fun rememberTint(s: EffectSession): ImageBitmap? {
  val areas = s.arrows.mapNotNull { a -> a.area?.id?.let { it to a.fx } }
  LaunchedEffect(s.strokes, areas) {
    val arrows = s.arrows
    val strokes = s.strokes
    val before = s.maps
    s.maps = if (areas.isEmpty() && strokes.isEmpty()) EffectMaps.NONE else withContext(Dispatchers.Default) { EffectMaps.of(arrows, strokes, s.eraserPhoto, before) }
  }
  if (s.fx != EffectSession.ERASER_ID || s.strokes.isEmpty()) return null
  val map = s.maps.limits[s.eraser.fx] ?: s.maps.limits[EraserStroke.EVERY] ?: return null
  return remember(map) {
    val red = IntArray(map.w * map.h) { ((1 - map.stays(it % map.w, it / map.w)) * 130).roundToInt() shl 24 or 0xFF3C46 }
    Bitmap.createBitmap(red, map.w, map.h, Bitmap.Config.ARGB_8888).asImageBitmap()
  }
}

/** Without this, an arrow that starts at the side of the screen is taken as Android's back swipe. It only counts at full height while the navigation bar is hidden. */
@Composable
private fun KeepEdgesForDrawing() {
  val window = LocalActivity.current?.window ?: return
  DisposableEffect(window) {
    val bars = WindowCompat.getInsetsController(window, window.decorView)
    val before = bars.systemBarsBehavior
    bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    bars.hide(WindowInsetsCompat.Type.navigationBars())
    onDispose {
      bars.show(WindowInsetsCompat.Type.navigationBars())
      bars.systemBarsBehavior = before
    }
  }
}

/** How far the picture slides so the dock never hides what is being changed. A picture that fits above it is shown whole. */
private fun shiftFor(s: EffectSession, side: Float, h: Float, screen: Float, panel: Float): Float {
  if (panel == 0f) return 0f
  val free = screen - panel
  if (h <= free - TOP_BAR) return (free + TOP_BAR) / 2 - screen / 2
  val c = s.pathOf(s.chosen ?: return 0f)
  val top = (screen - h) / 2
  if (c.bottom * side + top < free - 40) return 0f
  return ((free + TOP_BAR) / 2 - (c.top + c.bottom) / 2 * side - top).coerceIn(-panel, 0f)
}

private const val ADVANCED = "effectsAdvanced"

/** The character is known now: an arrow through it makes it move. */
private fun startOn(s: EffectSession, o: Outline, around: List<Pt>) {
  s.useOutline(o)
  val there = s.arrows.indexOfFirst { it.fx == s.fx }
  if (there >= 0) return s.select(there)
  val x = (around.minOf { it.x } + around.maxOf { it.x }) / 2
  s.select(s.begin(Pt(x, around.maxOf { it.y }), Pt(x, around.minOf { it.y })))
}

private const val TOP_BAR = 160f

private fun takeLoop(drawing: EffectDrawing, s: EffectSession, loop: List<Pt>, start: Boolean, say: (String) -> Unit) {
  val o = drawing.outlineFrom(loop, s.photo)
  if (o == null) {
    s.dropCheckpoint()
    return say("Draw a loop around the person")
  }
  if (start) return startOn(s, o, loop)
  s.useOutline(o)
  say("Outlined")
}

@Composable
private fun Picture(s: EffectSession, modifier: Modifier, onSpeed: (String) -> Unit, say: (String) -> Unit) {
  val context = LocalContext.current
  val view = remember(s) {
    EffectPreview(context, s.effects, onSpeed, onBroken = { s.broken += it.id; say("${it.name} doesn't run on this phone") }, onFailed = say)
      .apply { fitTo(s.photo.width, s.photo.height) }
  }
  view.frame = PreviewFrame(s.picture, s.arrows)
  LifecycleResumeEffect(view) {
    view.onResume()
    onPauseOrDispose { view.onPause() }
  }
  AndroidView({ view }, modifier)
}

@Composable
private fun TopBar(s: EffectSession, idle: Boolean, onBack: () -> Unit, onAdvanced: () -> Unit, onSave: () -> Unit) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
    RoundButton(Icons.AutoMirrored.Filled.Undo, "Undo", s::undo, s.canUndo && idle)
    RoundButton(if (s.showArrows) Icons.Default.Visibility else Icons.Default.VisibilityOff, if (s.showArrows) "Hide arrows" else "Show arrows", {
      s.showArrows = !s.showArrows
      if (!s.showArrows) s.select(-1)
    })
    RoundButton(Icons.Default.Tune, if (s.advanced) "Show only the main controls" else "Show all controls", onAdvanced, on = s.advanced)
    Box(Modifier.weight(1f))
    Button(onClick = onSave, enabled = idle, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF111111))) { Text("Save loop") }
  }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true, on: Boolean = false) =
  FilledTonalIconButton(
    onClick, enabled = enabled,
    colors = IconButtonDefaults.filledTonalIconButtonColors(
      containerColor = if (on) Color.White else Color(0xB8141518), contentColor = if (on) Color(0xFF111111) else Color.White,
      disabledContainerColor = Color(0x80141518), disabledContentColor = Color(0xFF6B6D76),
    ),
  ) { Icon(icon, contentDescription = label) }
