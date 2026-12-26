package com.motivbot.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.motivbot.app.domain.SamDimension
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSRadius
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// The Self-Assessment Manikin (Bradley & Lang 1994), drawn in code so it follows the theme and stays sharp.

// MARK: - Manikin

/**
 * The figure is drawn on a 100 × 116 grid: head on top, arms with hands pointing down, feet pointing out.
 * The head is larger than on the paper test so the face can be read on a phone.
 */
private const val GRID_WIDTH = 100f
private const val GRID_HEIGHT = 116f

/** Body outline, clockwise from the neck. Symmetric around x = 50. */
private val BODY: List<Offset> = run {
    val left = listOf(
        Offset(44f, 40f), Offset(44f, 46f), // neck to shoulder
        Offset(14f, 46f), Offset(14f, 70f), Offset(23f, 70f), Offset(23f, 58f), // arm and hand
        Offset(32f, 58f), Offset(32f, 82f), // waist
        Offset(25f, 82f), Offset(25f, 104f), // hip and leg
        Offset(15f, 104f), Offset(15f, 113f), Offset(46f, 113f), // foot
        Offset(46f, 96f), // inner leg
    )
    left + left.reversed().map { Offset(GRID_WIDTH - it.x, it.y) }
}

/** Figure size on the dominance scale at 1, 3, 5, 7 and 9: a small figure has little control. */
private val DOMINANCE_SIZES = listOf(0.36f, 0.52f, 0.68f, 0.84f, 1f)

/** Mouth curve on the valence scale at 1, 3, 5, 7 and 9: from a frown to a broad smile. */
private val VALENCE_MOUTHS = listOf(-1f, -0.55f, 0f, 0.55f, 1f)

/**
 * One SAM figure. [value] is 1, 3, 5, 7 or 9. Each scale changes one thing only, as on the paper test:
 * - valence: the face, from a frown (very unhappy) to a broad smile (very happy);
 * - arousal: the burst in the belly, from a dot with sleepy eyes (very calm) to an explosion (very excited);
 * - dominance: the size of the figure, from tiny (no control) to filling its frame (complete control).
 */
@Composable
fun SamManikin(dimension: SamDimension, value: Int, line: Color, fill: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawManikin(dimension, value, line, fill) }
}

private fun DrawScope.drawManikin(dimension: SamDimension, value: Int, line: Color, fill: Color) {
    val level = ((value - 1) / 2).coerceIn(0, 4)
    val figureSize = if (dimension == SamDimension.Dominance) DOMINANCE_SIZES[level] else 1f
    val unit = min(size.width / GRID_WIDTH, size.height / GRID_HEIGHT) * figureSize
    val originX = center.x - GRID_WIDTH / 2 * unit
    val originY = center.y - GRID_HEIGHT / 2 * unit
    fun p(x: Float, y: Float) = Offset(originX + x * unit, originY + y * unit)

    // Lines get thinner with the figure on the dominance scale, as on the paper test.
    val strokeWidth = 1.6.dp.toPx() * if (dimension == SamDimension.Dominance) 0.55f + 0.45f * figureSize else 1f
    val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

    if (dimension == SamDimension.Arousal) drawMotionLines(level, line, strokeWidth, ::p)

    val body = Path().apply {
        BODY.forEachIndexed { index, point ->
            val target = p(point.x, point.y)
            if (index == 0) moveTo(target.x, target.y) else lineTo(target.x, target.y)
        }
        close()
    }
    drawPath(body, fill)
    drawPath(body, line, style = stroke)

    if (dimension == SamDimension.Arousal) drawBurst(level, line, fill, stroke, ::p)

    // Head: the hair frames the face, which comes down below it to the neck.
    val hair = roundedRect(p(30f, 2f), p(70f, 36f), 4f * unit)
    drawPath(hair, fill)
    drawPath(hair, line, style = stroke)
    val face = roundedRect(p(35f, 10f), p(65f, 42f), 3f * unit)
    drawPath(face, fill)
    drawPath(face, line, style = stroke)

    drawFace(dimension, level, line, strokeWidth, unit, ::p)
}

