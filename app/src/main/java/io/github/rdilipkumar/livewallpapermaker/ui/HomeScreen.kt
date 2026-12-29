package io.github.rdilipkumar.livewallpapermaker.ui

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brightness4
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rdilipkumar.livewallpapermaker.data.ProjectSummary
import io.github.rdilipkumar.livewallpapermaker.data.Template
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
  val projects by vm.projects.collectAsStateWithLifecycle()
  val activeId by vm.activeId.collectAsStateWithLifecycle()
  val snackbar = remember { SnackbarHostState() }
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var confirmDelete by remember { mutableStateOf<ProjectSummary?>(null) }

  ShowMessages(vm.messages, snackbar)

  val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) vm.importProject(uri)
  }

  val job by vm.jobs.status.collectAsStateWithLifecycle()
  val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.effects.open(uri) }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Live Wallpaper Maker", fontWeight = FontWeight.SemiBold) },
        actions = {
          IconButton(onClick = { importLauncher.launch(arrayOf(LWM_MIME, "application/zip", "application/octet-stream", "*/*")) }) {
            Icon(Icons.Default.FileOpen, contentDescription = "Import a shared wallpaper")
          }
        },
      )
    },
    snackbarHost = { SnackbarHost(snackbar) },
  ) { padding ->
    LazyVerticalGrid(
      columns = GridCells.Adaptive(150.dp),
      modifier = Modifier.fillMaxSize().padding(padding),
      contentPadding = PaddingValues(16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(span = { GridItemSpan(maxLineSpan) }) {
        DrawOnPhoto(busyWith = job?.label) { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
      }
      item(span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.padding(top = 16.dp)) {
          Heading("Or start with")
          LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(Templates.all, key = { it.id }) { t -> TemplateTile(t) { vm.createFromTemplate(t) } }
          }
        }
      }
      item(span = { GridItemSpan(maxLineSpan) }) { Heading("Your wallpapers", Modifier.padding(top = 16.dp)) }
      if (projects.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          Text("The ones you make show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      items(projects, key = { it.id }) { p ->
        ProjectCard(
          p,
          isActive = p.id == activeId,
          onOpen = { if (p.problem == null) vm.openProject(p.id) else vm.say("${p.problem}, so it can't be opened. Its photos and videos are kept until you delete it.") },
          onDuplicate = { vm.duplicate(p.id) },
          onDelete = { confirmDelete = p },
          onShare = {
            scope.launch {
              val file = vm.exportForShare(p.id) ?: return@launch
              val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
              val send = Intent(Intent.ACTION_SEND).apply {
                type = LWM_MIME
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
              }
              context.startActivity(Intent.createChooser(send, "Share wallpaper"))
            }
          },
        )
      }
    }
  }

  confirmDelete?.let { p ->
    AlertDialog(
      onDismissRequest = { confirmDelete = null },
      title = { Text("Delete \"${p.name}\"?") },
      text = { Text("This removes the project and any media only it uses. It can't be undone.") },
      confirmButton = {
        TextButton(onClick = {
          vm.delete(p.id)
          confirmDelete = null
        }) { Text("Delete") }
      },
      dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
    )
  }
}

/** Our own type, so Android offers this app for wallpaper files and not for every zip. */
private const val LWM_MIME = "application/x-lwm"

private fun templateIcon(id: String): ImageVector = when (id) {
  "blank" -> Icons.Default.Add
  "snow" -> Icons.Default.AcUnit
  "aurora" -> Icons.Default.AutoAwesome
  "rain" -> Icons.Default.WaterDrop
  "fireflies" -> Icons.Default.Flare
  "video" -> Icons.Default.Movie
  "depth" -> Icons.Default.Layers
  "tilt" -> Icons.Default.ScreenRotation
  "daynight" -> Icons.Default.Brightness4
  "slideshow" -> Icons.Default.ViewCarousel
  "intro" -> Icons.Default.LockOpen
  else -> Icons.Default.Wallpaper
}

