package com.liquid.gallery.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Точка в координатах фото. */
class Dot(val home: Offset, val phase: Float, val speed: Float, val size: Float, val tone: Int, val fling: Offset)

private val tones = listOf(Color(0xFF0A84FF), Color(0xFF5AC8FA), Color(0xFFBFE6FF), Color.White)

/** Точки вдоль мазка, случайно разбросанные по его ширине. */
fun dotsAlong(points: List<Offset>, width: Float): List<Dot> {
    val random = Random(points.first().x.toInt() * 31 + points.first().y.toInt())
    val out = ArrayList<Dot>()
    var last = points.first()
    fun scatter(at: Offset, count: Int) = repeat(count) {
        val angle = random.nextFloat() * 6.283f
        val radius = kotlin.math.sqrt(random.nextFloat()) * width / 2
        val away = random.nextFloat() * 6.283f
        out += Dot(
            at + Offset(cos(angle), sin(angle)) * radius,
            random.nextFloat() * 6.283f, 1f + random.nextFloat() * 2f, 0.6f + random.nextFloat(),
            random.nextInt(tones.size), Offset(cos(away), sin(away)) * (0.5f + random.nextFloat()),
        )
    }
    scatter(last, 14)
    for (p in points) if ((p - last).getDistance() > width / 6) {
        scatter(p, 7)
        last = p
    }
    return if (out.size > 900) out.filterIndexed { i, _ -> i % (out.size / 900 + 1) == 0 } else out
}

/**
 * [time] в секундах. [energy] 0 — точки спокойно плавают, 1 — бурлят во время стирания.
 * [burst] 0..1 — разлёт после стирания, null если его нет.
 */
fun DrawScope.drawDots(
    dots: List<Dot>, origin: Offset, scale: Float, time: Float, energy: Float, burst: Float?, unit: Float,
) {
    val sway = unit * (4f + 7f * energy)
    for (d in dots) {
        val a = d.phase + time * d.speed * (1f + 2.5f * energy)
        var at = origin + d.home * scale + Offset(cos(a) * sway, sin(a * 1.3f) * sway)
        var alpha = 0.55f + 0.45f * sin(a * 2f)
        var radius = d.size * unit * 1.7f
        if (burst != null) {
            val out = 1f - (1f - burst) * (1f - burst)
            at += d.fling * (unit * 120f * out)
            alpha *= 1f - burst
            radius *= 1f + burst
        }
        drawCircle(tones[d.tone], radius * 2.4f, at, alpha = (alpha * 0.18f).coerceIn(0f, 1f))
        drawCircle(tones[d.tone], radius, at, alpha = alpha.coerceIn(0f, 1f))
    }
}
