package com.naituw.humaninloop.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Deterministic arrival motion kinematics matching `ios/Fixtures/arrival-motion.json` and
 * `AHCore/ArrivalMotion.swift` identically (in dp/points and milliseconds).
 */
object ArrivalMotionPhysics {
    const val APPEAR_MS: Double = 220.0
    const val FIRST_HOP_MS: Double = 1000.0
    const val SECOND_HOP_MS: Double = 616.0
    const val FLY_MS: Double = 750.0
    const val LAND_MS: Double = 640.0
    const val FLIGHT_AT_MS: Double = APPEAR_MS + FIRST_HOP_MS + SECOND_HOP_MS
    const val LANDED_AT_MS: Double = FLIGHT_AT_MS + FLY_MS
    const val DURATION_MS: Double = LANDED_AT_MS + LAND_MS

    private const val LEGACY_LAND_SCALE: Double = 10.0 / (88.0 * 20.0 / 24.0)
    private const val BASE_DISPLAY_SCALE: Double = 0.8
    private const val ROW_BADGE_SIZE: Double = 36.0
    private const val TAB_LAND_SIZE: Double = 20.0

    @Immutable
    data class Point(val x: Double, val y: Double)

    @Immutable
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

    fun frame(elapsedMs: Double, origin: Point, target: Point): Frame {
        var x = origin.x
        var y = origin.y
        if (elapsedMs < APPEAR_MS) {
            val t = ease(elapsedMs / APPEAR_MS)
            return Frame(
                x = x,
                y = y + mix(13.0, 0.0, t),
                scale = mix(0.78, 1.0, t),
                opacity = t,
            )
        }
        if (elapsedMs < FLIGHT_AT_MS) {
            val isSecond = elapsedMs >= APPEAR_MS + FIRST_HOP_MS
            val duration = if (isSecond) 880.0 else FIRST_HOP_MS
            val t = (elapsedMs - APPEAR_MS - (if (isSecond) FIRST_HOP_MS else 0.0)) / duration
            val squash = 0.07 * (if (isSecond) 0.72 else 1.0)
            y += hop(t, height = if (isSecond) 32.0 else 52.0, second = isSecond)
            val stretchY = if (isSecond) {
                1.0 + squash * 0.3 * sin(PI * clamp(t / 0.34)).pow(2.0)
            } else {
                shape(
                    FIRST_STRETCH_POINTS,
                    at = t,
                    squash = squash,
                )
            }
            return Frame(
                x = x,
                y = y,
                stretchX = 1.0 / stretchY,
                stretchY = stretchY,
            )
        }

        val progress = clamp((elapsedMs - FLIGHT_AT_MS) / FLY_MS)
        val path = flightPath(origin, target)
        val a = path.rate
        val b = path.acceleration
        val t = if (progress == 1.0) {
            1.0
        } else {
            a * progress +
                b / 2.0 * progress.pow(2.0) +
                (10.0 - 6.0 * a - 1.5 * b) * progress.pow(3.0) +
                (-15.0 + 8.0 * a + 1.5 * b) * progress.pow(4.0) +
                (6.0 - 3.0 * a - 0.5 * b) * progress.pow(5.0)
        }
        val u = 1.0 - t
        x = u.pow(3.0) * path.start.x +
            3.0 * u * u * t * path.c1.x +
            3.0 * u * t * t * path.c2.x +
            t.pow(3.0) * target.x
        y = u.pow(3.0) * path.start.y +
            3.0 * u * u * t * path.c1.y +
            3.0 * u * t * t * path.c2.y +
            t.pow(3.0) * target.y
        return Frame(
            x = x,
            y = y,
            scale = mix(1.0, LEGACY_LAND_SCALE, ease(t)),
            angle = -8.0 * sin(PI * ease(progress)),
            morph = ease((progress - 0.32) / 0.6),
            plateOpacity = 1.0 - ease((progress - 0.4) / 0.45),
            haloOpacity = 1.0 - ease(progress / 0.6),
            done = progress == 1.0,
        )
    }

    internal fun displayScale(frame: Frame, keepTile: Boolean, landingOnRow: Boolean): Double {
        if (!keepTile) return frame.scale * BASE_DISPLAY_SCALE
        if (frame.opacity < 1.0 || frame.scale >= 1.0) return frame.scale * BASE_DISPLAY_SCALE
        val flightEase = clamp((1.0 - frame.scale) / (1.0 - LEGACY_LAND_SCALE))
        val targetSize = if (landingOnRow) ROW_BADGE_SIZE else TAB_LAND_SIZE
        val endScale = targetSize / 88.0
        return BASE_DISPLAY_SCALE + (endScale - BASE_DISPLAY_SCALE) * flightEase
    }

    private fun clamp(n: Double): Double = max(0.0, min(1.0, n))

