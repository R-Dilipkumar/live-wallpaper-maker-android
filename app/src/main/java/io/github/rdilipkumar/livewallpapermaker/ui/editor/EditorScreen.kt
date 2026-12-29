package io.github.rdilipkumar.livewallpapermaker.ui.editor

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rdilipkumar.livewallpapermaker.engine.TriggerEvent
import io.github.rdilipkumar.livewallpapermaker.engine.WallpaperRenderer
import io.github.rdilipkumar.livewallpapermaker.engine.model.LayerType
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneSwitching
import io.github.rdilipkumar.livewallpapermaker.ui.Help
import io.github.rdilipkumar.livewallpapermaker.ui.HelpIcon
import io.github.rdilipkumar.livewallpapermaker.ui.ImportJob
import io.github.rdilipkumar.livewallpapermaker.ui.LocalTweak
import io.github.rdilipkumar.livewallpapermaker.ui.MainViewModel
import io.github.rdilipkumar.livewallpapermaker.ui.ShowMessages
import io.github.rdilipkumar.livewallpapermaker.ui.lwmSliderColors
import io.github.rdilipkumar.livewallpapermaker.ui.screenAspect
import io.github.rdilipkumar.livewallpapermaker.wallpaper.LiveWallpaperService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Editor-only "what if" values for trying scene rules and day colours in the preview. */
class PreviewSim {
  var locked by mutableStateOf(false)

  /** null = real time. */
  var minute by mutableStateOf<Int?>(null)

  /** null = real battery level. */
  var battery by mutableStateOf<Int?>(null)

  /** Pretend tilt -1..1 (null = the real sensor). */
  var tilt by mutableStateOf<Float?>(null)
}

enum class EditorTab(val label: String) { LAYERS("Layers"), EDIT("Edit"), EFFECTS("Filters"), MOTION("Motion"), SCENES("Scenes"), WALLPAPER("Wallpaper") }

/** While editing, scenes stay where the user put them: no timers, time windows or intros (unless "Play as wallpaper"). */
private fun Project.forEditing(): Project = copy(
  scenes = scenes.map { it.copy(timeWindow = null, onlyWhileCharging = false, isIntro = false) },
  switching = SceneSwitching(),
)

/** What the editor screen itself remembers (the project lives in [ProjectEditor]). */
@Stable
class EditorUi(tab: EditorTab = EditorTab.LAYERS, previewShare: Float = 0.5f, fullPreview: Boolean = false) {
  var tab by mutableStateOf(tab)
  var playing by mutableStateOf(false)
  var paused by mutableStateOf(false)
  var tiltOn by mutableStateOf(true)
  var swipe by mutableFloatStateOf(0.5f)

  /** The preview's part of the height, and whether it takes all of it. */
  var previewShare by mutableFloatStateOf(previewShare)
  var fullPreview by mutableStateOf(fullPreview)

  /** What a slider is changing right now, shown over the preview. */
  var tweak by mutableStateOf<String?>(null)
  val sim = PreviewSim()

  fun resizePreview(by: Float) {
    previewShare = (previewShare + by).coerceIn(MIN_PREVIEW, MAX_PREVIEW)
  }

  companion object {
    val Saver = listSaver<EditorUi, Any>(
      save = { listOf(it.tab.name, it.previewShare, it.fullPreview) },
      restore = { EditorUi(EditorTab.valueOf(it[0] as String), it[1] as Float, it[2] as Boolean) },
    )
  }
}

/** Opens Android's pickers and hands the result to the right place, also if the screen turned meanwhile. */
private class Pickers(val media: (String?) -> Unit, val depthPhoto: () -> Unit, val font: (String) -> Unit)