private fun roundedRect(topLeft: Offset, bottomRight: Offset, radius: Float) = Path().apply {
    addRoundRect(RoundRect(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y, CornerRadius(radius)))
}

private fun DrawScope.drawFace(
    dimension: SamDimension,
    level: Int,
    line: Color,
    strokeWidth: Float,
    unit: Float,
    p: (Float, Float) -> Offset,
) {
    val featureStroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val eyeRadius = 2.1f * unit

    // Eyes. Arousal: closed (sleepy) at 1, wide open at 9. Elsewhere plain dots.
    when {
        dimension == SamDimension.Arousal && level == 0 -> {
            drawLine(line, p(40.5f, 22f), p(46f, 22f), strokeWidth, StrokeCap.Round)
            drawLine(line, p(54f, 22f), p(59.5f, 22f), strokeWidth, StrokeCap.Round)
        }
        else -> {
            val radius = if (dimension == SamDimension.Arousal && level == 4) eyeRadius * 1.4f else eyeRadius
            drawCircle(line, radius, p(43.5f, 22f))
            drawCircle(line, radius, p(56.5f, 22f))
        }
    }

    when (dimension) {
        SamDimension.Valence -> {
            val curve = VALENCE_MOUTHS[level]
            // Sad brows, inner ends raised, on the two unhappy faces.
            if (curve < 0f) {
                val lift = if (level == 0) 3.2f else 2f
                drawLine(line, p(39.5f, 17.5f), p(46f, 17.5f - lift), strokeWidth, StrokeCap.Round)
                drawLine(line, p(60.5f, 17.5f), p(54f, 17.5f - lift), strokeWidth, StrokeCap.Round)
            }
            val y = if (curve < 0f) 35f else 31f
            val mouth = Path().apply {
                val start = p(42f, y)
                val end = p(58f, y)
                val control = p(50f, y + 9f * curve)
                moveTo(start.x, start.y)
                quadraticTo(control.x, control.y, end.x, end.y)
            }
            if (level == 4) {
                // A broad, open smile.
                mouth.close()
                drawPath(mouth, line)
            } else {
                drawPath(mouth, line, style = featureStroke)
            }
        }
        SamDimension.Arousal -> {
            if (level == 4) {
                drawCircle(line, 2.8f * unit, p(50f, 33.5f), style = featureStroke)
            } else {
                drawLine(line, p(45f, 33.5f), p(55f, 33.5f), strokeWidth, StrokeCap.Round)
            }
        }
        SamDimension.Dominance -> drawLine(line, p(44.5f, 33.5f), p(55.5f, 33.5f), strokeWidth, StrokeCap.Round)
    }
}

/** The burst in the belly: a dot when calm, growing into an explosion that breaks out of the body. */
private fun DrawScope.drawBurst(level: Int, line: Color, fill: Color, stroke: Stroke, p: (Float, Float) -> Offset) {
    val center = p(50f, 72f)
    if (level == 0) {
        val dot = p(52f, 72f).x - center.x
        drawCircle(line, dot, center)
        return
    }
    // Points, outer and inner radius in grid units at 3, 5, 7 and 9.
    val (points, outer, inner) = when (level) {
        1 -> Triple(6, 6.5f, 3f)
        2 -> Triple(8, 11f, 5f)
        3 -> Triple(9, 17f, 7.5f)
        else -> Triple(11, 30f, 11f)
    }
    // Uneven spikes, so it reads as a burst rather than a star.
    val jitter = listOf(1f, 0.78f, 0.94f, 0.7f, 1f, 0.84f, 0.9f, 0.74f, 0.98f, 0.8f, 0.92f)
    val scale = p(51f, 0f).x - p(50f, 0f).x
    val path = Path()
    for (index in 0 until points * 2) {
        val angle = -PI / 2 + index * PI / points
        val radius = if (index % 2 == 0) outer * jitter[(index / 2) % jitter.size] else inner
        val x = center.x + (cos(angle) * radius * scale).toFloat()
        val y = center.y + (sin(angle) * radius * scale).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, fill)
    drawPath(path, line, style = stroke)
}

