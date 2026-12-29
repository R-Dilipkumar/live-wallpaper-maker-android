package io.github.rdilipkumar.livewallpapermaker.engine.model

import io.github.rdilipkumar.livewallpapermaker.engine.effects.EffectScene
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A wallpaper project: one or more scenes made of layers. Saved as project.json.
 * Everything has a default so older files keep loading after new fields are added.
 */
@Serializable
data class Project(
  val id: String,
  val name: String = "Untitled",
  val formatVersion: Int = CURRENT_FORMAT,
  val assets: List<Asset> = emptyList(),
  val scenes: List<Scene> = listOf(Scene(id = "scene-1")),
  val switching: SceneSwitching = SceneSwitching(),
  val settings: PlaybackSettings = PlaybackSettings(),
  val createdAt: Long = 0,
  val updatedAt: Long = 0,
) {
  fun asset(id: String?): Asset? = if (id == null) null else assets.firstOrNull { it.id == id }
  fun scene(id: String): Scene? = scenes.firstOrNull { it.id == id }

  companion object {
    /** Raise it whenever an older app would misread or lose something, and add the step to [ProjectFormat]. */
    const val CURRENT_FORMAT = 3
  }
}

/** A prepared media file in the shared asset folder (videos are already loop-ready MP4s). */
@Serializable
data class Asset(
  val id: String,
  val kind: AssetKind,
  val file: String,
  val width: Int,
  val height: Int,
  val durationMs: Long = 0,
  val hasAlpha: Boolean = false,
  val label: String = "",
  /** How the video was prepared, so it can be prepared again with other settings. */
  val prep: VideoPrep? = null,
  /** For STICKER assets: how the frames are laid out in the sheet image. */
  val sticker: StickerInfo? = null,
  /** For IMAGE assets made in the photo editor: how to rebuild it, so it can be edited again. */
  val edit: PhotoEdit? = null,
  /** For VIDEO assets made by drawing effects on a photo: what was drawn, so it can be changed again. */
  val effects: EffectScene? = null,
) {
  /** The untouched photo this was made from; it stays with the project. */
  val sourceAssetId: String? get() = edit?.sourceId ?: effects?.sourceId

  /** Files next to the media itself, needed only to edit it again. */
  val editFiles: List<String> get() = edit?.files.orEmpty() + listOfNotNull(effects?.outlineFile)
}

/**
 * A photo-editor result is [sourceId] (the untouched photo) with these changes, in this order:
 * pixel changes ([pixelsFile], e.g. filled-in areas), then transparency ([maskFile], white = visible),
 * then turning ([rotation], [flipH]) and cropping (fractions of the turned picture).
 * Files live next to the assets; a null file means "no change".
 */
@Serializable
data class PhotoEdit(
  val sourceId: String,
  val pixelsFile: String? = null,
  val maskFile: String? = null,
  val rotation: Int = 0,
  val flipH: Boolean = false,
  val cropLeft: Float = 0f,
  val cropTop: Float = 0f,
  val cropRight: Float = 1f,
  val cropBottom: Float = 1f,
) {
  val files: List<String> get() = listOfNotNull(pixelsFile, maskFile)
}

/** VIDEO = loop-ready MP4, IMAGE = photo/PNG, STICKER = transparent animation sheet (PNG), FONT = TTF/OTF for text. */
@Serializable
enum class AssetKind { VIDEO, IMAGE, STICKER, FONT }

/** An animated sticker stored as one PNG sheet: frames left to right, top to bottom, with [pad] px between cells. */
@Serializable
data class StickerInfo(
  val cols: Int,
  val rows: Int,
  val frameW: Int,
  val frameH: Int,
  val delays: List<Int>,
  val pad: Int = 2,
) {
  val totalMs: Int get() = delays.sum().coerceAtLeast(1)
}

