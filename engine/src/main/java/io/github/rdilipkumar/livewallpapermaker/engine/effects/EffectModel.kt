package io.github.rdilipkumar.livewallpapermaker.engine.effects

import android.content.res.AssetManager
import io.github.rdilipkumar.livewallpapermaker.engine.model.ProjectJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** A point on the picture in shares of its short side; y points down. */
@Serializable
data class Pt(val x: Float, val y: Float)

/** ALONG: streaks along the arrow. ROW: rise from the drawn line. SIDES: out of both its sides. BURST: all around its start. */
@Suppress("EnumEntryName")
@Serializable
enum class ArrowMode { along, row, sides, burst }

/** What every arrow can do, whatever its effect. [angle] in degrees: 0 = right, 90 = down. */
@Serializable
data class ArrowShape(
  val mode: ArrowMode = ArrowMode.along,
  val n: Float = 1f,
  val side: Float = 0.5f,
  val fan: Float = 0.2f,
  val fat: Float = 1f,
  val size: Float = 1f,
  val angle: Float = -90f,
  val vary: Float = 0.4f,
  val start: Float = 0f,
  val gain: Float = 1f,
  /** -1 darkens the picture like ink, 0 is the effect's own light, 1 glows. */
  val tone: Float = 0f,
  val behind: Int = 0,
  /** 1 = acts on the photo and on every effect drawn without this, as if they were one picture. */
  val over: Int = 0,
)

/** One drawn arrow. [colors] are core, middle and edge as #rrggbb. */
@Serializable
data class EffectArrow(
  val fx: String,
  val raw: List<Pt>,
  val dials: List<Float>,
  val colors: List<String>,
  val shape: ArrowShape,
  val seed: Float,
  /** Set when the effect was brushed on: it only runs inside this, and [raw] only says which way. */
  val area: BrushedArea? = null,
  val motion: Motion? = null,
)

/** A painted area. A new [id] is made whenever [strokes] change, so maps can be kept by id. */
@Serializable
data class BrushedArea(val id: String, val strokes: List<EraserStroke>)

/** Everything drawn on one photo, kept with the finished loop so it can be changed later. */
@Serializable
data class EffectScene(
  val sourceId: String,
  val arrows: List<EffectArrow>,
  /** The person's outline: drawn by hand, or a mask file from the cut-out tool. */
  val loop: List<Pt>? = null,
  val outlineFile: String? = null,
  val eraser: List<EraserStroke> = emptyList(),
  val outlineStrokes: List<EraserStroke>? = null,
  /** By effect id, or [Motion.EVERYTHING]. */
  val motion: Map<String, Motion> = emptyMap(),
)

@Serializable
data class DialInfo(
  val name: String,
  val min: Float,
  val max: Float,
  val value: Float,
  val step: Float? = null,
  val `in`: String = "Look",
  val labels: List<String>? = null,
  /** 1 = shown in simple mode. */
  val main: Int = 0,
)

@Serializable
data class StyleInfo(val name: String, val dials: List<Float>, val colors: List<String>)

/** One effect as described in effects.json, which is written together with its shaders. */
@Serializable
data class EffectInfo(
  val id: String,
  val name: String,
  val kind: String = "path",
  val moves: Int = 0,
  val nofat: Int = 0,
  val reach: Float = 1.2f,
  val radius: Float = 0.55f,
  val dials: List<DialInfo> = emptyList(),
  val colors: List<String> = WHITE,
  val palettes: List<List<String>> = emptyList(),
  val styles: List<StyleInfo> = emptyList(),
  val shape: ArrowShape = ArrowShape(),
  /** How it fills a brushed area: lanes, cover, top, middle, or the area becomes the outline. */
  val lay: String = "lanes",
  val fill: Float = 8f,
  val dir: Float = -90f,
  val needs: String? = null,
  /** How it is usually put down: path or brush. */
  val way: String = "path",
  /** 1 = its events are counted per loop, however long that is. */
  val perLoop: Int = 0,
  val bends: Boolean = false,
  val paints: Boolean = false,
) {
  /** All arrows of a field effect act as one moving surface. */
  val isField: Boolean get() = kind == "field"

  /** Aura and Float work on a person or object, not on the arrow alone. */
  val usesOutline: Boolean get() = lay == "outline"

  fun newArrow(raw: List<Pt>, seed: Float) = EffectArrow(id, raw, dials.map { it.value }, colors, shape, seed)

  companion object {
    val WHITE = listOf("#ffffff", "#ffffff", "#ffffff")
  }
}

object EffectLibrary {
  const val DIR = "effects"

  fun load(assets: AssetManager): List<EffectInfo> = parse(assets.open("$DIR/effects.json").bufferedReader().use { it.readText() })

  internal fun parse(json: String): List<EffectInfo> = ProjectJson.json.decodeFromString(ListSerializer(EffectInfo.serializer()), json)
}
