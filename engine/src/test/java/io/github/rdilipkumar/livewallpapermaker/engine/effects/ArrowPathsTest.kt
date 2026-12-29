package io.github.rdilipkumar.livewallpapermaker.engine.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class ArrowPathsTest {
  private val effects = EffectLibrary.parse(File("src/main/assets/effects/effects.json").readText())
  private fun arrow(vararg p: Pair<Float, Float>, shape: ArrowShape = ArrowShape(), fx: String = "flame") =
    EffectArrow(fx, p.map { Pt(it.first, it.second) }, emptyList(), EffectInfo.WHITE, shape, 12f)

  @Test
  fun everyEffectHasSpeedAndMatchingStylesAndShaders() {
    assertEquals(listOf("flow", "lightning", "flame", "wave", "hover", "petals"), effects.map { it.id })
    for (e in effects) {
      assertTrue("${e.id} has no thumbnail", File("src/main/assets/effects/thumbs/${e.id}.webp").exists())
      assertEquals("${e.id} uses a name twice", e.dials.size + 1, (e.dials.map { it.name } + "Size").distinct().size)
      assertTrue("${e.id} has no Speed", e.dials.any { it.name == "Speed" && it.step == 1f && it.min >= 1f })
      assertTrue(e.id, e.dials.size <= 8 && e.styles.all { it.dials.size == e.dials.size && it.colors.size == 3 })
      for ((kind, there) in listOf("warp" to e.bends, "paint" to e.paints))
        assertEquals("${e.id} $kind", there, File("src/main/assets/effects/${e.id}_$kind.frag").exists())
    }
  }

  @Test
  fun aStraightPathIsEvenlySpaced() {
    val p = ArrowPaths.path(listOf(Pt(0.1f, 0.5f), Pt(0.9f, 0.5f)))
    assertEquals(0.8f, p.len, 1e-3f)
    for (i in 0 until ArrowPaths.POINTS) assertEquals(0.1f + 0.8f * i / ArrowPaths.LAST, p.pts[i].x, 2e-3f)
    assertEquals(1f, p.tangents[ArrowPaths.LAST], 1e-3f)
  }

  @Test
  fun aShakyLineBecomesStraightAndACornerStaysSharp() {
    fun jig(i: Int) = 0.004f * kotlin.math.sin(i * 7.3f)
    assertEquals(2, ArrowPaths.tidy(List(40) { Pt(it / 39f, jig(it)) }).size)
    val ell = List(41) { Pt(0.3f + jig(it), 0.4f + 0.6f * it / 40) } + List(30) { Pt(0.3f + 0.5f * (it + 1) / 30, 1f + jig(it)) }
    val path = ArrowPaths.smooth(ArrowPaths.tidy(ell)).first
    assertTrue(path.minOf { kotlin.math.hypot(it.x - 0.3f, it.y - 1f) } < 0.012f)
    assertTrue(path.all { abs(it.x - 0.3f) < 0.012f || abs(it.y - 1f) < 0.012f })
  }

  @Test
  fun aBrushedAreaIsFilledAndClipped() {
    val flame = effects.first { it.id == "flame" }
    val area = BrushedArea("a", listOf(EraserStroke(listOf(Pt(0.3f, 0.6f), Pt(0.7f, 0.6f)), 0.15f)))
    val map = EraserMap.of(area.strokes, grey)
    val s = ArrowPaths.streaks(arrow(0.5f to 0.7f, 0.5f to 0.5f).copy(area = area), flame, map)
    assertTrue("${s.size}", s.size >= 3)
    for (x in s) assertTrue(x.path.pts.first().y > x.path.pts.last().y && x.clip!![1] > 0.35f && x.clip!![3] < 0.85f)
    assertTrue(ArrowPaths.streaks(arrow(0.5f to 0.7f, 0.5f to 0.5f).copy(area = area), flame, null).isEmpty())
  }

  @Test
  fun theClosestMotionWinsAndEveryLoopCloses() {
    val a = arrow(0f to 0f, 1f to 0f)
    val plan = MotionPlan(mapOf("*" to Motion(speed = 2f, pulse = 1f), "flame" to Motion(speed = 3f)))
    assertEquals(3f, plan.speed(a), 0f)
    assertEquals(4f, plan.speed(a.copy(motion = Motion(speed = 4f))), 0f)
    assertEquals(2f, plan.speed(a.copy(fx = "wave")), 0f)
    assertEquals(1f, plan.pulse(a), 0f)
    assertEquals(4, plan.seconds(listOf(a)))
    assertEquals(8, plan.seconds(listOf(a, a.copy(motion = Motion(speed = 0.5f)))))
    for (m in listOf(Motion(speed = 0.5f), Motion(speed = 4f, pulse = 1f), Motion(fade = 1f, turns = 1f))) for (i in 0..2) {
      val p = MotionPlan(mapOf("*" to m))
      val sec = p.seconds(listOf(a))
      val from = p.moment(a, i, 3, 0f, sec)
      val to = p.moment(a, i, 3, 1f, sec)
      assertEquals(0f, (to.t - from.t) % 1f, 1e-4f)
      assertEquals(from.gain, to.gain, 1e-3f)
    }
  }

  @Test
  fun howManyGivesThatManyStreaksInEveryMode() {
    for (mode in ArrowMode.entries) for (n in listOf(1, 5, 12))
      assertEquals("$mode", n, ArrowPaths.streaks(arrow(0.2f to 1f, 0.8f to 1f, shape = ArrowShape(mode = mode, n = n.toFloat()))).size)
  }

  @Test
  fun aRowRisesFromTheLineInTheChosenDirection() {
    val up = ArrowPaths.streaks(arrow(0.2f to 1f, 0.8f to 1f, shape = ArrowShape(ArrowMode.row, n = 6f, angle = -90f, vary = 0f)))
    for (s in up) {
      assertEquals(1f, s.path.pts.first().y, 1e-3f)
      assertTrue(s.path.pts.last().y < 0.9f)
      assertEquals(s.path.pts.first().x, s.path.pts.last().x, 1e-3f)
    }
  }

  @Test
  fun neighbouringClothArrowsMoveInStep() {
    val cloth = effects.first { it.id == "wave" }
    // The second arrow starts lower: without an offset its wave would be out of step with the first.
    val f = ArrowPaths.pieces(listOf(arrow(0.4f to 0.5f, 0.4f to 0.9f, fx = "wave"), arrow(0.5f to 0.6f, 0.5f to 1f, fx = "wave")), cloth, null)
    assertEquals(2, f.count)
    val first = 0.8f - f.e0[1] + f.e1[0]
    val second = 0.8f - f.e0[5] + f.e1[4]
    assertTrue("$first vs $second", abs(first - second) < 1e-3f)
  }

  @Test
  fun tooManyArrowsStayWithinTheShadersLimit() {
    val many = List(60) { arrow(0.1f to 0.1f * it, 0.5f to 0.1f * it, fx = "wave") }
    assertEquals(ArrowPaths.MAX_PIECES, ArrowPaths.pieces(many, effects.first { it.id == "wave" }, null).count)
  }

  @Test
  fun theOutlineIsNegativeInsideAndTrueToScaleOutside() {
    val w = 100
    val h = 200
    val m = OutlineMap.from(ByteArray(w * h) { if (it % w in 30..69 && it / w in 50..149) -1 else 0 }, w, h)!!
    assertTrue(m.at(Pt(0.5f, 1f)) < -0.15f)
    assertEquals(0.2f, m.at(Pt(0.1f, 1f)), 0.02f)
    assertNull(OutlineMap.from(ByteArray(w * h), w, h))
  }

  private val grey = EraserPhoto(100, 200, IntArray(100 * 200) { if (it % 100 < 50) 0xFF808488.toInt() else 0xFFB03020.toInt() })
  private fun stroke(similar: Boolean = false, back: Boolean = false, size: Float = 0.1f, fx: String = EraserStroke.EVERY) =
    EraserStroke(listOf(Pt(0.45f, 0.5f), Pt(0.45f, 1.5f)), size, soft = 0f, similar = similar, back = back, fx = fx)

  @Test
  fun theEraserClearsUnderTheBrushOnly() {
    val m = EraserMap.of(listOf(stroke()), grey)
    assertEquals(0f, m.stays(45, 100), 0f)
    assertTrue(m.distance(45, 100) < 0)
    assertEquals(1f, m.stays(70, 100), 0f)
    assertEquals(0.15f, m.distance(70, 100), 0.02f)
  }

  @Test
  fun similarColoursKeepsTheBrushOnTheMetal() {
    val m = EraserMap.of(listOf(stroke(similar = true)), grey)
    assertEquals(0f, m.stays(47, 100), 0.01f)
    assertEquals(1f, m.stays(52, 100), 0.01f)
  }

  @Test
  fun whatWasErasedComesBack() {
    val m = EraserMap.of(listOf(stroke(), stroke(back = true, size = 0.2f)), grey)
    assertEquals(1f, m.stays(45, 100), 0.01f)
    assertTrue(m.distance(45, 100) > 1f)
  }

  @Test
  fun oneEffectCanBeErasedAlone() {
    val maps = EraserMap.all(listOf(stroke(fx = "flame")), grey)
    assertEquals(setOf("flame"), maps.keys)
    assertEquals(setOf("*", "flame"), EraserMap.all(listOf(stroke(), stroke(fx = "flame")), grey).keys)
    assertTrue(EraserMap.all(emptyList(), grey).isEmpty())
  }

  @Test
  fun everyLengthAndSpeedEndsWhereItStarts() {
    fun round(x: Float) = x - Math.round(x)
    for (length in Motion.LENGTHS) for (speed in listOf(0.5f, 1f, 2f, 3f, 4f)) for (perLoop in listOf(false, true)) {
      val arrows = effects.take(3).mapIndexed { i, e -> e.newArrow(listOf(Pt(0.2f, 0.2f), Pt(0.6f, 0.9f)), i.toFloat()) }
      val plan = MotionPlan(mapOf(Motion.EVERYTHING to Motion(speed = speed, pulse = 0.7f, turns = 1f, fade = 0.6f, length = length)))
      val seconds = plan.seconds(arrows)
      assertEquals(if (speed < 1f) maxOf(8, length) else length, seconds)
      for ((i, a) in arrows.withIndex()) {
        val start = plan.moment(a, i, 3, 0f, seconds, perLoop)
        val end = plan.moment(a, i, 3, 1f, seconds, perLoop)
        assertEquals("$length s at $speed", 0f, round(end.t - start.t), 1e-4f)
        assertEquals("$length s at $speed", start.gain, end.gain, 1e-3f)
        assertTrue("$length s at $speed", end.t >= 1f && start.pace >= 1f && start.pace % 1f == 0f)
      }
    }
  }
}
