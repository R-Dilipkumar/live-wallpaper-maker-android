package io.github.rdilipkumar.livewallpapermaker.ui.editor

import io.github.rdilipkumar.livewallpapermaker.engine.model.Asset
import io.github.rdilipkumar.livewallpapermaker.engine.model.AssetKind
import io.github.rdilipkumar.livewallpapermaker.engine.model.Layer
import io.github.rdilipkumar.livewallpapermaker.engine.model.Project
import io.github.rdilipkumar.livewallpapermaker.engine.model.Scene
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectEditorTest {
  private var now = 0L
  private val said = ArrayList<String>()
  private var saves = 0
  private val editor = ProjectEditor({ said += it }, { now }, { saves++ })
  private val start = Project("p", scenes = listOf(Scene("a", layers = listOf(Layer("1"), Layer("2"))), Scene("b")))

  init {
    editor.open(start)
  }

  private val project get() = editor.project.value!!

  @Test
  fun addingMediaIsOneUndoStep() {
    editor.addLayers(listOf(Layer("3", assetId = "x")), listOf(Asset("x", AssetKind.IMAGE, "x.jpg", 1, 1)))
    assertEquals("3", editor.selectedLayerId.value)
    editor.undo()
    assertEquals(start, project)
    assertFalse(editor.canUndo.value)
    editor.redo()
    assertEquals(listOf("x"), project.assets.map { it.id })
    assertEquals(listOf("1", "2", "3"), project.scenes[0].layers.map { it.id })
  }

  @Test
  fun aSliderDragIsOneStepUntilAPause() {
    fun drag(x: Float) = editor.updateLayer("1", "tx") { it.copy(transform = it.transform.copy(x = x)) }
    drag(0.1f); now += 100; drag(0.2f); now += 100; drag(0.3f)
    now += 2000
    drag(0.9f)
    editor.undo()
    assertEquals(0.3f, project.scenes[0].layers[0].transform.x)
    editor.undo()
    assertEquals(start, project)
  }

  @Test
  fun aNewChangeForgetsRedo() {
    editor.rename("one")
    editor.undo()
    assertTrue(editor.canRedo.value)
    editor.rename("two")
    assertFalse(editor.canRedo.value)
  }

  @Test
  fun changingNothingIsNotAStep() {
    editor.updateLayer("1", null) { it }
    assertFalse(editor.canUndo.value)
    assertEquals(0, saves)
  }

  @Test
  fun undoFixesASelectionThatNoLongerExists() {
    editor.addScene()
    val added = editor.selectedSceneId.value
    editor.undo()
    assertTrue(added != editor.selectedSceneId.value)
    assertEquals("a", editor.selectedSceneId.value)
  }

  @Test
  fun theLastSceneStays() {
    editor.deleteScene("b")
    editor.deleteScene("a")
    assertEquals(listOf("a"), project.scenes.map { it.id })
    assertEquals(1, said.size)
  }

  @Test
  fun warnsOnceWhenASceneGetsAThirdVideo() {
    fun add(id: String) = editor.addLayers(listOf(Layer(id, assetId = id)), listOf(Asset(id, AssetKind.VIDEO, "$id.mp4", 1, 1)))
    add("v1"); add("v2")
    assertTrue(said.isEmpty())
    add("v3")
    editor.addLayer(Layer("plain"))
    assertEquals(1, said.size)
  }

  @Test
  fun openingAnotherProjectForgetsTheHistory() {
    editor.rename("changed")
    editor.open(Project("q"))
    assertFalse(editor.canUndo.value)
    editor.undo()
    assertEquals("q", project.id)
  }
}