@Serializable
data class VideoPrep(
  val sourceFile: String? = null,
  val trimStartMs: Long = 0,
  val trimEndMs: Long = 0,
  val loop: LoopStyle = LoopStyle.CROSSFADE,
  val loopWindowMs: Int = 500,
  val fromGif: Boolean = false,
  /** Blended in-between frames. Kept under its old name in project files. */
  @SerialName("smoothGif") val smooth: Boolean = false,
)

/** How the end of a clip joins its start. Baked into the MP4 when it is prepared. */
@Serializable
enum class LoopStyle { NONE, CROSSFADE, ZOOM_DISSOLVE, FADE_BLACK, PING_PONG }

@Serializable
data class Scene(
  val id: String,
  val name: String = "Scene",
  val background: Int = 0xFF000000.toInt(),
  val layers: List<Layer> = emptyList(),
  /** Transition used when this scene comes on screen. */
  val transitionIn: Transition = Transition(),
  /** Only show this scene during these hours (null = any time). */
  val timeWindow: TimeWindow? = null,
  val onlyWhileCharging: Boolean = false,
  /** Plays once after unlocking, then the wallpaper goes back to the normal scenes. */
  val isIntro: Boolean = false,
  /** How long an intro plays; 0 = one loop of its longest video (or 3 s). */
  val introDurationSec: Float = 0f,
  /** Lock screen only, home screen only, or both. */
  val showOn: ScreenFilter = ScreenFilter.ANY,
  /** Only show when the battery is at or below this percentage (0 = no rule). */
  val batteryBelow: Int = 0,
)

@Serializable
enum class ScreenFilter { ANY, LOCK_SCREEN, HOME_SCREEN }

/** Minutes after midnight; wraps past midnight when end < start (e.g. 18:00–06:00). */
@Serializable
data class TimeWindow(val startMinute: Int = 6 * 60, val endMinute: Int = 18 * 60)

@Serializable
enum class LayerType { MEDIA, GRADIENT, PARTICLES, TEXT }

@Serializable
data class Layer(
  val id: String,
  val name: String = "Layer",
  val type: LayerType = LayerType.MEDIA,
  /** For MEDIA layers. Null means an empty "pick media" slot (templates use these). */
  val assetId: String? = null,
  val visible: Boolean = true,
  val fit: Fit = Fit.COVER,
  /** Cuts the edges off before [fit] places it. */
  val crop: Crop = Crop(),
  val transform: Transform = Transform(),
  val blend: BlendMode = BlendMode.NORMAL,
  val effects: Effects = Effects(),
  val motion: Motion = Motion(),
  val playbackSpeed: Float = 1f,
  val gradient: GradientSpec? = null,
  val particles: ParticleSpec? = null,
  val text: TextSpec? = null,
  /** Cuts the layer to a shape or fades its edges. */
  val mask: MaskShape = MaskShape.NONE,
  /** How soft the mask edge is, 0..1. */
  val maskFeather: Float = 0.15f,
  /** What a full-screen picture does when parallax moves it: zoom in to hide its edges, or keep its size. */
  val edges: EdgeMode = EdgeMode.ZOOM,
  /** Sandbox rules: "when the phone tilts / pages swipe / time passes, change this". */
  val reactions: List<Reaction> = emptyList(),
  /** Painted parts of a photo that move by themselves (at most [LiveArea.MAX] per layer). */
  val live: List<LiveArea> = emptyList(),
)

/**
 * How a painted part of a still picture moves.
 * FLOW: streams in one direction (aura, smoke, water, clouds). SWAY: swings around its top (chimes, leaves).
 * SHIMMER: wavers like heat haze. GLOW: pulses brighter. TWINKLE: its bright spots sparkle (stars).
 */
@Serializable
enum class LiveKind { FLOW, SWAY, SHIMMER, GLOW, TWINKLE }

