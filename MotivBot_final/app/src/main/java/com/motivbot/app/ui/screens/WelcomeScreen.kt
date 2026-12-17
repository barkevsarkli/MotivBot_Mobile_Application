package com.motivbot.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.motivbot.app.R
import com.motivbot.app.domain.DailyLimit
import com.motivbot.app.ui.LocalizationManager
import com.motivbot.app.ui.components.BottomActionBar
import com.motivbot.app.ui.components.DSPrimaryButton
import com.motivbot.app.ui.components.LanguagePicker
import com.motivbot.app.ui.components.ScreenColumn
import com.motivbot.app.ui.components.ScreenScaffold
import com.motivbot.app.ui.components.TopBar
import com.motivbot.app.ui.components.dsAppear
import com.motivbot.app.ui.components.dsCard
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSRadius
import com.motivbot.app.ui.theme.DSSpacing

/**
 * The first screen: what MotivBot is, what to expect, the language choice (the only place it can change)
 * and the consent to store the results, which Start needs.
 */
@Composable
fun WelcomeScreen(
    localization: LocalizationManager,
    consented: Boolean,
    onConsentChange: (Boolean) -> Unit,
    /** How many more analyses this phone may run today; at 0 the assessment cannot start. */
    analysesLeftToday: Int,
    onStart: () -> Unit,
) {
    val isOverForToday = analysesLeftToday == 0
    ScreenScaffold(
        topBar = { TopBar() },
        bottomBar = {
            BottomActionBar(Modifier.dsAppear(400)) {
                // The consent card can be below the fold; say why Start is disabled.
                if (isOverForToday || !consented) {
                    Text(
                        if (isOverForToday) {
                            stringResource(R.string.welcome_daily_limit_reached, DailyLimit.ANALYSES_PER_DAY)
                        } else {
                            stringResource(R.string.consent_required_hint)
                        },
                        style = DSFont.caption,
                        color = DS.colors.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DSPrimaryButton(
                    stringResource(R.string.welcome_start),
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    enabled = consented && !isOverForToday,
                    onClick = onStart,
                )
            }
        },
    ) { padding ->
        ScreenColumn(Modifier.padding(padding).padding(vertical = DSSpacing.l), spacing = DSSpacing.xl) {
            Header(Modifier.dsAppear())
            Expectations(analysesLeftToday, Modifier.dsAppear(100))
            LanguageSection(localization, Modifier.dsAppear(200))
            ConsentSection(consented, onConsentChange, Modifier.dsAppear(300))
        }
    }
}

@Composable
private fun Header(modifier: Modifier) {
    val colors = DS.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(DSSpacing.s)) {
        Box(
            Modifier.size(64.dp).background(colors.brandSoft, RoundedCornerShape(DSRadius.medium + 4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Eco, contentDescription = null, tint = colors.brand, modifier = Modifier.size(34.dp))
        }
        Text(
            stringResource(R.string.app_title),
            style = DSFont.display,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.welcome_tagline), style = DSFont.body, color = colors.textSecondary)
    }
}

@Composable
private fun Expectations(analysesLeftToday: Int, modifier: Modifier) {
    val colors = DS.colors
    Column(modifier.dsCard(), verticalArrangement = Arrangement.spacedBy(DSSpacing.m)) {
        Text(
            stringResource(R.string.welcome_expect_title),
            style = DSFont.heading,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        ExpectationRow(Icons.Outlined.Schedule, stringResource(R.string.welcome_expect_time))
        ExpectationRow(Icons.AutoMirrored.Outlined.Chat, stringResource(R.string.welcome_expect_steps))
        ExpectationRow(
            Icons.Outlined.EventAvailable,
            stringResource(R.string.welcome_daily_allowance, DailyLimit.ANALYSES_PER_DAY, analysesLeftToday),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.stroke))
        Row(horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.welcome_not_diagnosis), style = DSFont.callout, color = colors.textSecondary)
        }
    }
}

@Composable
private fun ExpectationRow(icon: ImageVector, text: String) {
    val colors = DS.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(DSSpacing.s),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Icon(icon, contentDescription = null, tint = colors.brand, modifier = Modifier.padding(top = 1.dp).size(22.dp))
        Text(text, style = DSFont.body, color = colors.textPrimary)
    }
}

@Composable
private fun LanguageSection(localization: LocalizationManager, modifier: Modifier) {
    val colors = DS.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
        Text(
            stringResource(R.string.welcome_language_label),
            style = DSFont.label,
            color = colors.textSecondary,
            modifier = Modifier.semantics { heading() },
        )
        LanguagePicker(localization)
        Text(stringResource(R.string.welcome_language_hint), style = DSFont.footnote, color = colors.textSecondary)
    }
}

@Composable
private fun ConsentSection(consented: Boolean, onConsentChange: (Boolean) -> Unit, modifier: Modifier) {
    val colors = DS.colors
    Column(modifier.dsCard(), verticalArrangement = Arrangement.spacedBy(DSSpacing.m)) {
        Text(
            stringResource(R.string.consent_title),
            style = DSFont.heading,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.consent_body), style = DSFont.callout, color = colors.textSecondary)
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .toggleable(value = consented, role = Role.Checkbox, onValueChange = onConsentChange),
            horizontalArrangement = Arrangement.spacedBy(DSSpacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsentCheckbox(consented)
            Text(stringResource(R.string.consent_agree), style = DSFont.body, color = colors.textPrimary, modifier = Modifier.weight(1f))
        }
    }
}

/** A square check, unlike the round radio indicator of the answer rows. */
@Composable
private fun ConsentCheckbox(checked: Boolean) {
    val colors = DS.colors
    val shape = RoundedCornerShape(7.dp)
    val fill by animateColorAsState(if (checked) colors.brand else colors.surface, DSMotion.quick(), label = "fill")
    val stroke by animateColorAsState(if (checked) colors.brand else colors.textTertiary, DSMotion.quick(), label = "stroke")
    val strokeWidth by animateDpAsState(if (checked) 0.dp else 2.dp, DSMotion.quick(), label = "width")
    Box(
        Modifier.size(26.dp).background(fill, shape).border(strokeWidth, stroke, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onBrand, modifier = Modifier.size(18.dp))
    }
}
