package io.github.rdilipkumar.livewallpapermaker.ui.editor

import io.github.rdilipkumar.livewallpapermaker.data.Ids
import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.PlaybackSettings
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import io.github.rdilipkumar.livewallpapermaker.engine.model.SceneSwitching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The project being edited: every change to it, undo and redo, and what is selected.
 * [onChanged] runs after each change (it saves), [now] is a clock in milliseconds.
 */
class ProjectEditor(
  private val say: (String) -> Unit,
  private val now: () -> Long,
  private val onChanged: (Project) -> Unit,
) {
  private val _project = MutableStateFlow<Project?>(null)
  val project: StateFlow<Project?> = _project
  val selectedSceneId = MutableStateFlow<String?>(null)
  val selectedLayerId = MutableStateFlow<String?>(null)
  private val _canUndo = MutableStateFlow(false)
  val canUndo: StateFlow<Boolean> = _canUndo
  private val _canRedo = MutableStateFlow(false)
  val canRedo: StateFlow<Boolean> = _canRedo

  private val undoStack = ArrayDeque<Project>()
  private val redoStack = ArrayDeque<Project>()
  private var lastEditKey: String? = null
  private var lastEditAt = 0L

  fun open(p: Project) {
    forgetHistory()
    _project.value = p
    selectedSceneId.value = p.scenes.firstOrNull()?.id
    selectedLayerId.value = p.scenes.firstOrNull()?.layers?.lastOrNull()?.id
  }

  fun close() {
    forgetHistory()
    _project.value = null
  }

  private fun forgetHistory() {
    undoStack.clear()
    redoStack.clear()
    lastEditKey = null
    updateUndoFlags()
  }

  val currentScene: Scene?
    get() {
      val p = _project.value ?: return null
      return p.scenes.firstOrNull { it.id == selectedSceneId.value } ?: p.scenes.firstOrNull()
    }

  // ---------------- Changes and undo ----------------

  /**
   * Applies a change. Edits with the same [key] within a moment (a slider drag, a pinch) count as one undo step.
   */
  fun edit(key: String?, change: (Project) -> Project) {
    val p = _project.value ?: return
    val updated = change(p)
    if (updated == p) return
    val at = now()
    val merge = key != null && key == lastEditKey && at - lastEditAt < MERGE_MS
    if (!merge) {
      undoStack.addLast(p)
      if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
      redoStack.clear()
    }
    lastEditKey = key
    lastEditAt = at
    show(updated)
  }

  fun undo() = step(undoStack, redoStack)

  fun redo() = step(redoStack, undoStack)

  private fun step(from: ArrayDeque<Project>, to: ArrayDeque<Project>) {
    val p = _project.value ?: return
    val other = from.removeLastOrNull() ?: return
    to.addLast(p)
    lastEditKey = null
    show(other)
    fixSelection()
  }

  private fun show(p: Project) {
    _project.value = p
    updateUndoFlags()
    onChanged(p)
  }

  private fun fixSelection() {
    val p = _project.value ?: return
    if (p.scenes.none { it.id == selectedSceneId.value }) selectedSceneId.value = p.scenes.firstOrNull()?.id
    if (currentScene?.layers?.none { it.id == selectedLayerId.value } == true) selectedLayerId.value = null
  }

  private fun updateUndoFlags() {
    _canUndo.value = undoStack.isNotEmpty()
    _canRedo.value = redoStack.isNotEmpty()
  }

  // ---------------- Project, scenes and layers ----------------

  fun rename(name: String) = edit("rename") { it.copy(name = name.take(60)) }

  fun updateScene(sceneId: String, key: String?, f: (Scene) -> Scene) = edit(key?.let { "$sceneId/$it" }) { p ->
    p.copy(scenes = p.scenes.map { if (it.id == sceneId) f(it) else it })
  }

  fun updateLayer(layerId: String, key: String?, f: (Layer) -> Layer) = edit(key?.let { "$layerId/$it" }) { p ->
    p.copy(scenes = p.scenes.map { s -> s.copy(layers = s.layers.map { if (it.id == layerId) f(it) else it }) })
  }

  fun updateSwitching(key: String, f: (SceneSwitching) -> SceneSwitching) = edit("switch/$key") { it.copy(switching = f(it.switching)) }

  fun updateSettings(key: String, f: (PlaybackSettings) -> PlaybackSettings) = edit("settings/$key") { it.copy(settings = f(it.settings)) }

  /** Adds [layer] just above the layer [targetId] (in that layer's scene). */
  fun addLayerAbove(targetId: String, layer: Layer) {
    val scene = project.value?.scenes?.firstOrNull { s -> s.layers.any { it.id == targetId } } ?: return addLayer(layer)
    updateScene(scene.id, null) { s ->
      val i = s.layers.indexOfFirst { it.id == targetId }
      s.copy(layers = s.layers.toMutableList().apply { add(i + 1, layer) })
    }
    selectedLayerId.value = layer.id
  }

  fun addLayer(layer: Layer) = addLayers(listOf(layer))

  /** Adds [layers] on top of a scene together with the media they show, as one undo step. Selects [select]. */
  fun addLayers(
    layers: List<Layer>, assets: List<Asset> = emptyList(), sceneId: String? = currentScene?.id, select: Layer = layers.last(),
    alsoChange: (Project) -> Project = { it },
  ) {
    val before = project.value ?: return
    if (sceneId == null || before.scene(sceneId) == null) return
    edit(null) { p ->
      alsoChange(p.copy(assets = p.assets + assets, scenes = p.scenes.map { if (it.id == sceneId) it.copy(layers = it.layers + layers) else it }))
    }
    selectedLayerId.value = select.id
    fun videos(p: Project?) = p?.scene(sceneId)?.layers.orEmpty().count { p?.asset(it.assetId)?.kind == AssetKind.VIDEO }
    val now = videos(project.value)
    if (now > 2 && now > videos(before)) say("Tip: more than 2 videos in one scene can be too much for some phones")
  }

  fun deleteLayer(layerId: String) {
    val scene = currentScene ?: return
    updateScene(scene.id, null) { it.copy(layers = it.layers.filter { l -> l.id != layerId }) }
    if (selectedLayerId.value == layerId) selectedLayerId.value = currentScene?.layers?.lastOrNull()?.id
  }

  fun duplicateLayer(layerId: String) {
    val scene = currentScene ?: return
    val i = scene.layers.indexOfFirst { it.id == layerId }
    if (i < 0) return
    val copy = scene.layers[i].copy(id = Ids.new("l"), name = scene.layers[i].name + " copy")
    updateScene(scene.id, null) { s -> s.copy(layers = s.layers.toMutableList().apply { add(i + 1, copy) }) }
    selectedLayerId.value = copy.id
  }

  /** [up] = towards the front. */
  fun moveLayer(layerId: String, up: Boolean) {
    val scene = currentScene ?: return
    val i = scene.layers.indexOfFirst { it.id == layerId }
    val j = if (up) i + 1 else i - 1
    if (i < 0 || j !in scene.layers.indices) return
    updateScene(scene.id, null) { s -> s.copy(layers = s.layers.toMutableList().apply { add(j, removeAt(i)) }) }
  }

  fun addScene(copyOf: Scene? = null) {
    val p = project.value ?: return
    val scene = copyOf?.copy(
      id = Ids.new("s"),
      name = copyOf.name + " copy",
      layers = copyOf.layers.map { it.copy(id = Ids.new("l")) },
    ) ?: Scene(id = Ids.new("s"), name = "Scene ${p.scenes.size + 1}")
    edit(null) { it.copy(scenes = it.scenes + scene) }
    selectedSceneId.value = scene.id
    selectedLayerId.value = scene.layers.lastOrNull()?.id
  }

  fun deleteScene(sceneId: String) {
    val p = project.value ?: return
    if (p.scenes.size <= 1) {
      say("A wallpaper needs at least one scene")
      return
    }
    edit(null) { it.copy(scenes = it.scenes.filter { s -> s.id != sceneId }) }
    if (selectedSceneId.value == sceneId) selectedSceneId.value = project.value?.scenes?.firstOrNull()?.id
    fixSelection()
  }

  fun moveScene(sceneId: String, forward: Boolean) = edit(null) { p ->
    val i = p.scenes.indexOfFirst { it.id == sceneId }
    val j = if (forward) i + 1 else i - 1
    if (i < 0 || j !in p.scenes.indices) p else p.copy(scenes = p.scenes.toMutableList().apply { add(j, removeAt(i)) })
  }

  private companion object {
    const val MERGE_MS = 900L
    const val MAX_UNDO = 80
  }
}
