package io.github.rdilipkumar.livewallpapermaker.ui

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** [label] is the full status line shown above the progress bar. */
data class ImportJob(val label: String, val progress: Float)

/** Runs one import or export at a time and shows its progress. Starting another cancels the one before. */
class JobRunner(private val scope: CoroutineScope, private val say: (String) -> Unit) {
  private val _status = MutableStateFlow<ImportJob?>(null)
  val status: StateFlow<ImportJob?> = _status
  private var running: Job? = null
  private var newest = 0

  /** A job's own line to the progress bar; ignored once another job has taken over. */
  inner class Progress internal constructor(private val id: Int) {
    fun show(label: String, fraction: Float) {
      if (id == newest) _status.value = ImportJob(label, fraction)
    }

    internal fun done() {
      if (id == newest) _status.value = null
    }
  }

  /** [failure] turns an error into what the user reads. */
  fun start(label: String, failure: (Throwable) -> String = { it.message ?: "Import failed" }, block: suspend (Progress) -> Unit) {
    running?.cancel()
    val progress = Progress(++newest)
    progress.show(label, 0f)
    running = scope.launch {
      try {
        block(progress)
      } catch (e: CancellationException) {
        say("Cancelled")
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "$label failed", e)
        say(failure(e))
      } catch (e: OutOfMemoryError) {
        Log.e(TAG, "$label ran out of memory", e)
        say("This is too big for the phone's memory. Try a smaller file")
      } finally {
        progress.done()
      }
    }
  }

  fun cancel() {
    running?.cancel()
  }

  private companion object {
    const val TAG = "LwmJobs"
  }
}
