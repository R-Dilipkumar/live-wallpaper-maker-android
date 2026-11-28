package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Builds every shader program on this device's GPU. Run on real phones: emulators accept code that Mali rejects. */
@RunWith(AndroidJUnit4::class)
class ShaderLinkDeviceTest {

  @Test
  fun everyProgramBuildsOnThisGpu() {
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    assertTrue(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1))
    val attribs = intArrayOf(
      EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
      EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
      EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
      EGL14.EGL_NONE,
    )
    val configs = arrayOfNulls<EGLConfig>(1)
    val count = IntArray(1)
    assertTrue(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0)
    val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
    val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE), 0)
    assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
    try {
      // Media layer programs throw if refused; effect programs are listed in `unavailable`.
      val painter = Painter()
      try {
        assertEquals("effects this GPU refused (see logcat tag LwmPainter)", emptyList<String>(), painter.unavailable)
      } finally {
        painter.release()
      }
    } finally {
      EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
      EGL14.eglDestroySurface(display, surface)
      EGL14.eglDestroyContext(display, context)
      EGL14.eglTerminate(display)
    }
  }
}