/** Short strokes around the figure at 7 and 9, as if it were shaking. */
private fun DrawScope.drawMotionLines(level: Int, line: Color, strokeWidth: Float, p: (Float, Float) -> Offset) {
    if (level < 3) return
    val marks = buildList {
        add(listOf(6f, 36f, 10f, 41f))
        add(listOf(5f, 78f, 10f, 81f))
        if (level == 4) {
            add(listOf(21f, 4f, 25f, 9f))
            add(listOf(3f, 58f, 8f, 58f))
            add(listOf(7f, 96f, 11f, 100f))
        }
    }
    for ((x1, y1, x2, y2) in marks) {
        drawLine(line, p(x1, y1), p(x2, y2), strokeWidth, StrokeCap.Round)
        drawLine(line, p(GRID_WIDTH - x1, y1), p(GRID_WIDTH - x2, y2), strokeWidth, StrokeCap.Round)
    }
}

// MARK: - Scale

/**
 * One SAM scale: the five figures above a nine-point rail, as in the paper test. Tapping a figure picks
 * its point (1, 3, 5, 7 or 9); tapping or dragging along the rail picks any point, the even ones included.
 * The scale runs from the start edge, so 1 is on the right in Persian.
 *
 * [onSettle] follows a choice the participant has finished making: a tap, or the end of a drag. It is not
 * called while a drag is still going, nor for TalkBack's slider adjustments.
 */
@Composable
fun SamScale(
    dimension: SamDimension,
    value: Int?,
    numberText: (Int) -> String,
    pointLabel: (Int) -> String,
    /** What TalkBack says for the rail before a point is chosen. */
    noSelection: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSettle: () -> Unit = {},
) {
    val colors = DS.colors
    val view = LocalView.current
    val rtl = DS.isRtl
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnSettle by rememberUpdatedState(onSettle)
    var lastValue by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != null && value != lastValue) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        lastValue = value
    }

    Column(modifier.fillMaxWidth()) {
        // Figures: five equal slots, so their centres sit above 1, 3, 5, 7 and 9 on the rail.
        Row(Modifier.fillMaxWidth()) {
            SamDimension.FIGURE_VALUES.forEach { figureValue ->
                val isSelected = value == figureValue
                // An even point lies between two figures; both are marked lightly.
                val isNeighbour = value != null && value % 2 == 0 && (figureValue == value - 1 || figureValue == value + 1)
                val tileShape = RoundedCornerShape(DSRadius.small)
                val tileFill by animateColorAsState(if (isSelected) colors.brandSoft else colors.surfaceMuted, DSMotion.quick(), label = "tile")
                val tileStroke by animateColorAsState(
                    when {
                        isSelected -> colors.brand
                        isNeighbour -> colors.brand.copy(alpha = 0.45f)
                        else -> colors.stroke
                    },
                    DSMotion.quick(),
                    label = "tileStroke",
                )
                val figureLine by animateColorAsState(if (isSelected) colors.brand else colors.textPrimary, DSMotion.quick(), label = "line")
                val label = pointLabel(figureValue)
                Box(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 3.dp)
                        .aspectRatio(GRID_WIDTH / GRID_HEIGHT)
                        .background(tileFill, tileShape)
                        .border(if (isSelected) 2.dp else 1.dp, tileStroke, tileShape)
                        .pressable(role = Role.RadioButton, pressedScale = 0.95f) {
                            currentOnSelect(figureValue)
                            currentOnSettle()
                        }
                        .semantics {
                            contentDescription = label
                            selected = isSelected
                        }
                        .padding(3.dp),
                ) {
                    SamManikin(dimension, figureValue, figureLine, colors.surface, Modifier.fillMaxSize())
                }
            }
        }

        SamRail(value, rtl, numberText, pointLabel, noSelection, onSelect = { currentOnSelect(it) }, onSettle = { currentOnSettle() })
    }
}

