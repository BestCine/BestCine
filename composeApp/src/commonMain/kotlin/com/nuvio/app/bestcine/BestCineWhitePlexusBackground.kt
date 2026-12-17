package com.nuvio.app.bestcine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.nuvio.app.isDesktop
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private class PlexusNode(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    val alpha: Float,
)

/**
 * Fundo Plexus Branco nativo em Canvas (mesma identidade visual do portal web BestCine):
 * grafite profundo (#0B0F17) + brilho radial prateado sutil + partículas brancas conectadas
 * com repulsão suave ao cursor no desktop e baixa carga de CPU/bateria no celular.
 */
@Composable
internal fun BestCineWhitePlexusBackground(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    accentColor: Color? = null,
    interactive: Boolean = isDesktop,
) {
    val particleCount = if (isDesktop) 54 else 28
    val nodes = remember(particleCount) {
        val rng = Random(20261216)
        List(particleCount) {
            val angle = rng.nextFloat() * (2f * kotlin.math.PI.toFloat())
            val speed = 0.018f + rng.nextFloat() * 0.024f
            PlexusNode(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                radius = 1.6f + rng.nextFloat() * 1.9f,
                alpha = 0.34f + rng.nextFloat() * 0.34f,
            )
        }
    }

    var pointerNorm by remember { mutableStateOf<Offset?>(null) }
    var frameTick by remember { mutableLongStateOf(0L) }
    var canvasWidth by remember { mutableFloatStateOf(1f) }
    var canvasHeight by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(nodes) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val ptr = pointerNorm
                    for (node in nodes) {
                        node.x += node.vx * dt
                        node.y += node.vy * dt
                        if (node.x < 0f) {
                            node.x = 0f
                            node.vx = -node.vx
                        } else if (node.x > 1f) {
                            node.x = 1f
                            node.vx = -node.vx
                        }
                        if (node.y < 0f) {
                            node.y = 0f
                            node.vy = -node.vy
                        } else if (node.y > 1f) {
                            node.y = 1f
                            node.vy = -node.vy
                        }
                        if (ptr != null) {
                            val dx = node.x - ptr.x
                            val dy = node.y - ptr.y
                            val distSq = dx * dx + dy * dy
                            if (distSq > 0.00001f && distSq < 0.014f) {
                                val dist = sqrt(distSq)
                                val push = (0.118f - dist) * dt * 0.85f
                                node.x = (node.x + (dx / dist) * push).coerceIn(0f, 1f)
                                node.y = (node.y + (dy / dist) * push).coerceIn(0f, 1f)
                            }
                        }
                    }
                    frameTick = now
                }
                lastNanos = now
            }
        }
    }

    val clampedIntensity = intensity.coerceIn(0.2f, 1.2f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BestCineBranding.DeepNightBackground)
            .then(
                if (interactive) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                when (event.type) {
                                    PointerEventType.Move, PointerEventType.Enter -> {
                                        val pos = event.changes.firstOrNull()?.position
                                        if (pos != null && canvasWidth > 1f && canvasHeight > 1f) {
                                            pointerNorm = Offset(
                                                (pos.x / canvasWidth).coerceIn(0f, 1f),
                                                (pos.y / canvasHeight).coerceIn(0f, 1f),
                                            )
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        pointerNorm = null
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Lê frameTick para redesenhar cada frame de forma fluida
            val tickGuard = frameTick
            if (tickGuard < 0L) return@Canvas

            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas
            canvasWidth = w
            canvasHeight = h

            // Brilho radial superior prateado suave (igual ao site BestCine Cloud)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.075f * clampedIntensity),
                        Color(0xFF94A3B8).copy(alpha = 0.025f * clampedIntensity),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.50f, -h * 0.08f),
                    radius = maxOf(w, h) * 0.72f,
                ),
            )

            // Brilho secundário discreto no canto inferior direito (ou cor do perfil em hover)
            val secondaryGlow = accentColor ?: Color(0xFF94A3B8)
            val secondaryAlpha = if (accentColor != null) 0.12f else 0.055f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryGlow.copy(alpha = secondaryAlpha * clampedIntensity),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.88f, h * 0.88f),
                    radius = maxOf(w, h) * 0.56f,
                ),
            )

            val linkDistPx = (148f * density).coerceIn(110f, 240f)
            val linkDistSq = linkDistPx * linkDistPx
            val strokePx = (1.0f * density).coerceIn(0.8f, 1.5f)
            val maxLineAlpha = 0.30f * clampedIntensity

            // Conexões Plexus Brancas
            for (i in nodes.indices) {
                val a = nodes[i]
                val ax = a.x * w
                val ay = a.y * h
                for (j in i + 1 until nodes.size) {
                    val b = nodes[j]
                    val bx = b.x * w
                    val by = b.y * h
                    val dx = ax - bx
                    val dy = ay - by
                    val dSq = dx * dx + dy * dy
                    if (dSq < linkDistSq) {
                        val factor = 1f - (sqrt(dSq) / linkDistPx)
                        drawLine(
                            color = Color.White.copy(alpha = factor * maxLineAlpha),
                            start = Offset(ax, ay),
                            end = Offset(bx, by),
                            strokeWidth = strokePx,
                        )
                    }
                }
            }

            // Nós brancos do Plexus
            for (node in nodes) {
                val nx = node.x * w
                val ny = node.y * h
                drawCircle(
                    color = Color.White.copy(alpha = (node.alpha * clampedIntensity).coerceAtMost(0.85f)),
                    radius = (node.radius * (density * 0.65f).coerceAtLeast(1f)),
                    center = Offset(nx, ny),
                )
            }
        }
    }
}
