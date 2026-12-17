package com.motivbot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.motivbot.app.R
import com.motivbot.app.domain.SamAnswers
import com.motivbot.app.domain.SamDimension
import com.motivbot.app.domain.SelfEsteemAnswers
import com.motivbot.app.domain.SelfEsteemItem
import com.motivbot.app.domain.StateTestStep
import com.motivbot.app.domain.TestPhase
import com.motivbot.app.ui.components.BottomActionBar
import com.motivbot.app.ui.components.DSPrimaryButton
import com.motivbot.app.ui.components.GlassIconButton
import com.motivbot.app.ui.components.RatingScale
import com.motivbot.app.ui.components.SamScale
import com.motivbot.app.ui.components.SamScaleEnds
import com.motivbot.app.ui.components.ScreenColumn
import com.motivbot.app.ui.components.ScreenScaffold
import com.motivbot.app.ui.components.SegmentedProgressBar
import com.motivbot.app.ui.components.TopBar
import com.motivbot.app.ui.components.dsAppear
import com.motivbot.app.ui.components.dsCard
import com.motivbot.app.ui.localizedNumber
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSSpacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The pre-test or post-test, one question per page: the three SAM scales (valence, arousal, dominance),
 * then the six state self-esteem items. [TestPhase.Pre] comes after the welcome screen, before the
 * emotion text; [TestPhase.Post] after the messages, and it completes the session. Back on the first
 * page calls [onExit] when [canExit] is true.
 *
 * As in the questionnaire, an answer moves on to the next page by itself after a short pause. The last
 * page waits for the button, since it leaves the test.
 */
