package io.github.rdilipkumar.livewallpapermaker.engine.media

import android.media.MediaExtractor
import android.media.MediaFormat

/** Index of the first video track, or -1. */
internal fun MediaExtractor.videoTrack(): Int =
  (0 until trackCount).firstOrNull { getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true } ?: -1