@Composable
private fun rememberPickers(actions: MediaActions): Pickers {
  var mediaTarget by rememberSaveable { mutableStateOf<String?>(null) }
  var fontTarget by rememberSaveable { mutableStateOf<String?>(null) }
  val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) actions.onPicked(uri, mediaTarget)
  }
  val depthPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) actions.makeDepthPhoto(uri)
  }
  val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    val target = fontTarget
    if (uri != null && target != null) actions.importFont(uri, target)
  }
  val pickers = Pickers(
    media = { target ->
      mediaTarget = target
      mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    },
    depthPhoto = { depthPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    font = { layerId ->
      fontTarget = layerId
      fontPicker.launch(FONT_TYPES)
    },
  )
  val request by actions.pickRequest.collectAsStateWithLifecycle()
  LaunchedEffect(request) {
    val r = request ?: return@LaunchedEffect
    actions.pickRequest.value = null
    when (r.kind) {
      PickKind.DEPTH_PHOTO -> pickers.depthPhoto()
      PickKind.MEDIA -> pickers.media(r.targetLayerId)
    }
  }
  return pickers
}

private val FONT_TYPES = arrayOf(
  "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/font-sfnt", "application/octet-stream",
)

/** Keeps the renderer showing what the editor shows. */
@Composable
private fun SyncPreview(renderer: WallpaperRenderer, ui: EditorUi, shown: Project, sceneId: String?) {
  val sim = ui.sim
  LaunchedEffect(ui.playing) { renderer.setAutoScenes(ui.playing) }
  LaunchedEffect(shown) { renderer.setProject(shown) }
  LaunchedEffect(sceneId, ui.playing) { if (!ui.playing && sceneId != null) renderer.showScene(sceneId, animate = false) }
  LaunchedEffect(ui.swipe) { renderer.setSwipe(ui.swipe) }
  LaunchedEffect(ui.tiltOn) { renderer.setTiltAllowed(ui.tiltOn) }
  LaunchedEffect(ui.paused) { renderer.setPaused(ui.paused) }
  // Pretend lock screen / time / battery, so scene rules and day colours can be tried in the preview.
  LaunchedEffect(ui.playing, sim.locked) { renderer.setSimulatedLock(if (ui.playing) sim.locked else null) }
  LaunchedEffect(sim.minute) { renderer.setTimeOverride(sim.minute) }
  LaunchedEffect(sim.battery) { renderer.setBatteryOverride(sim.battery) }
  val forward = shown.switching.byTilt?.forward == true
  LaunchedEffect(sim.tilt, forward) {
    val t = sim.tilt
    when {
      t == null -> renderer.setManualTilt(null, null)
      forward -> renderer.setManualTilt(0f, t)
      else -> renderer.setManualTilt(t, 0f)
    }
  }
}

