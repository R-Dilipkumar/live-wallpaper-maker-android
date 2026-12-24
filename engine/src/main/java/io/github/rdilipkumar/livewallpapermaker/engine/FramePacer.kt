package io.github.rdilipkumar.livewallpapermaker.engine

import android.os.PowerManager
import io.github.rdilipkumar.livewallpapermaker.engine.model.BatteryBehavior
import io.github.rdilipkumar.livewallpapermaker.engine.model.Energy
import io.github.rdilipkumar.livewallpapermaker.engine.model.PlaybackSettings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** How many frames a second the wallpaper may draw right now. */
internal object FrameRate {
  /** Null = freeze. [interactive] = the phone is being tilted or pages are being swiped. */
  fun choose(settings: PlaybackSettings, batterySaverOn: Boolean, thermalStatus: Int, interactive: Boolean): Int? {
    val saver = settings.energy == Energy.SAVER
    var fps = when (settings.energy) {
      Energy.SAVER -> min(settings.fpsCap, 30)
      Energy.BALANCED -> settings.fpsCap
      Energy.SMOOTH -> 60
    }.coerceIn(10, 60)
    if (batterySaverOn) when (settings.batterySaver) {
      BatteryBehavior.KEEP -> Unit
      BatteryBehavior.REDUCE -> fps = min(fps, 15)
      BatteryBehavior.PAUSE -> return null
    }
    return when {
      thermalStatus >= PowerManager.THERMAL_STATUS_CRITICAL -> null
      thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> min(fps, 15)
      interactive && !batterySaverOn -> max(fps, if (saver) 40 else 60)
      else -> fps
    }
  }
}

/**
 * Decides which screen refreshes to draw on, and when to wake up for the next one, so the thread sleeps through
 * the refreshes in between. Time left over from a frame carries on to the next: 24 fps on a 60 Hz screen
 * averages 24, not 20.
 */
internal class FramePacer {
  private var plannedNanos = Long.MIN_VALUE / 2

  /** [intervalNanos] null = no steady rate (frozen): any change is drawn at the next refresh. */
  fun isDue(frameNanos: Long, intervalNanos: Long?): Boolean = frameNanos >= wakeAt(intervalNanos)

  /** The earliest moment worth waking up for. */
  fun wakeAt(intervalNanos: Long?): Long = if (intervalNanos == null) Long.MIN_VALUE else plannedNanos + intervalNanos - EARLY_NANOS

  fun drawn(frameNanos: Long, intervalNanos: Long?) {
    val planned = plannedNanos + (intervalNanos ?: 0L)
    val off = frameNanos - planned
    plannedNanos = when {
      intervalNanos == null || abs(off) >= intervalNanos -> frameNanos
      abs(off) < LOCK_NANOS -> planned + off / 8 // follow the screen's real rate, which is never exactly 60 or 120
      else -> planned
    }
  }

  /** When the picture drawn last should appear: a fixed time after it was planned, however long drawing took. */
  fun showAtNanos(): Long = plannedNanos + SHOW_AFTER_NANOS

  companion object {
    const val SECOND = 1_000_000_000L

    /** A refresh this much before the planned time still counts, because refreshes don't land exactly on it. */
    const val EARLY_NANOS = 4_000_000L
    private const val LOCK_NANOS = 2_000_000L

    /**
     * Two refreshes at 60 Hz (four at 120), minus a margin so the wanted refresh is never missed by a hair. With only
     * one, a picture that took a few milliseconds longer to draw came one refresh late.
     */
    private const val SHOW_AFTER_NANOS = 31_000_000L
  }
}
