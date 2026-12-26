package com.motivbot.app.ui.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.motivbot.app.R
import com.motivbot.app.domain.MessageCategoryStyle
import com.motivbot.app.domain.MessageReaction
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.ui.WellBeingViewModel
import com.motivbot.app.ui.components.DSPrimaryButton
import com.motivbot.app.ui.components.DSSecondaryButton
import com.motivbot.app.ui.components.GlassIconButton
import com.motivbot.app.ui.components.InfoNote
import com.motivbot.app.ui.components.MessageDeck
import com.motivbot.app.ui.components.MessageDeckStrings
import com.motivbot.app.ui.components.ScreenColumn
import com.motivbot.app.ui.components.ScreenScaffold
import com.motivbot.app.ui.components.SwipeTip
import com.motivbot.app.ui.components.TopBar
import com.motivbot.app.ui.components.dsAppear
import com.motivbot.app.ui.components.dsGlass
import com.motivbot.app.ui.components.pressable
import com.motivbot.app.ui.export.ExportFiles
import com.motivbot.app.ui.export.ExportOptionsSheet
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSRadius
import com.motivbot.app.ui.theme.DSSize
import com.motivbot.app.ui.theme.DSSpacing
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(viewModel: WellBeingViewModel) {
    val view = LocalView.current
    val context = LocalContext.current
    var showExportOptions by rememberSaveable { mutableStateOf(false) }
    // The download button is only on the results, not on the thank-you screen after Submit.
    val canExport = !viewModel.isCompleted && viewModel.resultSummary != null
    val reduceMotion = DS.reduceMotion

    LaunchedEffect(Unit) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
        )
    }

    ScreenScaffold(
        // Keeps the comment field above the keyboard.
        modifier = Modifier.imePadding(),
        topBar = {
            TopBar(trailing = {
                AnimatedVisibility(
                    canExport,
                    enter = fadeIn(DSMotion.soft()) + scaleIn(DSMotion.soft(), initialScale = if (reduceMotion) 1f else 0.8f),
                    exit = fadeOut(DSMotion.soft()) + scaleOut(DSMotion.soft(), targetScale = if (reduceMotion) 1f else 0.8f),
                ) {
                    GlassIconButton(Icons.Outlined.Download, stringResource(R.string.export_button)) { showExportOptions = true }
                }
            })
        },
    ) { padding ->
        ScreenColumn(Modifier.padding(padding).padding(top = DSSpacing.xs, bottom = DSSpacing.xl)) {
            AnimatedContent(
                viewModel.isCompleted,
                transitionSpec = {
                    (fadeIn(DSMotion.soft()) + scaleIn(DSMotion.soft(), initialScale = if (reduceMotion) 1f else 0.96f)) togetherWith
                        fadeOut(DSMotion.soft())
                },
                label = "result",
            ) { completed ->
                if (completed) {
                    Completion {
                        ExportFiles.removeExports(context)
                        viewModel.restartAssessment()
                    }
                } else {
                    Results(viewModel)
                }
            }
        }
    }

    if (showExportOptions) {
        val summary = viewModel.resultSummary
        if (summary == null) {
            showExportOptions = false
        } else {
            ExportOptionsSheet(summary, canShareCsv = viewModel.hasCsv, onDismiss = { showExportOptions = false })
        }
    }
}

// MARK: - Results

@Composable
private fun Results(viewModel: WellBeingViewModel) {
    val colors = DS.colors
    Column(verticalArrangement = Arrangement.spacedBy(DSSpacing.l)) {
        Column(Modifier.dsAppear(), verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
            Text(
                stringResource(R.string.result_title),
                style = DSFont.display,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.result_subtitle), style = DSFont.body, color = colors.textSecondary)
        }

        val prediction = viewModel.prediction
        if (prediction != null) {
            // First, so nobody has to swipe through the messages or export anything to see it.
            if (viewModel.elevatedRisk) SupportCard(Modifier.dsAppear(100))
            // The levels are only in the PDF / image summary, not on this screen.
            if (prediction.messages.isNotEmpty()) {
                Messages(prediction.messages, viewModel::reactToMessage, Modifier.dsAppear(200))
                CommentField(viewModel.messageComment, { viewModel.messageComment = it }, Modifier.dsAppear(275))
            }
            if (prediction.backupReason != null) {
                InfoNote(stringResource(R.string.backup_messages_note), Modifier.padding(horizontal = DSSpacing.xxs).dsAppear(325))
            }
            InfoNote(stringResource(R.string.result_disclaimer), Modifier.padding(horizontal = DSSpacing.xxs).dsAppear(350))
        }

        // Opens the post-test (SAM, then state self-esteem), which completes the session. Rating the messages and the comment stay optional.
        DSPrimaryButton(
            stringResource(R.string.continue_to_post_test),
            modifier = Modifier.dsAppear(450),
            icon = Icons.AutoMirrored.Filled.ArrowForward,
        ) { viewModel.continueToPostTest() }
    }
}