/** Nine points, 1 to 9; point n sits at n/10 of the width. */
@Composable
private fun SamRail(
    value: Int?,
    rtl: Boolean,
    numberText: (Int) -> String,
    pointLabel: (Int) -> String,
    noSelection: String,
    onSelect: (Int) -> Unit,
    onSettle: () -> Unit,
) {
    val colors = DS.colors
    val knob by animateFloatAsState((value ?: 5).toFloat(), DSMotion.soft(), label = "knob")
    val knobAlpha by animateFloatAsState(if (value == null) 0f else 1f, DSMotion.quick(), label = "knobAlpha")

    fun pointAt(x: Float, width: Float): Int {
        val fromStart = if (rtl) width - x else x
        return (fromStart / width * 10f).roundToInt().coerceIn(SamDimension.SCALE.first, SamDimension.SCALE.last)
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        Column {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .pointerInput(rtl) {
                        detectTapGestures {
                            onSelect(pointAt(it.x, size.width.toFloat()))
                            onSettle()
                        }
                    }
                    .pointerInput(rtl) {
                        detectHorizontalDragGestures(
                            onDragStart = { onSelect(pointAt(it.x, size.width.toFloat())) },
                            onDragEnd = onSettle,
                        ) { change, _ -> onSelect(pointAt(change.position.x, size.width.toFloat())) }
                    }
                    // TalkBack reads and changes it like a slider; the figures above are buttons.
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo((value ?: 1).toFloat(), 1f..9f, steps = 7)
                        stateDescription = value?.let(pointLabel) ?: noSelection
                        setProgress { target ->
                            val point = target.roundToInt().coerceIn(SamDimension.SCALE.first, SamDimension.SCALE.last)
                            onSelect(point)
                            true
                        }
                    },
            ) {
                fun x(point: Float): Float = (point / 10f * size.width).let { if (rtl) size.width - it else it }
                val y = size.height / 2
                drawLine(colors.stroke, Offset(x(1f), y), Offset(x(9f), y), 2.dp.toPx(), StrokeCap.Round)
                for (point in SamDimension.SCALE) {
                    val radius = (if (point % 2 == 1) 5.5.dp else 3.5.dp).toPx()
                    drawCircle(colors.surface, radius, Offset(x(point.toFloat()), y))
                    drawCircle(colors.textTertiary, radius, Offset(x(point.toFloat()), y), style = Stroke(1.5.dp.toPx()))
                }
                if (knobAlpha > 0f) {
                    drawCircle(colors.brand.copy(alpha = 0.18f * knobAlpha), 16.dp.toPx(), Offset(x(knob), y))
                    drawCircle(colors.brand.copy(alpha = knobAlpha), 9.dp.toPx(), Offset(x(knob), y))
                }
            }
            // Numbers under the points. offset() follows the layout direction, so they mirror with the rail.
            Box(Modifier.fillMaxWidth().height(20.dp).clearAndSetSemantics {}) {
                for (point in SamDimension.SCALE) {
                    val isSelected = point == value
                    Text(
                        numberText(point),
                        style = DSFont.caption.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal),
                        color = if (isSelected) colors.brand else colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .width(width / 10)
                            .offset(x = width * point / 10 - width / 20)
                            .align(Alignment.TopStart),
                    )
                }
            }
        }
    }
}

/** The two ends of a scale under the rail, e.g. "Very unhappy" at 1 and "Very happy" at 9. */
@Composable
fun SamScaleEnds(start: String, end: String, modifier: Modifier = Modifier) {
    val colors = DS.colors
    Row(modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(start, style = DSFont.caption, color = colors.textSecondary, modifier = Modifier.weight(1f))
        Text(end, style = DSFont.caption, color = colors.textSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}