@Composable
fun StateTestScreen(
    phase: TestPhase,
    sam: SamAnswers,
    selfEsteem: SelfEsteemAnswers,
    canExit: Boolean,
    onRateSam: (SamDimension, Int) -> Unit,
    onRateSelfEsteem: (SelfEsteemItem, Int) -> Unit,
    onExit: () -> Unit,
    onFinish: () -> Unit,
) {
    val steps = StateTestStep.ALL
    val reduceMotion = DS.reduceMotion
    fun answer(step: StateTestStep): Int? = when (step) {
        is StateTestStep.Sam -> sam[step.dimension]
        is StateTestStep.SelfEsteem -> selfEsteem[step.item]
    }

    // Opens on the first unanswered page; coming back from the emotion text opens the last one.
    var index by rememberSaveable {
        mutableIntStateOf(steps.indexOfFirst { answer(it) == null }.takeIf { it >= 0 } ?: steps.lastIndex)
    }
    var isNavigatingBack by remember { mutableStateOf(false) }
    val step = steps[index]
    val isLast = index == steps.lastIndex
    val canGoBack = index > 0 || canExit

    // The pending move to the next page; cancelled when the participant acts first.
    val scope = rememberCoroutineScope()
    var advanceJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { advanceJob?.cancel() } }

    fun goBack() {
        advanceJob?.cancel()
        if (index > 0) {
            isNavigatingBack = true
            index -= 1
        } else if (canExit) {
            onExit()
        }
    }

    fun advance() {
        advanceJob?.cancel()
        if (answer(step) == null) return
        if (isLast) {
            onFinish()
        } else {
            isNavigatingBack = false
            index += 1
        }
    }

    /** Called once an answer on page [from] is made; moves on after a short pause unless [from] is the last page. */
    fun answered(from: Int) {
        advanceJob?.cancel()
        if (from != index || from >= steps.lastIndex) return
        advanceJob = scope.launch {
            delay(DSMotion.AUTO_ADVANCE_DELAY_MILLIS)
            if (index == from) {
                isNavigatingBack = false
                index = from + 1
            }
        }
    }

    BackHandler(enabled = canGoBack) { goBack() }

    ScreenScaffold(
        topBar = { Header(index, steps.map { answer(it) != null }, canGoBack, ::goBack) },
        bottomBar = {
            BottomActionBar {
                val finishesSession = isLast && phase == TestPhase.Post
                DSPrimaryButton(
                    stringResource(if (finishesSession) R.string.complete_session else R.string.next_button),
                    icon = if (finishesSession) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                    enabled = answer(step) != null,
                ) { advance() }
            }
        },
    ) { padding ->
        ScreenColumn(Modifier.padding(padding).padding(top = DSSpacing.xs, bottom = DSSpacing.l)) {
            Intro(phase, steps, index, Modifier.dsAppear())
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(DSMotion.standard()) togetherWith fadeOut(DSMotion.standard())
                    } else {
                        val direction = if (isNavigatingBack) SlideDirection.End else SlideDirection.Start
                        (slideIntoContainer(direction, DSMotion.standard()) + fadeIn(DSMotion.standard())) togetherWith
                            (slideOutOfContainer(direction, DSMotion.standard()) + fadeOut(DSMotion.standard()))
                    }
                },
                label = "stateTestStep",
            ) { target ->
                when (val targetStep = steps[target]) {
                    is StateTestStep.Sam -> SamCard(
                        targetStep.dimension,
                        sam[targetStep.dimension],
                        Modifier.dsAppear(100),
                        onSettle = { answered(target) },
                    ) { onRateSam(targetStep.dimension, it) }
                    is StateTestStep.SelfEsteem -> SelfEsteemCard(targetStep.item, selfEsteem[targetStep.item], Modifier.dsAppear(100)) {
                        onRateSelfEsteem(targetStep.item, it)
                        answered(target)
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(index: Int, answered: List<Boolean>, canGoBack: Boolean, onBack: () -> Unit) {
    val colors = DS.colors
    val count = answered.size
    Column {
        TopBar(leading = {
            AnimatedVisibility(canGoBack, enter = fadeIn(DSMotion.standard()), exit = fadeOut(DSMotion.standard())) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back_button), onClick = onBack)
            }
        })
        ScreenColumn(Modifier.padding(bottom = DSSpacing.s), spacing = DSSpacing.xs) {
            Text(
                stringResource(R.string.question_progress, localizedNumber(index + 1), localizedNumber(count)),
                style = DSFont.label,
                color = colors.brand,
            )
            SegmentedProgressBar(
                weights = List(count) { 1 },
                fractions = answered.map { if (it) 1.0 else 0.0 },
                label = stringResource(R.string.progress_label),
                value = stringResource(R.string.overall_progress_value, localizedNumber(answered.count { it }), localizedNumber(count)),
            )
        }
    }
}

/**
 * The title on every page. The instructions only on the first page of each part: the SAM scales, then
 * the self-esteem items, which are answered differently.
 */
@Composable
private fun Intro(phase: TestPhase, steps: List<StateTestStep>, index: Int, modifier: Modifier) {
    val colors = DS.colors
    val title = when (phase) {
        TestPhase.Pre -> R.string.sam_pre_title
        TestPhase.Post -> R.string.sam_post_title
    }
    val body = when {
        index == 0 -> when (phase) {
            TestPhase.Pre -> R.string.sam_pre_body
            TestPhase.Post -> R.string.sam_post_body
        }
        index == steps.indexOfFirst { it is StateTestStep.SelfEsteem } -> R.string.sse_body
        else -> null
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
        Text(
            stringResource(title),
            style = if (body != null) DSFont.display else DSFont.label,
            color = if (body != null) colors.textPrimary else colors.textSecondary,
            modifier = Modifier.semantics { heading() },
        )
        AnimatedContent(
            targetState = body,
            transitionSpec = { fadeIn(DSMotion.standard()) togetherWith fadeOut(DSMotion.standard()) },
            label = "stateTestIntro",
        ) { text ->
            if (text != null) Text(stringResource(text), style = DSFont.body, color = colors.textSecondary)
        }
    }
}

