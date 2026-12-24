package io.github.rdilipkumar.livewallpapermaker.engine

import android.app.KeyguardManager
import android.content.Context
import android.os.BatteryManager
import android.os.SystemClock
import io.github.rdilipkumar.livewallpapermaker.engine.model.Conditions
import java.util.TimeZone

/**
 * What the phone is doing, for scene rules. Asking Android costs a call to another process, so answers are
 * kept for [KEEP_MS]; [refresh] asks again at once when an event says something changed.
 */
internal class DeviceConditions(context: Context) {
  private val keyguard = context.getSystemService(KeyguardManager::class.java)
  private val battery = context.getSystemService(BatteryManager::class.java)
  private var askedAt = Long.MIN_VALUE / 2
  private var charging = false
  private var locked = false
  private var batteryPercent = 100

  var screenMode = ScreenMode.BOTH

  /** The editor's "what if" values (null = real). */
  var simulatedLock: Boolean? = null
  var timeOverride: Int? = null
  var batteryOverride: Int? = null

  val minuteOfDay: Int
    get() = timeOverride ?: System.currentTimeMillis().let { now ->
      Math.floorMod(Math.floorDiv(now + TimeZone.getDefault().getOffset(now), 60_000L), 1440L).toInt()
    }

  fun refresh() {
    askedAt = SystemClock.uptimeMillis()
    charging = battery?.isCharging == true
    batteryPercent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 } ?: 100
    locked = keyguard?.isKeyguardLocked == true
  }

  fun current(): Conditions {
    if (SystemClock.uptimeMillis() - askedAt > KEEP_MS) refresh()
    val lockShowing = simulatedLock ?: when (screenMode) {
      ScreenMode.LOCK_ONLY -> true
      ScreenMode.HOME_ONLY -> false
      ScreenMode.BOTH -> locked
    }
    return Conditions(minuteOfDay, charging, lockShowing, batteryOverride ?: batteryPercent)
  }

  private companion object {
    const val KEEP_MS = 15_000L
  }
}
