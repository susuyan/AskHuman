package com.naituw.humaninloop.engine

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Exact arrival bubble animation physics and timeline shared across Mac, iOS, and Android.
 * Mirrors `AHCore/ArrivalMotion.swift` and `src/views/popup/inboxArrival.ts`,
 * pinned by `ios/Fixtures/arrival-motion.json`.
 */
object ArrivalMotion {
    const val APPEAR = 220.0
    const val FIRST = 1000.0
    const val SECOND = 616.0
    const val FLY = 750.0
    const val LAND = 640.0
    const val FLIGHT_AT = APPEAR + FIRST + SECOND
    const val LANDED_AT = FLIGHT_AT + FLY
    const val DURATION = LANDED_AT + LAND

    @Serializable
    data class Point(val x: Double, val y: Double)

    @Serializable
    data class Frame(
        val x: Double,
        val y: Double,
        val scale: Double = 1.0,
        val stretchX: Double = 1.0,
        val stretchY: Double = 1.0,
        val opacity: Double = 1.0,
        val angle: Double = 0.0,
        val morph: Double = 0.0,
        val plateOpacity: Double = 1.0,
        val haloOpacity: Double = 1.0,
        val done: Boolean = false,
    )

    private val firstStretchCurve: List<Pair<Double, Double>> = listOf(
        0.0 to 1.0,
        0.03 to (1.0 - 0.07 * 0.6),
        0.08 to (1.0 + 0.07 * 0.3),
        0.28 to 1.0,
        0.50 to 1.0,
        0.86 to (1.0 + 0.07 * 0.15),
        0.96 to (1.0 - 0.07),
        1.0 to 1.0,
    )

    fun frame(elapsed: Double, origin: Point, target: Point): Frame {
        if (elapsed < APPEAR) {
            val t = ease(elapsed / APPEAR)
            return Frame(
                x = origin.x,
                y = origin.y + mix(13.0, 0.0, t),
                scale = mix(0.78, 1.0, t),
                opacity = t,
            )
        }
        if (elapsed < FLIGHT_AT) {
            val isSecond = elapsed >= APPEAR + FIRST
            val duration = if (isSecond) 880.0 else FIRST
            val t = (elapsed - APPEAR - (if (isSecond) FIRST else 0.0)) / duration
            val squash = 0.07 * (if (isSecond) 0.72 else 1.0)
            val y = origin.y + hop(t, height = if (isSecond) 32.0 else 52.0, second = isSecond)
            val stretchY = if (isSecond) {
                1.0 + squash * 0.3 * sin(PI * clamp(t / 0.34)).pow(2)
            } else {
                shape(firstStretchCurve, at = t)
            }
            return Frame(
                x = origin.x,
                y = y,
                stretchX = 1.0 / stretchY,
                stretchY = stretchY,
            )
        }
        val progress = clamp((elapsed - FLIGHT_AT) / FLY)
        val path = flightPath(origin, target)
        val a = path.rate
        val b = path.acceleration
        val t = if (progress == 1.0) {
            1.0
        } else {
            a * progress +
                (b / 2.0) * progress.pow(2) +
                (10.0 - 6.0 * a - 1.5 * b) * progress.pow(3) +
                (-15.0 + 8.0 * a + 1.5 * b) * progress.pow(4) +
                (6.0 - 3.0 * a - 0.5 * b) * progress.pow(5)
        }
        val u = 1.0 - t
        val x = u.pow(3) * path.start.x +
            3.0 * u * u * t * path.c1.x +
            3.0 * u * t * t * path.c2.x +
            t.pow(3) * target.x
        val y = u.pow(3) * path.start.y +
            3.0 * u * u * t * path.c1.y +
            3.0 * u * t * t * path.c2.y +
            t.pow(3) * target.y
        return Frame(
            x = x,
            y = y,
            scale = mix(1.0, 10.0 / (88.0 * 20.0 / 24.0), ease(t)),
            angle = -8.0 * sin(PI * ease(progress)),
            morph = ease((progress - 0.32) / 0.6),
            plateOpacity = 1.0 - ease((progress - 0.4) / 0.45),
            haloOpacity = 1.0 - ease(progress / 0.6),
            done = progress == 1.0,
        )
    }

    private fun clamp(n: Double): Double = max(0.0, min(1.0, n))

    private fun ease(n: Double): Double {
        val t = clamp(n)
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0)
    }

    private fun mix(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private fun shape(points: List<Pair<Double, Double>>, at: Double): Double {
        if (at <= points.first().first) return points.first().second
        if (at >= points.last().first) return points.last().second
        var i = 0
        while (points[i + 1].first < at) i += 1
        val a = points[i]
        val b = points[i + 1]
        val dt = b.first - a.first
        val t = (at - a.first) / dt
        fun slope(j: Int): Double {
            if (j == 0 || j == points.lastIndex) return 0.0
            return (points[j + 1].second - points[j - 1].second) / (points[j + 1].first - points[j - 1].first)
        }
        return (2.0 * t * t * t - 3.0 * t * t + 1.0) * a.second +
            (t * t * t - 2.0 * t * t + t) * dt * slope(i) +
            (-2.0 * t * t * t + 3.0 * t * t) * b.second +
            (t * t * t - t * t) * dt * slope(i + 1)
    }

    private fun contact(p: Double, start: Double, end: Double, duration: Double): Double =
        (p * p * p - 2.0 * p * p + p) * duration * start + (p * p * p - p * p) * duration * end

    private fun hop(t: Double, height: Double, second: Boolean): Double {
        val start = if (second) 0.0 else 0.06
        val end = if (second) 0.90 else 0.92
        val air = end - start
        val velocity = 4.0 * height / air
        if (t < start) return contact(t / start, start = 0.0, end = -velocity, duration = start)
        if (t <= end) {
            val p = (t - start) / air
            return -4.0 * height * p * (1.0 - p)
        }
        val next = -4.0 * 32.0 / 0.90 * FIRST / 880.0
        return contact((t - end) / (1.0 - end), start = velocity, end = next, duration = 1.0 - end)
    }

    private data class Path(
        val start: Point,
        val c1: Point,
        val c2: Point,
        val rate: Double,
        val acceleration: Double,
    )

    private fun flightPath(origin: Point, target: Point): Path {
        val p = SECOND / 880.0 / 0.90
        val start = Point(x = origin.x, y = origin.y - 4.0 * 32.0 * p * (1.0 - p))
        val vy = 4.0 * 32.0 * (2.0 * p - 1.0) / (0.90 * 880.0)
        val q = 0.32
        val u = 1.0 - q
        val c2 = Point(x = mix(target.x, start.x, 0.7), y = target.y + min(24.0, 84.0 * 0.2))
        val c1YRaw = (
            start.y + 84.0 - u.pow(3) * start.y - 3.0 * u * q * q * c2.y - q.pow(3) * target.y
            ) / (3.0 * u * u * q)
        val c1 = Point(x = start.x, y = max(c1YRaw, start.y + 84.0))
        val dy = 3.0 * (c1.y - start.y)
        val ddy = 6.0 * (c2.y - 2.0 * c1.y + start.y)
        val rate = vy * FLY / dy
        val incomingAcceleration = 256.0 / (0.90 * 0.90 * 880.0 * 880.0)
        val velocityChange = incomingAcceleration * FLY * FLY - ddy * rate * rate
        val acceleration = max(0.0, min(1.2, velocityChange / dy))
        return Path(start = start, c1 = c1, c2 = c2, rate = rate, acceleration = acceleration)
    }
}