@Composable
private fun Messages(
    messages: List<PredictionResponse.Message>,
    onReact: (index: Int, reaction: MessageReaction) -> Unit,
    modifier: Modifier,
) {
    // The deck shows the messages by category; a reaction is stored under the pipeline's index.
    val order = remember(messages) { MessageCategoryStyle.orderedIndices(messages) }
    val ordered = remember(messages, order) { order.map { messages[it] } }
    // The swipe tip pops up once by itself; the info button next to the title shows it again.
    var showSwipeTip by remember { mutableStateOf(false) }
    var hasShownSwipeTip by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (hasShownSwipeTip) return@LaunchedEffect
        delay(1_200)
        hasShownSwipeTip = true
        showSwipeTip = true
        delay(5_000)
        showSwipeTip = false
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(DSSpacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
            SectionTitle(stringResource(R.string.messages_title), Modifier.weight(1f))
            SwipeTipButton(showSwipeTip, stringResource(R.string.messages_swipe_hint), stringResource(R.string.messages_swipe_info)) {
                showSwipeTip = it
            }
        }
        MessageDeck(
            ordered,
            MessageDeckStrings(
                hint = stringResource(R.string.messages_swipe_hint),
                like = stringResource(R.string.message_like),
                dislike = stringResource(R.string.message_dislike),
                doneTitle = stringResource(R.string.messages_done_title),
                doneBody = stringResource(R.string.messages_done_body),
                replay = stringResource(R.string.messages_replay),
                categoryTitle = { stringResource(it.titleRes) },
            ),
        ) { position, reaction -> onReact(order[position], reaction) }
    }
}

/** Points to people who can help when the answers suggest an elevated risk. The export shows the same text. */
@Composable
private fun SupportCard(modifier: Modifier) {
    val colors = DS.colors
    val shape = RoundedCornerShape(DSRadius.medium)
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.careSoft, shape)
            .border(1.dp, colors.care, shape)
            .padding(DSSpacing.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(DSSpacing.xs),
    ) {
        SectionTitle(stringResource(R.string.support_title))
        Text(stringResource(R.string.support_body), style = DSFont.body, color = colors.textPrimary)
    }
}

/** An optional comment on the messages as a whole; uploaded when the participant continues. */
@Composable
private fun CommentField(text: String, onChange: (String) -> Unit, modifier: Modifier) {
    val colors = DS.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(DSRadius.medium)
    val stroke by animateColorAsState(if (focused) colors.brand else colors.stroke, DSMotion.quick(), label = "stroke")
    val label = stringResource(R.string.message_comment_title)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
        SectionTitle(label)
        Text(stringResource(R.string.message_comment_hint), style = DSFont.footnote, color = colors.textSecondary)
        BasicTextField(
            value = text,
            onValueChange = onChange,
            textStyle = DSFont.body.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.brand),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp)
                        .background(colors.surface, shape)
                        .border(if (focused) 1.5.dp else 1.dp, stroke, shape)
                        .padding(DSSpacing.m),
                ) {
                    if (text.isEmpty()) {
                        Text(stringResource(R.string.message_comment_placeholder), style = DSFont.body, color = colors.textTertiary)
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun SwipeTipButton(isShown: Boolean, tip: String, label: String, onShownChange: (Boolean) -> Unit) {
    val colors = DS.colors
    val density = LocalDensity.current
    Box {
        Box(
            Modifier
                .size(DSSize.minTap)
                .pressable { onShownChange(true) }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.brand, modifier = Modifier.size(22.dp))
        }
        if (isShown) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, with(density) { (DSSize.minTap + 4.dp).roundToPx() }),
                onDismissRequest = { onShownChange(false) },
                properties = PopupProperties(focusable = false),
            ) {
                val appear = remember { Animatable(0f) }
                LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)) }
                Box(
                    Modifier
                        .padding(DSSpacing.xs)
                        .widthIn(max = 300.dp)
                        .graphicsLayer {
                            alpha = appear.value
                            scaleX = 0.9f + 0.1f * appear.value
                            scaleY = 0.9f + 0.1f * appear.value
                        }
                        .dsGlass(RoundedCornerShape(DSRadius.medium))
                        .pressable { onShownChange(false) },
                ) {
                    SwipeTip(tip)
                }
            }
        }
    }
}

// MARK: - Completion

@Composable
private fun Completion(onRestart: () -> Unit) {
    val colors = DS.colors
    val reduceMotion = DS.reduceMotion
    val bounce = remember { Animatable(if (reduceMotion) 1f else 0.6f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) bounce.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DSSpacing.l),
    ) {
        Spacer(Modifier.height(DSSpacing.xxl))
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
                .background(colors.steadySoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Eco, contentDescription = null, tint = colors.steady, modifier = Modifier.size(44.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(DSSpacing.s)) {
            Text(
                stringResource(R.string.completion_title),
                style = DSFont.display,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.completion_message),
                style = DSFont.body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
        DSSecondaryButton(stringResource(R.string.restart_button), icon = Icons.Filled.Replay, onClick = onRestart)
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = DSFont.heading,
        color = DS.colors.textPrimary,
        modifier = modifier.semantics { heading() },
    )
}
