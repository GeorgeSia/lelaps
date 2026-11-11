package eu.lelaps.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.lelaps.core.common.RiskLevel
import eu.lelaps.core.ui.theme.LelapsTheme

/**
 * Security score as a ring: one slice per protection area, colored by its level.
 * The number in the middle is the score. Screen readers hear [description] only.
 */
@Composable
fun ScoreRing(
    score: Int,
    segments: List<RiskLevel>,
    caption: String,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp,
    thickness: Dp = 16.dp,
) {
    val risk = LelapsTheme.risk
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progress = remember { Animatable(0f) }
    LaunchedEffect(segments) { progress.animateTo(1f, tween(durationMillis = 700)) }
    Box(
        modifier.size(size).clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = thickness.toPx()
            val inset = stroke / 2
            val arcSize =
                androidx.compose.ui.geometry
                    .Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft =
                androidx.compose.ui.geometry
                    .Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            if (segments.isEmpty()) return@Canvas
            val each = 360f / segments.size
            val gap = if (segments.size > 1) GAP_DEGREES else 0f
            segments.forEachIndexed { i, level ->
                drawArc(
                    color = risk.main(level),
                    startAngle = START_ANGLE + i * each + gap / 2,
                    sweepAngle = (each - gap) * progress.value,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                score.toString(),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(caption, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private const val START_ANGLE = -90f
private const val GAP_DEGREES = 4f