/** A painted area of a photo layer that moves. [maskFile] is a mask in the asset folder, shaped like the picture. */
@Serializable
data class LiveArea(
  val kind: LiveKind = LiveKind.FLOW,
  val maskFile: String,
  /** Flow direction on screen, degrees: 0 = right, 90 = down, 180 = left, 270 = up. */
  val angleDeg: Float = 270f,
  /** 0.1..3 */
  val speed: Float = 1f,
  /** 0..1 */
  val amount: Float = 0.5f,
) {
  companion object {
    const val MAX = 4
  }
}

/** What a reaction listens to. Tilts are -1..1 (left/back .. right/forward), swipe 0..1 (first .. last page), time of day 0..24 h. */
@Serializable
enum class ReactInput { TILT_SIDE, TILT_FORWARD, SWIPE, TIME_OF_DAY }

/**
 * What a reaction changes. OPACITY, SIZE and SATURATION multiply; TURN (degrees), MOVE_X / MOVE_Y (share of the
 * screen), BLUR, BRIGHTNESS and HUE (degrees) add to the layer's own value.
 */
@Serializable
enum class ReactOutput { OPACITY, SIZE, TURN, MOVE_X, MOVE_Y, BLUR, BRIGHTNESS, HUE, SATURATION }

/** "As [input] goes from [inFrom] to [inTo], [output] goes from [outFrom] to [outTo]." Past either end it holds that end's value. */
@Serializable
data class Reaction(
  val input: ReactInput = ReactInput.TILT_SIDE,
  val output: ReactOutput = ReactOutput.OPACITY,
  val inFrom: Float = 0f,
  val inTo: Float = 1f,
  val outFrom: Float = 0f,
  val outTo: Float = 1f,
  val easing: Easing = Easing.EASE_IN_OUT,
)

/** ZOOM: grows the layer so moving never shows an edge. MIRROR: keeps the true size and mirrors the picture past its edges. */
@Serializable
enum class EdgeMode { ZOOM, MIRROR }

@Serializable
enum class MaskShape { NONE, CIRCLE, ROUNDED, HEART, STAR, SOFT_EDGES, FADE_TOP, FADE_BOTTOM }

@Serializable
enum class Fit { COVER, CONTAIN, STRETCH, BLUR_FILL }

/** x/y move the layer centre by a fraction of the screen width/height; rotation is clockwise degrees. */
@Serializable
data class Transform(
  val x: Float = 0f,
  val y: Float = 0f,
  val scale: Float = 1f,
  val rotation: Float = 0f,
  val opacity: Float = 1f,
  /** Width and height on their own, on top of [scale]: under 1 squeezes, over 1 stretches. */
  val stretchX: Float = 1f,
  val stretchY: Float = 1f,
)

/** The part of a video, GIF or picture that shows, as fractions of its width and height from the top left. */
@Serializable
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
  val width: Float get() = (right - left).coerceIn(0.01f, 1f)
  val height: Float get() = (bottom - top).coerceIn(0.01f, 1f)
  val isWhole: Boolean get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f
}

@Serializable
enum class BlendMode { NORMAL, ADD, SCREEN, MULTIPLY }

/** All neutral by default. Ranges are what the editor sliders use. */
@Serializable
data class Effects(
  val blur: Float = 0f, // 0..1
  val brightness: Float = 0f, // -1..1
  val contrast: Float = 1f, // 0..2
  val saturation: Float = 1f, // 0..2
  val hue: Float = 0f, // -180..180 degrees
  val temperature: Float = 0f, // -1 (cool, blue) .. 1 (warm, orange)
  val tintColor: Int = 0xFFFF9800.toInt(),
  val tintAmount: Float = 0f, // 0..1
  val vignette: Float = 0f, // 0..1
  val grain: Float = 0f, // 0..1
  val pixelate: Float = 0f, // 0..1
  val chromatic: Float = 0f, // 0..1
  val wave: Float = 0f, // 0..1
  val waveSpeed: Float = 1f, // 0..4
  /** A line or glow around the visible shape of see-through pictures (cut-outs, stickers, text). 0..1 */
  val outline: Float = 0f,
  /** 0 = crisp sticker border, 1 = soft glow. */
  val outlineSoftness: Float = 0f,
  val outlineColor: Int = 0xFFFFFFFF.toInt(),
  /** A soft shadow under the shape. 0..1 */
  val shadow: Float = 0f,
  val shadowColor: Int = 0xFF000000.toInt(),
  /** The shadow slides opposite to the tilt, as if a light hangs above the phone. */
  val shadowFollowsTilt: Boolean = true,
) {
  /** Grain is left out: it changes only on frames drawn for another reason, so it never keeps a still picture awake. */
  val isTimeBased: Boolean get() = wave > 0f
}

