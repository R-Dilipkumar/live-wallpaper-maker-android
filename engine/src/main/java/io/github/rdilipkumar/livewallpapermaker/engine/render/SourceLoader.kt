package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.os.Handler
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/** Runs slow loading (decoding pictures, starting video decoders) and hands the result to the drawing thread. */
internal interface SourceLoader {
  fun <T> load(work: () -> T, done: (Result<T>) -> Unit)
  fun close() = Unit
}

/** Loads on the calling thread. For exports, which already run in the background and need every frame complete. */
internal object InlineLoader : SourceLoader {
  override fun <T> load(work: () -> T, done: (Result<T>) -> Unit) = done(runCatching(work))
}

/** Loads one thing at a time on its own thread. [deliver] wraps each hand-over on the drawing thread. */
internal class BackgroundLoader(private val glHandler: Handler, private val deliver: (() -> Unit) -> Unit) : SourceLoader {
  private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "lwm-load") }

  override fun <T> load(work: () -> T, done: (Result<T>) -> Unit) {
    try {
      worker.execute {
        val result = runCatching(work)
        glHandler.post { deliver { done(result) } }
      }
    } catch (e: RejectedExecutionException) {
      done(Result.failure(e))
    }
  }

  override fun close() {
    worker.shutdown()
  }
}
