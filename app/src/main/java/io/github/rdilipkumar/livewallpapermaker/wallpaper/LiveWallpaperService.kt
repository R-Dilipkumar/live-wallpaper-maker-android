package io.github.rdilipkumar.livewallpapermaker.wallpaper

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.FileObserver
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import androidx.core.content.ContextCompat
import io.github.rdilipkumar.livewallpapermaker.data.Templates
import io.github.rdilipkumar.livewallpapermaker.engine.RendererProblem
import io.github.rdilipkumar.livewallpapermaker.engine.ScreenMode
import io.github.rdilipkumar.livewallpapermaker.engine.TriggerEvent
import io.github.rdilipkumar.livewallpapermaker.engine.WallpaperRenderer
import io.github.rdilipkumar.livewallpapermaker.engine.model.ProjectJson
import io.github.rdilipkumar.livewallpapermaker.engine.model.SavedFile
import io.github.rdilipkumar.livewallpapermaker.engine.model.StorageLayout

/**
 * The live wallpaper. Runs in its own process (":wallpaper") and only plays what the editor
 * applied (files/active.json). It reloads by itself when that file is replaced.
 */
class LiveWallpaperService : WallpaperService() {

  override fun onCreateEngine(): Engine = LwmEngine()

  private companion object {
    const val TAG = "LwmService"
  }

  private inner class LwmEngine : Engine() {
    private val storage = StorageLayout(filesDir)
    private var renderer: WallpaperRenderer? = null
    private var observer: FileObserver? = null
    private val doubleTap = DoubleTap()
    private var surfaceSet = false

    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { pushPower() }

    private val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        val r = renderer ?: return
        when (intent.action) {
          Intent.ACTION_USER_PRESENT -> r.trigger(TriggerEvent.UNLOCK)
          Intent.ACTION_SCREEN_ON -> r.trigger(TriggerEvent.SCREEN_ON)
          Intent.ACTION_SCREEN_OFF -> r.trigger(TriggerEvent.SCREEN_OFF)
          Intent.ACTION_BATTERY_LOW, Intent.ACTION_BATTERY_OKAY -> r.trigger(TriggerEvent.POWER_CHANGED)
          Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> r.trigger(TriggerEvent.POWER_CHANGED)
          PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> pushPower()
        }
      }
    }

    override fun onCreate(surfaceHolder: SurfaceHolder) {
      super.onCreate(surfaceHolder)
      setTouchEventsEnabled(false)
      setOffsetNotificationsEnabled(true)
      renderer = WallpaperRenderer(
        this@LiveWallpaperService, storage,
        object : WallpaperRenderer.Callbacks {
          override fun onProblem(problem: RendererProblem) {
            Log.e(TAG, "The wallpaper won't look as designed: $problem")
          }
        },
      )
      loadActive()
      observer = object : FileObserver(storage.root, CLOSE_WRITE or MOVED_TO) {
        override fun onEvent(event: Int, path: String?) {
          if (path == StorageLayout.ACTIVE_NAME) loadActive()
        }
      }.also { it.startWatching() }
      val filter = IntentFilter().apply {
        addAction(Intent.ACTION_USER_PRESENT)
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_SCREEN_OFF)
        addAction(Intent.ACTION_BATTERY_LOW)
        addAction(Intent.ACTION_BATTERY_OKAY)
        addAction(Intent.ACTION_POWER_CONNECTED)
        addAction(Intent.ACTION_POWER_DISCONNECTED)
        addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
      }
      ContextCompat.registerReceiver(this@LiveWallpaperService, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
      runCatching { power.addThermalStatusListener(mainExecutor, thermalListener) }
      pushPower()
      pushScreenMode()
    }

    /** Android 14+ can give the lock screen and home screen separate wallpapers; tell the engine which one this is. */
    private fun pushScreenMode() {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
      val flags = runCatching { wallpaperFlags }.getOrDefault(-1)
      val mode = when (flags) {
        WallpaperManager.FLAG_LOCK -> ScreenMode.LOCK_ONLY
        WallpaperManager.FLAG_SYSTEM -> ScreenMode.HOME_ONLY
        else -> ScreenMode.BOTH
      }
      renderer?.setScreenMode(mode)
    }

    override fun onWallpaperFlagsChanged(which: Int) {
      super.onWallpaperFlagsChanged(which)
      pushScreenMode()
    }

    private fun loadActive() {
      val project = when (val saved = ProjectJson.readActive(storage.activeFile)) {
        is SavedFile.Ok -> saved.value.project
        is SavedFile.Unreadable -> {
          Log.e(TAG, "The applied wallpaper can't be read, showing the built-in one", saved.cause)
          Templates.fallbackWallpaper()
        }
        SavedFile.Missing -> Templates.fallbackWallpaper()
      }
      renderer?.setProject(project)
      notifyColorsChanged()
    }

    private fun pushPower() {
      renderer?.setPowerState(power.isPowerSaveMode, runCatching { power.currentThermalStatus }.getOrDefault(0))
    }

    override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
      super.onSurfaceChanged(holder, format, width, height)
      val r = renderer ?: return
      if (!surfaceSet) {
        r.setSurface(holder.surface, width, height)
        surfaceSet = true
      } else {
        r.setSize(width, height)
      }
    }

    override fun onSurfaceDestroyed(holder: SurfaceHolder) {
      renderer?.clearSurface()
      surfaceSet = false
      super.onSurfaceDestroyed(holder)
    }

    override fun onVisibilityChanged(visible: Boolean) {
      if (visible) pushPower()
      renderer?.setVisible(visible)
    }

    override fun onOffsetsChanged(
      xOffset: Float, yOffset: Float, xOffsetStep: Float, yOffsetStep: Float, xPixelOffset: Int, yPixelOffset: Int,
    ) {
      renderer?.setSwipe(xOffset)
    }

    override fun onCommand(action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean): Bundle? {
      if (action == WallpaperManager.COMMAND_TAP) {
        renderer?.touch(x.toFloat(), y.toFloat())
        if (doubleTap.isSecond(x.toFloat(), y.toFloat(), SystemClock.uptimeMillis())) renderer?.trigger(TriggerEvent.DOUBLE_TAP)
      }
      return null
    }

    override fun onComputeColors(): WallpaperColors? {
      val file = storage.activePoster
      if (!file.exists()) return null
      val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
      val bmp = BitmapFactory.decodeFile(file.path, opts)
      if (bmp == null) {
        Log.w(TAG, "The poster can't be read, so Android picks its own colours")
        return null
      }
      return WallpaperColors.fromBitmap(bmp).also { bmp.recycle() }
    }

    override fun onZoomChanged(zoom: Float) {
      renderer?.setShadeZoom(zoom)
    }

    override fun onDestroy() {
      runCatching { unregisterReceiver(receiver) }
      runCatching { power.removeThermalStatusListener(thermalListener) }
      observer?.stopWatching()
      renderer?.release()
      renderer = null
      super.onDestroy()
    }
  }
}
