package io.github.rdilipkumar.livewallpapermaker.engine.model

import kotlin.math.max
import kotlin.math.min

/** Dragging a crop frame. All values are fractions of the picture, so this works for photos and videos alike. */
object CropFrame {
  enum class Handle(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {
    TOP_LEFT(left = true, top = true),
    TOP_RIGHT(right = true, top = true),
    BOTTOM_LEFT(left = true, bottom = true),
    BOTTOM_RIGHT(right = true, bottom = true),
    LEFT(left = true),
    RIGHT(right = true),
    TOP(top = true),
    BOTTOM(bottom = true),
    MOVE;

    val isCorner: Boolean get() = (left || right) && (top || bottom)
  }

  private const val MIN = 0.05f

  /**
   * [start] with [handle] dragged by ([dx], [dy]). With [shape] (frame width / height, both as fractions) corners
   * keep that shape and stay inside the picture.
   */
  fun drag(start: Crop, handle: Handle, dx: Float, dy: Float, shape: Float? = null): Crop {
    // Rounding can leave a side a hair outside the picture.
    var l = start.left.coerceIn(0f, 1f - MIN)
    var t = start.top.coerceIn(0f, 1f - MIN)
    var r = start.right.coerceIn(l + MIN, 1f)
    var b = start.bottom.coerceIn(t + MIN, 1f)
    if (handle == Handle.MOVE) {
      val mx = dx.coerceIn(-l, 1f - r)
      val my = dy.coerceIn(-t, 1f - b)
      return Crop(l + mx, t + my, r + mx, b + my)
    }
    if (handle.left) l = (l + dx).coerceIn(0f, max(0f, r - MIN))
    if (handle.right) r = (r + dx).coerceIn(min(1f, l + MIN), 1f)
    if (handle.top) t = (t + dy).coerceIn(0f, max(0f, b - MIN))
    if (handle.bottom) b = (b + dy).coerceIn(min(1f, t + MIN), 1f)
    if (shape == null || !handle.isCorner) return Crop(l, t, r, b)
    // Height follows width, and both shrink when the picture's edge is in the way.
    val room = if (handle.top) start.bottom else 1f - start.top
    val height = ((r - l) / shape).coerceAtMost(room)
    val width = height * shape
    if (handle.left) l = r - width else r = l + width
    if (handle.top) t = start.bottom - height else b = start.top + height
    return Crop(l, t, r, b)
  }

  /** The biggest frame of this [shape] in the middle of the picture. */
  fun centred(shape: Float): Crop {
    val w = if (shape > 1f) 1f else shape
    val h = if (shape > 1f) 1f / shape else 1f
    return Crop((1f - w) / 2f, (1f - h) / 2f, (1f + w) / 2f, (1f + h) / 2f)
  }
}
