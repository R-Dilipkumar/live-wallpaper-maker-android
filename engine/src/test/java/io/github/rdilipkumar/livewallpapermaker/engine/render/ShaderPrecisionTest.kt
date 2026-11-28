package io.github.rdilipkumar.livewallpapermaker.engine.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Strict GPUs (Mali) refuse to link a program when a uniform declared in both shaders has a different
 * precision in each. The emulator accepts it, so this is checked here instead.
 */
class ShaderPrecisionTest {

  private data class Uniform(val type: String, val precision: String?)

  private fun strip(src: String) =
    src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("//[^\n]*"), "")

  private fun uniforms(source: String, vertex: Boolean): Map<String, Uniform> {
    val src = strip(source)
    // GLSL ES 3.00 defaults: vertex float/int highp; fragment int mediump, float has none.
    val defaults = if (vertex) mutableMapOf<String, String?>("float" to "highp", "int" to "highp")
    else mutableMapOf<String, String?>("float" to null, "int" to "mediump")
    Regex("""\bprecision\s+(highp|mediump|lowp)\s+(float|int)\s*;""").findAll(src).forEach {
      defaults[it.groupValues[2]] = it.groupValues[1]
    }
    val out = HashMap<String, Uniform>()
    Regex("""\buniform\s+(?:(highp|mediump|lowp)\s+)?(\w+)\s+(\w+)\s*(?:\[[^\]]*\])?\s*;""").findAll(src).forEach { m ->
      val (explicit, type, name) = m.destructured
      val base = when {
        type.startsWith("bool") || type.startsWith("bvec") -> null
        type.contains("sampler") -> "sampler"
        type.startsWith("int") || type.startsWith("ivec") || type.startsWith("uint") || type.startsWith("uvec") -> "int"
        else -> "float"
      }
      val precision = explicit.ifEmpty { null } ?: base?.let { defaults[it] }
      out[name] = Uniform(type, precision)
    }
    return out
  }

  /** Names of uniforms that both shaders declare but with a different type or precision. */
  private fun mismatches(vs: String, fs: String): List<String> {
    val a = uniforms(vs, vertex = true)
    val b = uniforms(fs, vertex = false)
    return a.keys.intersect(b.keys).filter { a[it] != b[it] }.map { "$it: vertex ${a[it]} vs fragment ${b[it]}" }
  }

  /** Every *_VS / *_FS source in [Shaders], plus both variants of the layer shader. */
  private fun allShaders(): Pair<Map<String, String>, Map<String, String>> {
    val fields = Shaders::class.java.declaredFields
      .filter { it.type == String::class.java && (it.name.endsWith("_VS") || it.name.endsWith("_FS")) }
      .associate { f -> f.isAccessible = true; f.name to f.get(null) as String }
    val vs = fields.filterKeys { it.endsWith("_VS") }
    val fs = fields.filterKeys { it.endsWith("_FS") } + mapOf("layerFs(2d)" to Shaders.layerFs(false), "layerFs(oes)" to Shaders.layerFs(true))
    return vs to fs
  }

  @Test
  fun sharedUniformsHaveTheSamePrecision() {
    val (vs, fs) = allShaders()
    assertTrue("found ${vs.keys}", vs.keys.containsAll(listOf("QUAD_VS", "BURST_VS", "PARTICLE_VS")))
    assertTrue("found ${fs.keys}", fs.size >= 9)
    // Every pairing, not only the ones the painter links today: one uniform name, one precision.
    val problems = vs.flatMap { (vn, v) -> fs.flatMap { (fn, f) -> mismatches(v, f).map { "$vn + $fn -> $it" } } }
    assertEquals(emptyList<String>(), problems)
  }

  @Test
  fun everyFragmentShaderSetsFloatPrecision() {
    val (_, fs) = allShaders()
    for ((name, src) in fs) {
      assertTrue("$name has no default float precision", Regex("""\bprecision\s+\w+\s+float\s*;""").containsMatchIn(strip(src)))
      assertTrue("$name must start with #version", src.startsWith("#version 300 es"))
    }
  }

  @Test
  fun checkerCatchesTheMaliLinkError() {
    // The exact pattern that stopped the wallpaper drawing on a Mali-G720.
    val vs = "#version 300 es\nuniform int uKind;\nuniform float uWind;\nvoid main() {}\n"
    val badFs = "#version 300 es\nprecision mediump float;\nuniform int uKind;\nuniform float uWind;\nout vec4 c;\nvoid main() {}\n"
    val goodFs = "#version 300 es\nprecision mediump float;\nuniform highp int uKind; // shared\nuniform highp float uWind;\nout vec4 c;\nvoid main() {}\n"
    assertEquals(2, mismatches(vs, badFs).size)
    assertEquals(emptyList<String>(), mismatches(vs, goodFs))
  }
}