@Serializable
data class Motion(
  /** How far the layer slides across all home-screen pages, as a fraction of screen width. */
  val swipeDepth: Float = 0f,
  /** How far the layer moves at full phone tilt, as a fraction of the screen. Negative = opposite way. */
  val tiltDepth: Float = 0f,
  val preset: MotionPreset = MotionPreset.NONE,
  val presetAmount: Float = 0.5f, // 0..1
  val presetPeriodSec: Float = 8f,
  /** Turns the other way round (SPIN only). */
  val presetReverse: Boolean = false,
  val keyframes: List<KeyframeTrack> = emptyList(),
) {
  /** Whether anything still moves [timeSec] into the scene ("play once" tracks end at their last key). */
  fun isMovingAt(timeSec: Float): Boolean =
    preset != MotionPreset.NONE ||
      keyframes.any { t -> t.keys.size > 1 && (t.loop != LoopMode.ONCE || timeSec < t.keys.maxOf { it.timeSec }) }
}

@Serializable
enum class MotionPreset { NONE, KEN_BURNS, FLOAT, PULSE, SWAY, SPIN, BREATHE, DRIFT }

@Serializable
data class KeyframeTrack(
  val property: AnimProperty,
  val keys: List<Keyframe> = emptyList(),
  val loop: LoopMode = LoopMode.LOOP,
  val easing: Easing = Easing.EASE_IN_OUT,
)

@Serializable
data class Keyframe(val timeSec: Float, val value: Float)

/** X/Y add a screen fraction, SCALE and OPACITY multiply, ROTATION adds degrees. */
@Serializable
enum class AnimProperty { X, Y, SCALE, ROTATION, OPACITY }

@Serializable
enum class LoopMode { LOOP, PING_PONG, ONCE }

@Serializable
enum class Easing { LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT }

@Serializable
data class GradientSpec(
  val colors: List<Int> = listOf(0xFF1A2980.toInt(), 0xFF26D0CE.toInt()),
  val angleDeg: Float = 90f,
  val radial: Boolean = false,
  /** 0 = still; otherwise how fast the colours flow (cycles per minute). */
  val flowSpeed: Float = 0f,
)

@Serializable
enum class ParticleKind { SNOW, RAIN, BOKEH, STARS, FIREFLIES, BUBBLES, SHOOTING_STARS, EMBERS, PETALS }

@Serializable
data class ParticleSpec(
  val kind: ParticleKind = ParticleKind.SNOW,
  val count: Int = 160,
  val size: Float = 1f, // 0.25..3
  val speed: Float = 1f, // 0..3
  val wind: Float = 0f, // -1..1
  val color: Int = 0xFFFFFFFF.toInt(),
  val opacity: Float = 0.9f,
  /** Tilting the phone pushes the particles the way gravity would. */
  val followTilt: Boolean = false,
)

@Serializable
enum class TextFont { SANS, SERIF, MONO, CONDENSED, LIGHT }

/**
 * Tokens: {time} {date} {day} {month} {year} {hour} {minute} {battery} {quote} {countdown:YYYY-MM-DD}.
 */
