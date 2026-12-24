package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.opengl.EGL14
import android.opengl.EGLSurface
import io.github.rdilipkumar.livewallpapermaker.engine.gl.EglCore

/** Everything that lives and dies with one OpenGL context. Drawing thread only. */
internal class Graphics(makeSources: () -> SourceStore) {
  private val egl = EglCore()
  private val pbuffer: EGLSurface
  private var window: EGLSurface? = null
  val painter: Painter
  val sources: SourceStore
  val drawer: SceneDrawer
  val composer: FrameComposer

  init {
    try {
      pbuffer = egl.createPbuffer(1, 1)
      egl.makeCurrent(pbuffer)
      painter = Painter()
    } catch (e: Throwable) {
      egl.release()
      throw e
    }
    sources = makeSources()
    drawer = SceneDrawer(painter, sources)
    composer = FrameComposer(painter, drawer)
  }

  val hasWindow: Boolean get() = window != null

  /** Makes this context the current one, on the screen if there is one. False if Android refuses. */
  fun enter(): Boolean = egl.makeCurrent(window ?: pbuffer)

  /** [surface] is a Surface or SurfaceTexture. */
  fun attach(surface: Any) {
    detach()
    window = egl.createWindowSurface(surface)
    check(enter()) { "eglMakeCurrent failed: ${eglError()}" }
  }

  fun detach() {
    val w = window ?: return
    window = null
    egl.makeCurrent(pbuffer)
    egl.releaseSurface(w)
  }

  /** [notBeforeNanos] holds the picture back until that moment, so pictures drawn a little early or late still show evenly. */
  fun show(notBeforeNanos: Long?) {
    val w = window ?: return
    if (notBeforeNanos != null) egl.setPresentationTime(w, notBeforeNanos)
    check(egl.swap(w)) { "eglSwapBuffers failed: ${eglError()}" }
  }

  private fun eglError() = "0x" + Integer.toHexString(EGL14.eglGetError())

  fun release() {
    detach()
    egl.makeCurrent(pbuffer)
    sources.releaseAll()
    composer.release()
    drawer.release()
    painter.release()
    egl.releaseSurface(pbuffer)
    egl.release()
  }
}