@Composable
fun EditorScreen(vm: MainViewModel) {
  val editor = vm.editor
  val project = editor.project.collectAsStateWithLifecycle().value ?: return
  val sceneId by editor.selectedSceneId.collectAsStateWithLifecycle()
  val layerId by editor.selectedLayerId.collectAsStateWithLifecycle()
  val job by vm.jobs.status.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbar = remember { SnackbarHostState() }
  val ui = rememberSaveable(saver = EditorUi.Saver) { EditorUi() }
  val controller = rememberPreviewController(vm.repo.storage, vm::say)
  val pickers = rememberPickers(vm.media)
  var exporting by remember { mutableStateOf(false) }
  var renaming by remember { mutableStateOf(false) }
  var lifeTarget by remember { mutableStateOf<String?>(null) }

  val scene = project.scenes.firstOrNull { it.id == sceneId } ?: project.scenes.firstOrNull()
  val shown = remember(project, ui.playing) { if (ui.playing) project else project.forEditing() }
  SyncPreview(controller.renderer, ui, shown, scene?.id)
  ShowMessages(vm.messages, snackbar)
  ShareWhenReady(vm, context)
  LaunchedEffect(ui.tweak) {
    if (ui.tweak == null) return@LaunchedEffect
    delay(1500)
    ui.tweak = null
  }

  // Leaving the editor saves the current preview as the project's thumbnail.
  val close = {
    controller.capture()?.let { vm.savePoster(it) }
    vm.closeEditor()
  }
  BackHandler { if (ui.fullPreview) ui.fullPreview = false else close() }

  Scaffold(
    topBar = {
      EditorTopBar(
        editor, project.name, idle = job == null, onClose = close, onRename = { renaming = true }, onExport = { exporting = true },
        onApply = { applyWallpaper(context, vm, controller, project) },
      )
    },
    snackbarHost = { SnackbarHost(snackbar) },
  ) { padding ->
    var height by remember { mutableIntStateOf(1) }
    Column(Modifier.fillMaxSize().padding(padding).imePadding().onSizeChanged { height = it.height }) {
      job?.let { JobBar(it, onCancel = vm.jobs::cancel) }
      PreviewArea(
        editor, controller, ui, shown, scene, layerId,
        Modifier.fillMaxWidth().then(if (ui.fullPreview) Modifier.weight(1f) else Modifier.fillMaxHeight(ui.previewShare)),
      )
      if (!ui.fullPreview) ResizeBar { dy -> ui.resizePreview(dy / height.coerceAtLeast(1)) }
      PreviewControls(ui)
      if (!ui.fullPreview) EditorTabs(vm, ui, controller, project, scene, layerId, pickers, onLife = { lifeTarget = it }, Modifier.weight(1f))
    }
  }

  vm.media.pendingClip.collectAsStateWithLifecycle().value?.let { ImportSheet(vm.media, it) }
  project.scenes.flatMap { it.layers }.firstOrNull { it.id == lifeTarget }?.let { l ->
    BringToLifeSheet(editor, vm.photos, vm::say, l) { lifeTarget = null }
  }
  if (exporting) ExportSheet(project, scene, vm::exportScene, onDismiss = { exporting = false })
  if (renaming) RenameDialog(project.name, onDismiss = { renaming = false }, onRename = editor::rename)
}

@Composable
private fun ShareWhenReady(vm: MainViewModel, context: Context) {
  val share by vm.shareRequest.collectAsStateWithLifecycle()
  LaunchedEffect(share) {
    val r = share ?: return@LaunchedEffect
    vm.shareRequest.value = null
    val send = Intent(Intent.ACTION_SEND).apply {
      type = r.mime
      putExtra(Intent.EXTRA_STREAM, r.uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share your wallpaper"))
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(
  editor: ProjectEditor, name: String, idle: Boolean,
  onClose: () -> Unit, onRename: () -> Unit, onExport: () -> Unit, onApply: suspend () -> Unit,
) {
  val scope = rememberCoroutineScope()
  val canUndo by editor.canUndo.collectAsStateWithLifecycle()
  val canRedo by editor.canRedo.collectAsStateWithLifecycle()
  TopAppBar(
    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
    title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onRename)) },
    actions = {
      IconButton(onClick = editor::undo, enabled = canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
      IconButton(onClick = editor::redo, enabled = canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
      IconButton(onClick = onExport, enabled = idle) { Icon(Icons.Default.Share, "Export as video or GIF") }
      Button(onClick = { scope.launch { onApply() } }, enabled = idle, modifier = Modifier.padding(end = 8.dp)) { Text("Apply") }
    },
  )
}

@Composable
private fun JobBar(job: ImportJob, onCancel: () -> Unit) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text("${job.label}… ${(job.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
      LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
    }
    IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancel") }
  }
}

@Composable
private fun PreviewArea(
  editor: ProjectEditor, controller: PreviewController, ui: EditorUi, shown: Project, scene: Scene?, layerId: String?, modifier: Modifier,
) {
  val context = LocalContext.current
  val aspect = remember { screenAspect(context) }
  Box(modifier.padding(top = 4.dp), contentAlignment = Alignment.Center) {
    PreviewSurface(
      controller = controller,
      project = shown,
      scene = scene,
      selectedLayerId = layerId,
      swipe = ui.swipe,
      onSelect = { editor.selectedLayerId.value = it },
      onTransform = { id, t -> editor.updateLayer(id, "gesture") { it.copy(transform = t) } },
      playMode = ui.playing,
      onWallpaperTap = { x, y, double ->
        controller.renderer.touch(x, y)
        if (double) controller.renderer.trigger(TriggerEvent.DOUBLE_TAP)
      },
      modifier = Modifier.fillMaxHeight().aspectRatio(aspect).clip(RoundedCornerShape(14.dp)),
    )
    // What's being changed right now, so slider moves are easy to follow in the preview.
    ui.tweak?.let { msg ->
      Text(
        msg, color = Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).clip(RoundedCornerShape(50))
          .background(Color(0xCC101318)).padding(horizontal = 14.dp, vertical = 6.dp),
      )
    }
    Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
      if (ui.fullPreview) {
        PreviewButton(Icons.Default.FullscreenExit, "Leave full screen") { ui.fullPreview = false }
      } else {
        PreviewButton(Icons.Default.UnfoldLess, "Smaller preview") { ui.resizePreview(-0.12f) }
        PreviewButton(Icons.Default.UnfoldMore, "Bigger preview") { ui.resizePreview(0.12f) }
        PreviewButton(Icons.Default.Fullscreen, "Full screen preview") { ui.fullPreview = true }
      }
    }
    PlayButtons(controller.renderer, ui, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
  }
}

