package io.github.rdilipkumar.livewallpapermaker.engine.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.format.DateFormat
import android.util.Log
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextFont
import io.github.rdilipkumar.livewallpapermaker.engine.model.TextSpec
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws text layers. Shared by the wallpaper and the editor (which needs the same size for its selection box). */
object TextRenderer {
  val TOKENS = listOf("{time}", "{date}", "{day}", "{month}", "{year}", "{hour}", "{minute}", "{battery}", "{quote}", "{countdown:")

  private val COUNTDOWN = Regex("\\{countdown:(\\d{4})-(\\d{2})-(\\d{2})\\}")

  /** Short, timeless sayings; one per day. */
  val QUOTES = listOf(
    "Well begun is half done.",
    "Every day is a fresh start.",
    "Small steps, every day.",
    "Stay curious.",
    "Breathe. You're doing fine.",
    "Make today count.",
    "Be kind to yourself.",
    "Slow progress is still progress.",
    "Fortune favours the bold.",
    "Dream big, start small.",
    "Do one thing at a time.",
    "Rest is part of the work.",
    "Keep going.",
    "Begin anywhere.",
    "Less, but better.",
    "Little by little, a little becomes a lot.",
    "The best time to start is now.",
    "Be here now.",
    "Done is better than perfect.",
    "Look up at the stars.",
    "Choose joy.",
    "Light follows the dark.",
    "Make it simple.",
    "Trust the process.",
    "You've got this.",
    "Water wears down stone.",
    "Leave it better than you found it.",
    "Enjoy the little things.",
    "One day or day one.",
    "Grow through what you go through.",
  )

  /** The quote for the given day (same all day, different tomorrow). */
  fun quoteFor(nowMs: Long): String {
    val day = Math.floorDiv(nowMs + TimeZone.getDefault().getOffset(nowMs), 86_400_000L)
    return QUOTES[Math.floorMod(day, QUOTES.size.toLong()).toInt()]
  }

  /** "12 days", "1 day", "Today", or "3 days ago" until the date. */
  fun countdown(nowMs: Long, year: Int, month: Int, day: Int): String {
    val today = Calendar.getInstance().apply {
      timeInMillis = nowMs
      set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val target = Calendar.getInstance().apply {
      clear()
      set(year, month - 1, day, 12, 0, 0)
    }
    val days = Math.round((target.timeInMillis - today.timeInMillis) / 86_400_000.0).toInt()
    return when {
      days == 0 -> "Today"
      days == 1 -> "1 day"
      days > 1 -> "$days days"
      days == -1 -> "1 day ago"
      else -> "${-days} days ago"
    }
  }

  /** Fonts the user added, by path. Their files never change, and loading one is too slow to do per frame. */
  private val userFonts = ConcurrentHashMap<String, Typeface>()

  private fun userFont(file: File): Typeface? = userFonts[file.path] ?: try {
    Typeface.Builder(file).build()?.also { userFonts[file.path] = it }
      ?: null.also { Log.w("LwmText", "Android can't use the font ${file.name}") }
  } catch (e: RuntimeException) {
    Log.w("LwmText", "Could not load the font ${file.name}", e)
    null
  }

  fun typeface(font: TextFont, bold: Boolean, fontFile: File? = null): Typeface {
    fontFile?.let(::userFont)?.let { return if (bold) Typeface.create(it, Typeface.BOLD) else it }
    val style = if (bold) Typeface.BOLD else Typeface.NORMAL
    return when (font) {
      TextFont.SANS -> Typeface.create(Typeface.SANS_SERIF, style)
      TextFont.SERIF -> Typeface.create(Typeface.SERIF, style)
      TextFont.MONO -> Typeface.create(Typeface.MONOSPACE, style)
      TextFont.CONDENSED -> Typeface.create("sans-serif-condensed", style)
      TextFont.LIGHT -> Typeface.create(if (bold) "sans-serif-medium" else "sans-serif-light", Typeface.NORMAL)
    }
  }

  fun format(context: Context, template: String, nowMs: Long): String {
    if (!template.contains('{')) return template
    val date = Date(nowMs)
    val locale = Locale.getDefault()
    val is24 = DateFormat.is24HourFormat(context)
    fun f(pattern: String) = SimpleDateFormat(pattern, locale).format(date)
    var out = template
    fun fill(token: String, value: () -> String) {
      if (out.contains(token)) out = out.replace(token, value())
    }
    fill("{time}") { f(if (is24) "HH:mm" else "h:mm") }
    fill("{date}") { DateFormat.getMediumDateFormat(context).format(date) }
    fill("{day}") { f("EEEE") }
    fill("{month}") { f("MMMM") }
    fill("{year}") { f("yyyy") }
    fill("{hour}") { f(if (is24) "HH" else "h") }
    fill("{minute}") { f("mm") }
    fill("{quote}") { quoteFor(nowMs) }
    fill("{battery}") {
      val level = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
      if (level != null && level in 0..100) "$level%" else ""
    }
    out = COUNTDOWN.replace(out) { m ->
      val (y, mo, d) = m.destructured
      runCatching { countdown(nowMs, y.toInt(), mo.toInt(), d.toInt()) }.getOrDefault(m.value)
    }
    return out
  }

  private fun layout(spec: TextSpec, screenH: Int, text: String, fontFile: File?): Triple<StaticLayout, Int, TextPaint> {
    val px = max(8f, spec.size * screenH)
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
      color = spec.color
      textSize = px
      typeface = typeface(spec.font, spec.bold, fontFile)
      if (spec.shadow) setShadowLayer(px * 0.08f, 0f, px * 0.03f, 0x99000000.toInt())
    }
    val shown = text.ifEmpty { " " }
    val outlinePx = spec.outline.coerceIn(0f, 0.4f) * px
    val maxW = shown.split('\n').maxOf { ceil(paint.measureText(it)).toInt() } + 2 + ceil(outlinePx).toInt()
    val layout = StaticLayout.Builder.obtain(shown, 0, shown.length, paint, max(1, maxW))
      .setAlignment(Layout.Alignment.ALIGN_CENTER)
      .setIncludePad(true)
      .build()
    return Triple(layout, (px * 0.2f + outlinePx).roundToInt(), paint)
  }

  /** Size in pixels of the rendered text bitmap. */
  fun measure(context: Context, spec: TextSpec, screenH: Int, nowMs: Long = System.currentTimeMillis(), fontFile: File? = null): Pair<Int, Int> {
    val (layout, pad) = layout(spec, screenH, format(context, spec.text, nowMs), fontFile)
    return min(4096, layout.width + pad * 2) to min(4096, layout.height + pad * 2)
  }

  fun render(spec: TextSpec, screenH: Int, text: String, fontFile: File? = null): Bitmap {
    val (layout, pad, paint) = layout(spec, screenH, text, fontFile)
    val w = min(4096, layout.width + pad * 2)
    val h = min(4096, layout.height + pad * 2)
    val bmp = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.translate(pad.toFloat(), pad.toFloat())
    if (spec.outline > 0f) {
      // Outline first (the layout keeps a reference to the paint, so switch its style around the draws).
      val fillColor = paint.color
      paint.style = Paint.Style.STROKE
      paint.strokeJoin = Paint.Join.ROUND
      paint.strokeWidth = spec.outline.coerceIn(0f, 0.4f) * paint.textSize
      paint.color = spec.outlineColor
      layout.draw(canvas)
      paint.style = Paint.Style.FILL
      paint.color = fillColor
      paint.clearShadowLayer()
    }
    layout.draw(canvas)
    return bmp
  }
}
