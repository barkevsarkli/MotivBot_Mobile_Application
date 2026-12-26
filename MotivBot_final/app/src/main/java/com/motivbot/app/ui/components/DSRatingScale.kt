package com.motivbot.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSRadius
import com.motivbot.app.ui.theme.DSSize
import com.motivbot.app.ui.theme.DSSpacing

/**
 * A row of numbered points, e.g. 1 to 7 for an agreement scale, with the labels of the first, middle and
 * last point underneath. Tapping a point picks it. The row runs from the start edge, so 1 is on the right
 * in Persian, as on the SAM rail.
 */
@Composable
fun RatingScale(
    points: IntRange,
    value: Int?,
    numberText: (Int) -> String,
    /** What TalkBack says for a point, e.g. "4 · Neither agree nor disagree". */
    pointLabel: (Int) -> String,
    startLabel: String,
    middleLabel: String,
    endLabel: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DS.colors
    val view = LocalView.current
    val currentOnSelect by rememberUpdatedState(onSelect)
    var lastValue by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != null && value != lastValue) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        lastValue = value
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (point in points) {
                val isSelected = point == value
                val shape = RoundedCornerShape(DSRadius.small)
                val fill by animateColorAsState(if (isSelected) colors.brand else colors.surfaceMuted, DSMotion.quick(), label = "fill")
                val stroke by animateColorAsState(if (isSelected) colors.brand else colors.stroke, DSMotion.quick(), label = "stroke")
                val label = pointLabel(point)
                Box(
                    Modifier
                        .weight(1f)
                        .height(DSSize.answerOptionMinHeight)
                        .background(fill, shape)
                        .border(if (isSelected) 2.dp else 1.dp, stroke, shape)
                        .pressable(role = Role.RadioButton, pressedScale = 0.94f) { currentOnSelect(point) }
                        .semantics {
                            contentDescription = label
                            selected = isSelected
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        numberText(point),
                        style = DSFont.heading.copy(fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold),
                        color = if (isSelected) colors.onBrand else colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
        // The labels of the first, middle and last point, each under its third of the row.
        Row(
            Modifier.fillMaxWidth().clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs),
        ) {
            Text(startLabel, style = DSFont.caption, color = colors.textSecondary, modifier = Modifier.weight(1f))
            Text(middleLabel, style = DSFont.caption, color = colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(endLabel, style = DSFont.caption, color = colors.textSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}