private fun templateColors(id: String): List<Color> = when (id) {
  "snow" -> listOf(Color(0xFF0B1026), Color(0xFF3E4C8A))
  "aurora" -> listOf(Color(0xFF0B6E4F), Color(0xFF8338EC))
  "rain" -> listOf(Color(0xFF1F2A36), Color(0xFF5D6D7E))
  "fireflies" -> listOf(Color(0xFF03140F), Color(0xFF2E6B3F))
  "daynight" -> listOf(Color(0xFFFFB74D), Color(0xFF1A237E))
  "blank" -> listOf(Color(0xFF242833), Color(0xFF30343F))
  else -> listOf(Color(0xFF3A2C8C), Color(0xFF0B8F86))
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) =
  Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

private const val FRAMES = 40

/** The main way in: what the effects do, and one button. [busyWith] is the job that has to finish first. */
@Composable
private fun DrawOnPhoto(busyWith: String?, onChoose: () -> Unit) {
  val context = LocalContext.current
  var strips by remember { mutableStateOf(emptyList<ImageBitmap>()) }
  var frame by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) {
    strips = withContext(Dispatchers.IO) {
      SHOWN.map { context.assets.open("${EffectLibrary.DIR}/thumbs/$it.webp").use(BitmapFactory::decodeStream).asImageBitmap() }
    }
    while (ValueAnimator.areAnimatorsEnabled()) {
      delay(100)
      frame = (frame + 1) % FRAMES
    }
  }
  Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFF1B1C20), contentColor = Color.White) {
    Column(Modifier.fillMaxWidth().padding(20.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(SHOWN.size) { i ->
          Canvas(Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A0A0C))) {
            val strip = strips.getOrNull(i) ?: return@Canvas
            // The strips are square; the middle of each picture fills the taller tile.
            val w = (strip.height * size.width / size.height).toInt()
            drawImage(
              strip, IntOffset(frame * strip.height + (strip.height - w) / 2, 0), IntSize(w, strip.height),
              dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High,
            )
          }
        }
      }
      Text("Draw on a photo", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
      Text(
        "Make water flow, cloth wave or a sword burn.", Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodyMedium, color = Color(0xFFB4B6C0),
      )
      Button(
        onClick = onChoose, enabled = busyWith == null, modifier = Modifier.padding(top = 18.dp).fillMaxWidth().height(50.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = Color.White, contentColor = Color(0xFF111111), disabledContainerColor = Color(0xFF2A2C33), disabledContentColor = Color(0xFFB4B6C0),
        ),
      ) { Text(busyWith ?: "Choose a photo", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
  }
}

private val SHOWN = listOf("flow", "lightning", "flame", "wave", "petals")

@Composable
private fun TemplateTile(t: Template, onClick: () -> Unit) {
  Column(
    Modifier.width(80.dp).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = t.description, onClick = onClick).padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(templateColors(t.id))), contentAlignment = Alignment.Center) {
      Icon(templateIcon(t.id), contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
    Text(
      t.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 2, minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun ProjectCard(
  p: ProjectSummary,
  isActive: Boolean,
  onOpen: () -> Unit,
  onDuplicate: () -> Unit,
  onDelete: () -> Unit,
  onShare: () -> Unit,
) {
  var menu by remember { mutableStateOf(false) }
  val poster = rememberImageFile(p.poster, p.updatedAt)
  Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClickLabel = "Open ${p.name}", onClick = onOpen)) {
    Box(
      Modifier.fillMaxWidth().aspectRatio(0.56f).clip(RoundedCornerShape(20.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF242833), Color(0xFF30343F)))),
    ) {
      if (poster != null) {
        Image(poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
      } else {
        Icon(Icons.Default.Wallpaper, null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.align(Alignment.Center).size(40.dp))
      }
      if (isActive) Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { Badge("On now") }
    }
    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          p.problem ?: "${p.scenes} scene${if (p.scenes == 1) "" else "s"} · ${p.layers} layer${if (p.layers == 1) "" else "s"}",
          style = MaterialTheme.typography.bodySmall,
          color = if (p.problem == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
      }
      Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
          if (p.problem == null) {
            DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
            DropdownMenuItem(text = { Text("Share as file") }, onClick = { menu = false; onShare() })
          }
          DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
        }
      }
    }
  }
}
