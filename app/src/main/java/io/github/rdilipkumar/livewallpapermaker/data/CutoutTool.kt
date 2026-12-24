package io.github.rdilipkumar.livewallpapermaker.data

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Google's on-phone subject cut-out (ML Kit). Its model comes from Google Play services on first use. */
object CutoutTool {

  /** Makes sure the cut-out model is on the phone, downloading it if needed. */
  suspend fun ensure(context: Context, segmenter: OptionalModuleApi, onStatus: (String, Float) -> Unit) {
    val client = ModuleInstall.getClient(context)
    val available = try {
      client.areModulesAvailable(segmenter).await().areModulesAvailable()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      throw CutoutUnavailable("This phone doesn't have Google Play services, which the cut-out tool needs", e)
    }
    if (available) return
    try {
      waitForInstall(client, segmenter, onStatus)
    } catch (e: TimeoutCancellationException) {
      throw CutoutUnavailable("The cut-out tool took too long to download", e)
    }
  }

  /** Runs the tool itself; its own failures become [CutoutUnavailable], so they aren't mixed up with ours. */
  suspend fun <T> run(block: suspend () -> T): T = try {
    block()
  } catch (e: MlKitException) {
    throw CutoutUnavailable("The cut-out tool failed on this photo", e)
  } catch (e: ApiException) {
    throw CutoutUnavailable("The cut-out tool failed on this photo", e)
  }

  private suspend fun waitForInstall(client: ModuleInstallClient, segmenter: OptionalModuleApi, onStatus: (String, Float) -> Unit) {
    withTimeout(120_000L) {
      suspendCancellableCoroutine { cont ->
        lateinit var listener: InstallStatusListener
        listener = InstallStatusListener { update ->
          val p = update.progressInfo
          if (p != null && p.totalBytesToDownload > 0) {
            onStatus("Downloading the cut-out tool", 0.02f + 0.3f * p.bytesDownloaded / p.totalBytesToDownload)
          }
          when (update.installState) {
            ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
              client.unregisterListener(listener)
              if (cont.isActive) cont.resume(Unit)
            }
            ModuleInstallStatusUpdate.InstallState.STATE_FAILED, ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
              client.unregisterListener(listener)
              if (cont.isActive) cont.resumeWithException(CutoutUnavailable("The cut-out tool couldn't be downloaded"))
            }
            else -> Unit
          }
        }
        val request = ModuleInstallRequest.newBuilder().addApi(segmenter).setListener(listener).build()
        client.installModules(request)
          .addOnSuccessListener { response ->
            if (response.areModulesAlreadyInstalled()) {
              client.unregisterListener(listener)
              if (cont.isActive) cont.resume(Unit)
            }
          }
          .addOnFailureListener { e ->
            client.unregisterListener(listener)
            if (cont.isActive) cont.resumeWithException(CutoutUnavailable("The cut-out tool couldn't be downloaded", e))
          }
        cont.invokeOnCancellation { client.unregisterListener(listener) }
      }
    }
  }

  /** One thing the cut-out tool found: its mask over the whole picture (0..255) and its box. */
  class Found(val mask: ByteArray, val left: Int, val top: Int, val right: Int, val bottom: Int)

  /**
   * Finds every separate subject (people, animals, objects) in [pixels] (w x h, ARGB).
   * Runs on a copy no bigger than [maxSide]; masks come back at full size.
   */
  suspend fun findSubjects(context: Context, pixels: IntArray, w: Int, h: Int, onStatus: (String, Float) -> Unit, maxSide: Int = 1280): List<Found> {
    val options = SubjectSegmenterOptions.Builder()
      .enableMultipleSubjects(SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build())
      .build()
    val segmenter = SubjectSegmentation.getClient(options)
    try {
      onStatus("Getting the cut-out tool", 0.05f)
      ensure(context, segmenter, onStatus)
      onStatus("Looking for people, animals and things", 0.4f)
      val s = min(1f, maxSide.toFloat() / max(w, h))
      val sw = max(1, (w * s).roundToInt())
      val sh = max(1, (h * s).roundToInt())
      val small = withContext(Dispatchers.Default) {
        val full = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        if (s < 1f) Bitmap.createScaledBitmap(full, sw, sh, true).also { full.recycle() } else full
      }
      val result = run { segmenter.process(InputImage.fromBitmap(small, 0)).await() }
      small.recycle()
      return withContext(Dispatchers.Default) {
        result.subjects.mapNotNull { subject ->
          val conf = subject.confidenceMask ?: return@mapNotNull null
          val bw = subject.width
          val bh = subject.height
          val values = FloatArray(bw * bh)
          conf.rewind()
          conf.get(values, 0, min(values.size, conf.remaining()))
          // Scale the subject's box back up to the full picture.
          val mask = ByteArray(w * h)
          val l = (subject.startX / s).toInt().coerceIn(0, w - 1)
          val t = (subject.startY / s).toInt().coerceIn(0, h - 1)
          val r = ((subject.startX + bw) / s).roundToInt().coerceIn(l + 1, w)
          val b = ((subject.startY + bh) / s).roundToInt().coerceIn(t + 1, h)
          for (y in t until b) {
            val sy = ((y + 0.5f) * s - subject.startY).toInt().coerceIn(0, bh - 1)
            for (x in l until r) {
              val sx = ((x + 0.5f) * s - subject.startX).toInt().coerceIn(0, bw - 1)
              val c = values[sy * bw + sx]
              // Same soft edge as the 3D photo: below 0.35 is out, above 0.65 is in.
              val a = ((c - 0.35f) / 0.3f).coerceIn(0f, 1f)
              mask[y * w + x] = (a * a * (3f - 2f * a) * 255f).roundToInt().toByte()
            }
          }
          Found(mask, l, t, r, b)
        }.sortedByDescending { (it.right - it.left) * (it.bottom - it.top) }
      }
    } finally {
      runCatching { segmenter.close() }
    }
  }
}

/** Waits for a Play services task without needing another library. */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
  addOnSuccessListener { if (cont.isActive) cont.resume(it) }
  addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
  addOnCanceledListener { cont.cancel() }
}