    private fun ease(n: Double): Double {
        val t = clamp(n)
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0)
    }

    private fun mix(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private val FIRST_STRETCH_POINTS: List<Pair<Double, (Double) -> Double>> = listOf(
        0.0 to { 1.0 },
        0.03 to { s -> 1.0 - s * 0.6 },
        0.08 to { s -> 1.0 + s * 0.3 },
        0.28 to { 1.0 },
        0.50 to { 1.0 },
        0.86 to { s -> 1.0 + s * 0.15 },
        0.96 to { s -> 1.0 - s },
        1.0 to { 1.0 },
    )

    private fun shape(
        spec: List<Pair<Double, (Double) -> Double>>,
        at: Double,
        squash: Double,
    ): Double {
        val points = spec.map { (k, fn) -> k to fn(squash) }
        if (at <= points.first().first) return points.first().second
        if (at >= points.last().first) return points.last().second
        var i = 0
        while (points[i + 1].first < at) i++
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
        val next = -4.0 * 32.0 / 0.90 * FIRST_HOP_MS / 880.0
        return contact((t - end) / (1.0 - end), start = velocity, end = next, duration = 1.0 - end)
    }

    private data class FlightPath(
        val start: Point,
        val c1: Point,
        val c2: Point,
        val rate: Double,
        val acceleration: Double,
    )

    private fun flightPath(origin: Point, target: Point): FlightPath {
        val p = SECOND_HOP_MS / 880.0 / 0.90
        val start = Point(origin.x, origin.y - 4.0 * 32.0 * p * (1.0 - p))
        val vy = 4.0 * 32.0 * (2.0 * p - 1.0) / (0.90 * 880.0)
        val q = 0.32
        val u = 1.0 - q
        val c2 = Point(mix(target.x, start.x, 0.7), target.y + min(24.0, 84.0 * 0.2))
        val rawC1Y = (
            start.y + 84.0 - u.pow(3.0) * start.y -
                3.0 * u * q * q * c2.y - q.pow(3.0) * target.y
            ) / (3.0 * u * u * q)
        val c1 = Point(start.x, max(rawC1Y, start.y + 84.0))
        val dy = 3.0 * (c1.y - start.y)
        val ddy = 6.0 * (c2.y - 2.0 * c1.y + start.y)
        val rate = vy * FLY_MS / dy
        val incomingAcceleration = 256.0 / (0.90 * 0.90 * 880.0 * 880.0)
        val velocityChange = incomingAcceleration * FLY_MS * FLY_MS - ddy * rate * rate
        val acceleration = max(0.0, min(1.2, velocityChange / dy))
        return FlightPath(start = start, c1 = c1, c2 = c2, rate = rate, acceleration = acceleration)
    }
}

/** One active request arrival animation queued in [ArrivalSceneHost]. */
@Immutable
data class ArrivalItem(
    val id: String,
    val agentKind: String = "",
    /** Optional origin point in host-local dp coordinates; defaults to horizontal center, 45% height. */
    val originDp: ArrivalMotionPhysics.Point? = null,
    /** Optional target point in host-local dp coordinates; defaults to bottom-start Inbox tab slot. */
    val targetDp: ArrivalMotionPhysics.Point? = null,
    val landingOnRow: Boolean = false,
)

/**
 * Full-screen non-blocking overlay animating incoming requests using AskHuman's porcelain question
 * bubble (`ic_arrival_body` + `ic_arrival_hole`) or the Agent's own brand tile along the exact
 * [ArrivalMotionPhysics] trajectory (`ios/Fixtures/arrival-motion.json`).
 *
 * Honors [LocalReduceMotion]: when enabled, completes immediately without flying motion.
 */
@Composable
fun ArrivalSceneHost(
    arrivals: List<ArrivalItem>,
    onFinished: (String) -> Unit,
    modifier: Modifier = Modifier,
    slowdown: Double = 1.0,
) {
    if (arrivals.isEmpty()) return
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clearAndSetSemantics {},
    ) {
        val defaultOrigin = ArrivalMotionPhysics.Point(
            x = maxWidth.value * 0.5,
            y = maxHeight.value * 0.45,
        )
        val defaultTarget = ArrivalMotionPhysics.Point(
            x = maxWidth.value * 0.12,
            y = maxHeight.value - 36.0,
        )

        for (item in arrivals) {
            key(item.id) {
                ArrivalFloater(
                    item = item,
                    origin = item.originDp ?: defaultOrigin,
                    target = item.targetDp ?: defaultTarget,
                    reduceMotion = reduceMotion,
                    slowdown = slowdown.coerceAtLeast(0.1),
                    densityPxPerDp = density.density,
                    onFinished = { onFinished(item.id) },
                )
            }
        }
    }
}