@Composable
private fun SamCard(dimension: SamDimension, value: Int?, modifier: Modifier, onSettle: () -> Unit, onSelect: (Int) -> Unit) {
    val colors = DS.colors
    val numbers = SamDimension.SCALE.associateWith { localizedNumber(it) }
    val anchors = SamDimension.FIGURE_VALUES.associateWith { stringResource(dimension.anchorRes(it)!!) }
    // An even point is named after the two figures it lies between.
    val labels = SamDimension.SCALE.associateWith { point ->
        anchors[point] ?: stringResource(R.string.sam_between, anchors.getValue(point - 1), anchors.getValue(point + 1))
    }
    fun pointLabel(point: Int) = "${numbers.getValue(point)} · ${labels.getValue(point)}"

    Column(modifier.dsCard(padding = DSSpacing.m), verticalArrangement = Arrangement.spacedBy(DSSpacing.m)) {
        Column(verticalArrangement = Arrangement.spacedBy(DSSpacing.xxs)) {
            Text(stringResource(dimension.titleRes), style = DSFont.label, color = colors.brand)
            Text(
                stringResource(dimension.questionRes),
                style = DSFont.title,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
            SamScale(
                dimension = dimension,
                value = value,
                numberText = { numbers.getValue(it) },
                pointLabel = ::pointLabel,
                noSelection = stringResource(R.string.sam_no_selection),
                onSelect = onSelect,
                onSettle = onSettle,
            )
            SamScaleEnds(anchors.getValue(1), anchors.getValue(9))
        }
        // The choice in words, so the even points between two figures are clear too.
        Selection(if (value == null) null else pointLabel(value), stringResource(R.string.sam_hint))
    }
}

/** One state self-esteem item: the statement, then how much the participant agrees, 1 to 7. */
@Composable
private fun SelfEsteemCard(item: SelfEsteemItem, value: Int?, modifier: Modifier, onSelect: (Int) -> Unit) {
    val colors = DS.colors
    val points = SelfEsteemItem.SCALE
    val numbers = points.associateWith { localizedNumber(it) }
    val anchors = SelfEsteemItem.ANCHOR_VALUES.associateWith { stringResource(SelfEsteemItem.anchorRes(it)!!) }
    // Only 1, 4 and 7 have a label on the form; the points in between are named after their neighbours.
    val labels = points.associateWith { point ->
        anchors[point] ?: run {
            val below = SelfEsteemItem.ANCHOR_VALUES.last { it < point }
            val above = SelfEsteemItem.ANCHOR_VALUES.first { it > point }
            stringResource(R.string.sam_between, anchors.getValue(below), anchors.getValue(above))
        }
    }
    fun pointLabel(point: Int) = "${numbers.getValue(point)} · ${labels.getValue(point)}"

    Column(modifier.dsCard(padding = DSSpacing.m), verticalArrangement = Arrangement.spacedBy(DSSpacing.m)) {
        Column(verticalArrangement = Arrangement.spacedBy(DSSpacing.xxs)) {
            Text(stringResource(R.string.sse_title), style = DSFont.label, color = colors.brand)
            Text(
                stringResource(item.textRes),
                style = DSFont.title,
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
        }
        RatingScale(
            points = points,
            value = value,
            numberText = { numbers.getValue(it) },
            pointLabel = ::pointLabel,
            startLabel = anchors.getValue(points.first),
            middleLabel = anchors.getValue(4),
            endLabel = anchors.getValue(points.last),
            onSelect = onSelect,
        )
        Selection(if (value == null) null else pointLabel(value), stringResource(R.string.sse_hint))
    }
}

/** The choice in words under the scale, or a hint before anything is chosen. */
@Composable
private fun Selection(choice: String?, hint: String) {
    val colors = DS.colors
    Text(
        choice ?: hint,
        style = if (choice == null) DSFont.footnote else DSFont.heading,
        color = if (choice == null) colors.textSecondary else colors.brand,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
}
