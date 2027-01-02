package com.resuma.mp3player.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates deterministic, organic-looking audio waveform bar heights for a given trackId.
 */
fun generateWaveformBars(seed: Long, count: Int): List<Float> {
    val rng = Random(seed xor 0x5F3759DFL)
    return List(count) { i ->
        val t = i.toFloat() / count.coerceAtLeast(1)
        val envelope = 0.35f + 0.65f * sin(t * Math.PI).toFloat().coerceAtLeast(0.15f)
        val phrase = 0.55f + 0.45f * abs(sin(t * 14f + (seed % 7))).toFloat()
        val jitter = 0.28f + rng.nextFloat() * 0.72f
        (envelope * phrase * jitter).coerceIn(0.14f, 1.0f)
    }
}

@Composable
fun WaveformSeekBar(
    seed: Long,
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    barCount: Int = if (compact) 46 else 56,
    height: Dp = if (compact) 28.dp else 64.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.outlineVariant
) {
    val bars = remember(seed, barCount) { generateWaveformBars(seed, barCount) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress.coerceIn(0f, 1f)) }

    val displayProgress = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(seed) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekFraction(frac)
                }
            }
            .pointerInput(seed) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onSeekFraction(dragFraction)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val totalWidth = size.width
            val totalHeight = size.height
            val centerY = totalHeight / 2f
            val step = totalWidth / bars.size
            val barWidth = (step * if (compact) 0.52f else 0.56f).coerceIn(2.dp.toPx(), 4.dp.toPx())
            val corner = CornerRadius(barWidth / 2f, barWidth / 2f)
            val maxBarHeight = totalHeight * if (compact) 0.78f else 0.88f
            val playheadX = totalWidth * displayProgress

            bars.forEachIndexed { idx, amp ->
                val x = idx * step + (step - barWidth) / 2f
                val barCenter = x + barWidth / 2f
                val h = (amp * maxBarHeight).coerceAtLeast(4.dp.toPx())
                val top = centerY - h / 2f
                val isPlayed = barCenter <= playheadX

                drawRoundRect(
                    color = if (isPlayed) activeColor else inactiveColor,
                    topLeft = Offset(x, top),
                    size = Size(barWidth, h),
                    cornerRadius = corner
                )
            }

            // Glowing scrubber dot at active playhead
            val dotRadius = if (compact) 5.dp.toPx() else 6.5.dp.toPx()
            val clampedX = playheadX.coerceIn(dotRadius, totalWidth - dotRadius)

            drawCircle(
                color = activeColor.copy(alpha = 0.28f),
                radius = dotRadius * 2.1f,
                center = Offset(clampedX, centerY)
            )
            drawCircle(
                color = activeColor,
                radius = dotRadius,
                center = Offset(clampedX, centerY)
            )
        }
    }
}

/**
 * Signature Concentric Purple Ripple / Soundwave Artwork from the Tonal Dark specification.
 * Gently breathes when audio is playing.
 */
@Composable
fun ConcentricRippleArtwork(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ripple")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ripplePulse"
    )
    val scale = if (isPlaying) pulse else 1f
    val primary = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                shape = RoundedCornerShape(24.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.44f

            // Soft central ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = if (isPlaying) 0.28f else 0.18f),
                        primary.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * 1.15f * scale
                ),
                radius = maxR * 1.15f * scale,
                center = center
            )

            // 7 concentric acoustic ripple rings with layered alpha & stroke weight
            val ringCount = 7
            for (i in 1..ringCount) {
                val fraction = i.toFloat() / ringCount
                val radius = maxR * fraction * (0.94f + 0.06f * scale)
                val alpha = (0.72f - fraction * 0.56f).coerceIn(0.10f, 0.72f)
                val stroke = ((1.2f - fraction * 0.65f) * 3.2.dp.toPx()).coerceAtLeast(1.dp.toPx())

                // Outer soft halo
                drawCircle(
                    color = primary.copy(alpha = alpha * 0.26f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = stroke * 2.8f)
                )
                // Crisp ring stroke
                drawCircle(
                    color = primary.copy(alpha = alpha),
                    radius = radius,
                    center = center,
                    style = Stroke(width = stroke)
                )
            }

            // Inner glowing acoustic core
            drawCircle(
                color = primary.copy(alpha = 0.85f),
                radius = maxR * 0.085f * scale,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@Composable
fun SkipSecondsButton(
    isForward: Boolean,
    skipSeconds: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    IconButton(onClick = onClick, modifier = modifier) {
        when (skipSeconds) {
            10 -> Icon(
                imageVector = if (isForward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                contentDescription = if (isForward) "Forward 10s" else "Back 10s",
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
            30 -> Icon(
                imageVector = if (isForward) Icons.Rounded.Forward30 else Icons.Rounded.Replay30,
                contentDescription = if (isForward) "Forward 30s" else "Back 30s",
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
            else -> Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isForward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                    contentDescription = if (isForward) "Forward ${skipSeconds}s" else "Back ${skipSeconds}s",
                    tint = tint.copy(alpha = 0.25f),
                    modifier = Modifier.size(iconSize)
                )
                Text(
                    text = if (isForward) "+$skipSeconds" else "-$skipSeconds",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = tint
                )
            }
        }
    }
}
