package io.github.rdilipkumar.livewallpapermaker.ui

import android.content.Context
import android.view.WindowManager

/** Width / height of the screen held upright. */
internal fun screenAspect(context: Context): Float {
  val b = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
  return minOf(b.width(), b.height()).toFloat() / maxOf(b.width(), b.height()).coerceAtLeast(1)
}