/** Play as wallpaper (timers, intros, time of day) and its test buttons, named in words. */
@Composable
private fun PlayButtons(renderer: WallpaperRenderer, ui: EditorUi, modifier: Modifier) {
  val sim = ui.sim
  Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    if (!ui.playing) {
      PreviewPill(Icons.Default.SlowMotionVideo, "Play as wallpaper") { ui.playing = true }
      return@Row
    }
    PreviewPill(Icons.Default.Stop, "Stop", highlighted = true) { ui.playing = false }
    if (sim.locked) {
      PreviewPill(Icons.Default.LockOpen, "Unlock") {
        sim.locked = false
        renderer.trigger(TriggerEvent.UNLOCK)
      }
    } else {
      PreviewPill(Icons.Default.Lock, "Lock") {
        sim.locked = true
        renderer.trigger(TriggerEvent.SCREEN_ON)
      }
    }
    PreviewPill(Icons.Default.TouchApp, "Double-tap") { renderer.trigger(TriggerEvent.DOUBLE_TAP) }
  }
}

/** Drag this bar to make the preview bigger or smaller. */
@Composable
private fun ResizeBar(onDrag: (Float) -> Unit) {
  val latest by rememberUpdatedState(onDrag)
  Box(
    Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Drag to resize the preview" }.pointerInput(Unit) {
      detectVerticalDragGestures { change, dy ->
        change.consume()
        latest(dy)
      }
    },
    contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.size(44.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.outline))
  }
}