@Composable
private fun ArrivalFloater(
    item: ArrivalItem,
    origin: ArrivalMotionPhysics.Point,
    target: ArrivalMotionPhysics.Point,
    reduceMotion: Boolean,
    slowdown: Double,
    densityPxPerDp: Float,
    onFinished: () -> Unit,
) {
    if (reduceMotion) {
        LaunchedEffect(item.id) {
            onFinished()
        }
        return
    }

    var elapsedMs by remember(item.id) { mutableDoubleStateOf(0.0) }

    LaunchedEffect(item.id, slowdown) {
        var startNanos = -1L
        while (elapsedMs < ArrivalMotionPhysics.LANDED_AT_MS) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val deltaMs = (frameNanos - startNanos) / 1_000_000.0
                elapsedMs = deltaMs / slowdown
            }
        }
        onFinished()
    }

    val frame = ArrivalMotionPhysics.frame(elapsedMs, origin, target)
    val isAgentTile = AgentBrandStyles.isKnownAgent(item.agentKind)
    val keepTile = isAgentTile || item.landingOnRow
    val scale = ArrivalMotionPhysics.displayScale(frame, keepTile = keepTile, landingOnRow = item.landingOnRow).toFloat()
    val tilePx = 88f * densityPxPerDp
    val centerX = frame.x.toFloat() * densityPxPerDp
    val centerY = frame.y.toFloat() * densityPxPerDp

    Box(
        modifier = Modifier
            .size(88.dp)
            .graphicsLayer {
                translationX = centerX - tilePx / 2f
                translationY = centerY - tilePx / 2f
                rotationZ = frame.angle.toFloat()
                scaleX = scale
                scaleY = scale
                alpha = frame.opacity.toFloat()
            }
            .drawBehind {
                if (frame.haloOpacity > 0.001) {
                    val haloRadius = size.width * 0.92f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF2685E8).copy(alpha = (0.20 * frame.haloOpacity).toFloat()),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = haloRadius,
                        ),
                        radius = haloRadius,
                        center = center,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    scaleX = frame.stretchX.toFloat()
                    scaleY = frame.stretchY.toFloat()
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isAgentTile) {
                AgentBadge(
                    kind = item.agentKind,
                    size = 88.dp,
                    modifier = Modifier.shadow(
                        elevation = 10.dp,
                        shape = RoundedCornerShape(88.dp * 0.30f),
                        ambientColor = Color(0xFF233E62),
                        spotColor = Color(0xFF1B3D63),
                    ),
                )
            } else {
                PorcelainArrivalBubble(frame = frame, keepTile = keepTile)
            }
        }
    }
}

@Composable
private fun PorcelainArrivalBubble(
    frame: ArrivalMotionPhysics.Frame,
    keepTile: Boolean,
) {
    val morph = if (keepTile) 0f else frame.morph.toFloat()
    val plateAlpha = if (keepTile) 1f else frame.plateOpacity.toFloat()
    val plateScale = 1f - 0.2f * morph
    val corner = (24f + 20f * morph).dp
    val shape = RoundedCornerShape(corner)
    val porcelain = Brush.linearGradient(
        colorStops = arrayOf(
            0.10f to Color.White,
            0.47f to Color(0xFFF8FBFF),
            1.00f to Color(0xFFEAF1FB),
        ),
    )

    Box(modifier = Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .graphicsLayer {
                    scaleX = plateScale
                    scaleY = plateScale
                    alpha = plateAlpha
                }
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = Color(0xFF233E62),
                    spotColor = Color(0xFF1B3D63),
                )
                .clip(shape)
                .background(porcelain, shape)
                .border(0.5.dp, Color(0xFF547296).copy(alpha = 0.20f), shape),
        )

        val glyphScale = 1f + (88f / 52f - 1f) * morph
        val blueBottom = Color(0xFF2685E8)
        val blueTop = Color(
            red = (38f + 33f * (1f - morph)) / 255f,
            green = (133f + 18f * (1f - morph)) / 255f,
            blue = (232f + 3f * (1f - morph)) / 255f,
        )
        val bubbleBrush = Brush.linearGradient(
            colors = listOf(blueTop, blueBottom),
            start = Offset.Zero,
            end = Offset(20f, 100f),
        )

        Box(
            modifier = Modifier
                .size(52.dp)
                .graphicsLayer {
                    scaleX = glyphScale
                    scaleY = glyphScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithCache {
                        onDrawWithContent {
                            drawContent()
                            drawRect(brush = bubbleBrush, blendMode = BlendMode.SrcIn)
                        }
                    },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrival_body),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(52.dp),
                )
            }
            if (1f - morph > 0.01f) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrival_hole),
                    contentDescription = null,
                    tint = AgentBrandStyles.askHumanHoleTint.copy(alpha = (1f - morph).coerceIn(0f, 1f)),
                    modifier = Modifier.size(52.dp),
                )
            }
        }
    }
}