@Serializable
data class TextSpec(
  val text: String = "{time}",
  /** Text height as a fraction of screen height. */
  val size: Float = 0.08f,
  val color: Int = 0xFFFFFFFF.toInt(),
  val font: TextFont = TextFont.LIGHT,
  val bold: Boolean = false,
  val shadow: Boolean = true,
  /** Outline thickness as a fraction of the text size (0 = none). */
  val outline: Float = 0f,
  val outlineColor: Int = 0xFF000000.toInt(),
  /** A FONT asset the user added; overrides [font]. */
  val fontAsset: String? = null,
)

@Serializable
enum class TransitionType {
  CUT, CROSSFADE, FADE_COLOR, SLIDE, PUSH, ZOOM_IN, ZOOM_OUT, FLIP_3D, CUBE, CIRCLE, WIPE, DISSOLVE, BLUR,
}

@Serializable
enum class Direction { LEFT, RIGHT, UP, DOWN }

@Serializable
data class Transition(
  val type: TransitionType = TransitionType.CROSSFADE,
  val durationMs: Int = 1200,
  val direction: Direction = Direction.LEFT,
  val color: Int = 0xFF000000.toInt(),
)

/** When the wallpaper moves to the next scene. Scenes with time windows / charging rules are picked automatically. */
@Serializable
data class SceneSwitching(
  val timerSec: Int = 0,
  val onUnlock: Boolean = false,
  val onDoubleTap: Boolean = false,
  val shuffle: Boolean = false,
  /** Tilt the phone to move through the scenes (replaces the other switching while it's on). */
  val byTilt: TiltSwitch? = null,
)

/**
 * Tilt to change the wallpaper, like a hologram card. One way: upright shows the first scene and the further you
 * tilt (either way) the later the scene. Both ways: full left is the first scene, full right the last.
 */
@Serializable
data class TiltSwitch(
  val bothWays: Boolean = false,
  /** How far to tilt to reach the last scene, in degrees. */
  val angleDeg: Float = 30f,
  /** 0 = switch at once, 1 = blend smoothly all the way between scenes. */
  val softness: Float = 0.35f,
  /** How one scene turns into the next while tilting (crossfade, wipe, dissolve, slide, ...). */
  val look: TransitionType = TransitionType.CROSSFADE,
  /** Tilt forward / back instead of sideways. */
  val forward: Boolean = false,
)

@Serializable
enum class BatteryBehavior { KEEP, REDUCE, PAUSE }

@Serializable
data class PlaybackSettings(
  val fpsCap: Int = 30,
  val batterySaver: BatteryBehavior = BatteryBehavior.REDUCE,
  /** Zoom the wallpaper in a little while the notification shade is pulled down. */
  val zoomOnShade: Boolean = true,
  /** 0 = off; otherwise how strongly colours follow the time of day (warm mornings, golden evenings, blue nights). */
  val dayCycle: Float = 0f,
  /** What happens when you tap an empty spot on the home screen. */
  val touch: TouchEffect = TouchEffect(),
  /** Battery against smoothness for the running wallpaper. */
  val energy: Energy = Energy.BALANCED,
)

/**
 * SAVER: at most 30 fps (40 while you tilt or swipe), tilt read less often, pictures loaded at screen size, and animations rest when the
 * phone has been still for a while (any tilt, touch, swipe or unlock wakes them). BALANCED: the fps setting, 60 fps
 * while you tilt or swipe. SMOOTH: 60 fps for everything.
 */
@Serializable
enum class Energy { SAVER, BALANCED, SMOOTH }

@Serializable
enum class TouchKind { NONE, RIPPLE, SPARKLES, GLOW }

@Serializable
data class TouchEffect(
  val kind: TouchKind = TouchKind.NONE,
  val color: Int = 0xFFFFFFFF.toInt(),
  /** 0.5..2 */
  val size: Float = 1f,
)