@Composable
private fun EditorTabs(
  vm: MainViewModel, ui: EditorUi, controller: PreviewController, project: Project, scene: Scene?, layerId: String?,
  pickers: Pickers, onLife: (String) -> Unit, modifier: Modifier,
) {
  val all by vm.allOptions.collectAsStateWithLifecycle()
  val editor = vm.editor
  val layer = scene?.layers?.firstOrNull { it.id == layerId }
  val play = { ui.playing = true }
  ScrollableTabRow(selectedTabIndex = ui.tab.ordinal, edgePadding = 8.dp) {
    EditorTab.entries.forEach { t -> Tab(selected = ui.tab == t, onClick = { ui.tab = t }, text = { Text(t.label) }) }
  }
  CompositionLocalProvider(LocalTweak provides { ui.tweak = it }) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
      if (ui.tab != EditorTab.LAYERS) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = all, onClick = { vm.setAllOptions(!all) }, label = { Text(if (all) "All options" else "Main options") })
        HelpIcon(Help.ALL_OPTIONS, about = "Main or all options")
      }
      when (ui.tab) {
        EditorTab.LAYERS -> LayersPanel(
          editor, vm.photos, { vm.effects.reopen(project, it) }, vm.repo.storage, project, scene, layerId, pickers.media, pickers.depthPhoto,
          onEdit = { ui.tab = EditorTab.EDIT }, onFilters = { ui.tab = EditorTab.EFFECTS }, onLife = onLife,
        )
        EditorTab.EDIT -> EditPanel(editor, vm.media, vm.photos, project, layer, pickers.media, pickers.font, all)
        EditorTab.EFFECTS -> EffectsPanel(editor, layer, all)
        EditorTab.MOTION -> MotionPanel(editor, vm.photos, layer, controller, all)
        EditorTab.SCENES -> ScenesPanel(editor, vm::say, project, scene, controller, ui.sim, ui.playing, all, onPlay = play)
        EditorTab.WALLPAPER -> WallpaperPanel(editor, project, ui.sim, all)
      }
    }
  }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
  var name by remember { mutableStateOf(current) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Name") },
    text = { OutlinedTextField(name, { name = it }, singleLine = true) },
    confirmButton = {
      TextButton(onClick = {
        onRename(name.ifBlank { "Untitled" })
        onDismiss()
      }) { Text("Save") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

private const val MIN_PREVIEW = 0.2f
private const val MAX_PREVIEW = 0.85f

@Composable
private fun PreviewButton(icon: ImageVector, label: String, onClick: () -> Unit) {
  Box(
    Modifier.padding(3.dp).size(38.dp).clip(RoundedCornerShape(50)).background(Color(0x88000000)).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon, label, tint = Color.White, modifier = Modifier.size(20.dp))
  }
}

/** A dark pill with an icon and a word, drawn over the preview. */
@Composable
private fun PreviewPill(icon: ImageVector, label: String, highlighted: Boolean = false, onClick: () -> Unit) {
  val fg = if (highlighted) MaterialTheme.colorScheme.onPrimary else Color.White
  Row(
    Modifier
      .heightIn(min = 40.dp)
      .clip(RoundedCornerShape(50))
      .background(if (highlighted) MaterialTheme.colorScheme.primary else Color(0xCC101318))
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(label, color = fg, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun PreviewControls(ui: EditorUi) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    IconButton(onClick = { ui.paused = !ui.paused }) {
      Icon(if (ui.paused) Icons.Default.PlayArrow else Icons.Default.Pause, if (ui.paused) "Play" else "Pause")
    }
    Text("Swipe", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
      value = ui.swipe, onValueChange = { ui.swipe = it }, colors = lwmSliderColors(),
      modifier = Modifier.weight(1f).semantics { contentDescription = "Swipe between home screen pages" },
    )
    FilterChip(
      selected = ui.tiltOn, onClick = { ui.tiltOn = !ui.tiltOn },
      label = { Text("Tilt") },
      leadingIcon = { Icon(Icons.Default.ScreenRotation, null, modifier = Modifier.size(18.dp)) },
    )
  }
}

private suspend fun applyWallpaper(context: Context, vm: MainViewModel, controller: PreviewController, project: Project) {
  val poster = controller.capture()
  val applied = vm.apply(poster)
  poster?.recycle()
  if (!applied) return
  setAsWallpaper(context, vm::say)
  val empty = project.scenes.sumOf { s -> s.layers.count { it.type == LayerType.MEDIA && it.assetId == null } }
  if (empty > 0) vm.say("$empty media slot${if (empty == 1) " is" else "s are"} still empty")
}

/** Opens the system screen to set our live wallpaper, unless it is already the current one. */
private fun setAsWallpaper(context: Context, say: (String) -> Unit) {
  val ours = ComponentName(context, LiveWallpaperService::class.java)
  val current = WallpaperManager.getInstance(context).wallpaperInfo?.component
  if (current == ours) {
    say("Wallpaper updated")
    return
  }
  val change = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ours)
  val chooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
  for (intent in listOf(change, chooser)) {
    try {
      context.startActivity(intent)
      return
    } catch (e: ActivityNotFoundException) {
      Log.w("LwmApp", "This phone has no screen for ${intent.action}", e)
    }
  }
  say("Open your phone's wallpaper settings and choose \"Live Wallpaper Maker\"")
}
