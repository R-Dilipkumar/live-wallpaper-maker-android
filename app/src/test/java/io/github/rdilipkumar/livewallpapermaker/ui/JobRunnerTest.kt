package io.github.rdilipkumar.livewallpapermaker.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import java.io.IOException

class JobRunnerTest {
  private val said = ArrayList<String>()
  private val jobs = JobRunner(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) { said += it }

  /** The first import takes a moment to stop; it must not touch the second one's progress bar on its way out. */
  @Test
  fun anOldJobEndingLateLeavesTheNewStatusAlone() {
    val slowExit = CompletableDeferred<Unit>()
    jobs.start("first") { progress ->
      try {
        CompletableDeferred<Unit>().await()
      } finally {
        withContext(NonCancellable) { slowExit.await() }
        progress.show("first", 0.9f)
      }
    }
    val second = CompletableDeferred<Unit>()
    jobs.start("second") { progress ->
      progress.show("second", 0.5f)
      second.await()
    }
    slowExit.complete(Unit)
    assertEquals(ImportJob("second", 0.5f), jobs.status.value)
    second.complete(Unit)
    assertNull(jobs.status.value)
  }

  @Test
  fun failuresAreSaidNotSwallowed() {
    jobs.start("a") { throw IOException("disk full") }
    jobs.start("b", failure = { "Export failed: ${it.message}" }) { throw IOException("no space") }
    jobs.start("c") { throw OutOfMemoryError() }
    assertEquals(listOf("disk full", "Export failed: no space", "This is too big for the phone's memory. Try a smaller file"), said)
    assertNull(jobs.status.value)
  }

  @Test
  fun cancellingClearsTheBar() {
    jobs.start("a") { CompletableDeferred<Unit>().await() }
    jobs.cancel()
    assertNull(jobs.status.value)
    assertEquals(listOf("Cancelled"), said)
  }
}
