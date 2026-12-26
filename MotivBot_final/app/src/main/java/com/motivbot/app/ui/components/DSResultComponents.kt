package com.motivbot.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.motivbot.app.domain.Level
import com.motivbot.app.domain.MessageCategoryStyle
import com.motivbot.app.domain.MessageReaction
import com.motivbot.app.domain.PredictionResponse
import com.motivbot.app.domain.WellBeingDimension
import com.motivbot.app.ui.theme.DS
import com.motivbot.app.ui.theme.DSColors
import com.motivbot.app.ui.theme.DSFont
import com.motivbot.app.ui.theme.DSMotion
import com.motivbot.app.ui.theme.DSRadius
import com.motivbot.app.ui.theme.DSSize
import com.motivbot.app.ui.theme.DSSpacing
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

// Port of DSResultComponents.swift.

// MARK: - Colours and icons

fun WellBeingDimension.Tone.color(colors: DSColors): Color = when (this) {
    WellBeingDimension.Tone.Steady -> colors.steady
    WellBeingDimension.Tone.Gentle -> colors.gentle
    WellBeingDimension.Tone.Care -> colors.care
}

val WellBeingDimension.icon: ImageVector
    get() = when (this) {
        WellBeingDimension.Anxiety -> Icons.Outlined.Umbrella
        WellBeingDimension.Depression -> Icons.Outlined.WbTwilight
        WellBeingDimension.SelfEsteem -> Icons.Outlined.HowToReg
        WellBeingDimension.PositiveAffect -> Icons.Outlined.AutoAwesome
        WellBeingDimension.NegativeAffect -> Icons.Outlined.Air
    }

val MessageCategoryStyle.icon: ImageVector
    get() = when (this) {
        MessageCategoryStyle.Validation -> Icons.Outlined.FavoriteBorder
        MessageCategoryStyle.Reframing -> Icons.Outlined.Autorenew
        MessageCategoryStyle.Action -> Icons.Outlined.Eco
        MessageCategoryStyle.Other -> Icons.Outlined.AutoAwesome
    }

fun MessageCategoryStyle.color(colors: DSColors): Color = when (this) {
    MessageCategoryStyle.Validation -> colors.peach
    MessageCategoryStyle.Reframing -> colors.sky
    MessageCategoryStyle.Action -> colors.mint
    MessageCategoryStyle.Other -> colors.brand
}

fun MessageCategoryStyle.softColor(colors: DSColors): Color = when (this) {
    MessageCategoryStyle.Validation -> colors.peachSoft
    MessageCategoryStyle.Reframing -> colors.skySoft
    MessageCategoryStyle.Action -> colors.mintSoft
    MessageCategoryStyle.Other -> colors.brandSoft
}

val Level.steps: Int get() = filledSteps

// MARK: - Message card

/** One message as a large slide: category pill, the quote, and the author when there is one. */
@Composable
fun MessageCard(
    style: MessageCategoryStyle,
    categoryTitle: String,
    text: String,
    author: String?,
    modifier: Modifier = Modifier,
) {
    val colors = DS.colors
    val tint = style.color(colors)
    val shape = RoundedCornerShape(DSRadius.slide)
    val attribution = author?.trim()?.takeIf { it.isNotEmpty() }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 380.dp)
            .shadow(14.dp, shape, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.12f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(style.softColor(colors), colors.surface)))
            .border(1.dp, tint.copy(alpha = 0.2f), shape)
            .semantics(mergeDescendants = true) {},
    ) {
        // Faint watermark of the category icon in the trailing bottom corner.
        Icon(
            style.icon,
            contentDescription = null,
            tint = tint.copy(alpha = 0.08f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 28.dp, y = 28.dp)
                .size(150.dp),
        )
        Column(Modifier.padding(DSSpacing.l).heightIn(min = 380.dp - DSSpacing.l * 2)) {
            CategoryPill(style, categoryTitle)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(DSSpacing.l))
            if (attribution != null) {
                Icon(
                    Icons.Filled.FormatQuote,
                    contentDescription = null,
                    tint = tint.copy(alpha = 0.55f),
                    modifier = Modifier.size(34.dp).graphicsLayer { scaleX = -1f },
                )
                Spacer(Modifier.height(DSSpacing.s))
            }
            Text(text, style = DSFont.quote, color = colors.textPrimary)
            if (attribution != null) {
                Spacer(Modifier.height(DSSpacing.s + DSSpacing.xxs))
                Text("— $attribution", style = DSFont.callout.copy(fontWeight = FontWeight.Medium), color = colors.textSecondary)
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(DSSpacing.xl))
        }
    }
}

@Composable
private fun CategoryPill(style: MessageCategoryStyle, title: String) {
    val colors = DS.colors
    val tint = style.color(colors)
    Row(
        Modifier
            .background(colors.surface, CircleShape)
            .border(1.dp, tint.copy(alpha = 0.2f), CircleShape)
            .padding(horizontal = DSSpacing.s, vertical = DSSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(style.icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Text(title, style = DSFont.label, color = tint)
    }
}

// MARK: - Message deck

class MessageDeckStrings(
    val hint: String,
    val like: String,
    val dislike: String,
    val doneTitle: String,
    val doneBody: String,
    val replay: String,
    val categoryTitle: @Composable (MessageCategoryStyle) -> String,
)

/**
 * The messages as a stack of slides. Swiping right means the message was liked, left that it was not.
 * The directions are physical, also in Persian. The buttons and the TalkBack actions do the same as a
 * swipe. [onReact] gets the message's place in [messages].
 */
@Composable
fun MessageDeck(
    messages: List<PredictionResponse.Message>,
    strings: MessageDeckStrings,
    onReact: (position: Int, reaction: MessageReaction) -> Unit,
) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val reduceMotion = DS.reduceMotion
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val leaveAlpha = remember { Animatable(1f) }
    var isLeaving by remember { mutableStateOf(false) }
    val threshold = with(density) { 110.dp.toPx() }
    val flyDistance = with(density) { 600.dp.toPx() }
    val currentOnReact by rememberUpdatedState(onReact)

    LaunchedEffect(index) { if (index > 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    fun react(reaction: MessageReaction) {
        if (index >= messages.size || isLeaving) return
        isLeaving = true
        currentOnReact(index, reaction)
        // A like flies off to the right, a dislike to the left; with Reduce Motion the card only fades.
        val direction = if (reaction == MessageReaction.Like) 1f else -1f
        scope.launch {
            coroutineScope {
                launch { leaveAlpha.animateTo(0f, tween(if (reduceMotion) 200 else 250, easing = FastOutLinearInEasing)) }
                if (!reduceMotion) launch { offset.animateTo(direction * flyDistance, tween(250, easing = FastOutLinearInEasing)) }
            }
            index += 1
            offset.snapTo(0f)
            leaveAlpha.snapTo(1f)
            isLeaving = false
        }
    }

    AnimatedContent(
        targetState = index < messages.size,
        transitionSpec = { fadeIn(DSMotion.standard()) togetherWith fadeOut(DSMotion.standard()) },
        label = "deck",
    ) { showingCards ->
        if (!showingCards) {
            DoneCard(strings) { index = 0 }
            return@AnimatedContent
        }
        Column(verticalArrangement = Arrangement.spacedBy(DSSpacing.m)) {
            Box(Modifier.fillMaxWidth().padding(bottom = DSSpacing.l)) {
                // Every slide gets the height of the tallest one, so the deck does not jump between
                // messages and the card behind always peeks out below the top one.
                messages.forEach { message ->
                    val style = MessageCategoryStyle.of(message.category)
                    MessageCard(
                        style, strings.categoryTitle(style), message.text, message.author,
                        Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics { },
                    )
                }
                val visible = messages.indices.filter { it >= index && it <= index + 2 }.reversed()
                visible.forEach { position ->
                    key(position) {
                        val depth = position - index
                        val isTop = depth == 0
                        val scale by animateFloatAsState(1f - depth * 0.05f, DSMotion.soft(), label = "scale")
                        val lift by animateDpAsState(DSSpacing.s * depth, DSMotion.soft(), label = "lift")
                        val dim by animateFloatAsState(1f - depth * 0.3f, DSMotion.soft(), label = "dim")
                        val message = messages[position]
                        val style = MessageCategoryStyle.of(message.category)
                        Box(
                            Modifier
                                .matchParentSize()
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = lift.toPx()
                                    if (isTop) {
                                        translationX = offset.value
                                        rotationZ = if (reduceMotion) 0f else offset.value / density.density / 20f
                                        alpha = leaveAlpha.value
                                    } else {
                                        alpha = dim
                                    }
                                }
                                .then(
                                    if (isTop) {
                                        Modifier.pointerInput(index) {
                                            val tracker = VelocityTracker()
                                            detectHorizontalDragGestures(
                                                onDragStart = { tracker.resetTracking() },
                                                onDragEnd = {
                                                    val velocity = tracker.calculateVelocity().x
                                                    val current = offset.value
                                                    val distance = if (abs(current) > threshold) current else current + velocity * 0.2f
                                                    if (abs(distance) > threshold) {
                                                        react(if (distance > 0) MessageReaction.Like else MessageReaction.Dislike)
                                                    } else {
                                                        scope.launch { offset.animateTo(0f, DSMotion.soft()) }
                                                    }
                                                },
                                                onDragCancel = { scope.launch { offset.animateTo(0f, DSMotion.soft()) } },
                                            ) { change, dragAmount ->
                                                if (isLeaving) return@detectHorizontalDragGestures
                                                change.consume()
                                                tracker.addPosition(change.uptimeMillis, change.position)
                                                scope.launch { offset.snapTo(offset.value + dragAmount) }
                                            }
                                        }
                                    } else {
                                        Modifier.clearAndSetSemantics { }
                                    },
                                ),
                        ) {
                            MessageCard(
                                style, strings.categoryTitle(style), message.text, message.author,
                                Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (isTop) {
                                            Modifier.semantics {
                                                customActions = listOf(
                                                    CustomAccessibilityAction(strings.like) { react(MessageReaction.Like); true },
                                                    CustomAccessibilityAction(strings.dislike) { react(MessageReaction.Dislike); true },
                                                )
                                            }
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                            if (isTop) ReactionStamp(offset, threshold, Modifier.align(Alignment.TopCenter))
                        }
                    }
                }
            }
            // Dislike on the left and like on the right, as the swipes, also in Persian.
            val direction = LocalLayoutDirection.current
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxWidth().padding(horizontal = DSSpacing.xs), contentAlignment = Alignment.Center) {
                    Box(Modifier.align(Alignment.CenterStart)) {
                        ReactionButton(Icons.Filled.ThumbDown, strings.dislike, isProminent = false) { react(MessageReaction.Dislike) }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        ProgressDots(count = messages.size, index = index)
                    }
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        ReactionButton(Icons.Filled.ThumbUp, strings.like, isProminent = true) { react(MessageReaction.Like) }
                    }
                }
            }
        }
    }
}

/** A thumb above the card that shows what the swipe will record, fading in as the card is dragged. */
@Composable
private fun ReactionStamp(offset: Animatable<Float, *>, threshold: Float, modifier: Modifier) {
    val colors = DS.colors
    val liked by remember { derivedStateOf { offset.value > 0f } }
    Box(
        modifier
            .offset(y = -DSSpacing.m)
            .graphicsLayer { alpha = (abs(offset.value) / threshold).coerceAtMost(1f) }
            .size(DSSize.minTap)
            .background(colors.surface, CircleShape)
            .border(1.dp, colors.stroke, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (liked) Icons.Filled.ThumbUp else Icons.Filled.ThumbDown,
            contentDescription = null,
            tint = if (liked) colors.steady else colors.textSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ProgressDots(count: Int, index: Int) {
    val colors = DS.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.clearAndSetSemantics { }) {
        repeat(count) { position ->
            val width by animateDpAsState(if (position == index) 22.dp else 8.dp, DSMotion.soft(), label = "dot")
            val color by animateColorAsState(
                when {
                    position == index -> colors.brand
                    position < index -> colors.brand.copy(alpha = 0.35f)
                    else -> colors.stroke
                },
                DSMotion.soft(),
                label = "dotColor",
            )
            Box(Modifier.size(width = width, height = 8.dp).background(color, CircleShape))
        }
    }
}

/** A large round like or dislike button under the deck. The like button is filled; the dislike button stays quiet. */
@Composable
private fun ReactionButton(icon: ImageVector, label: String, isProminent: Boolean, onClick: () -> Unit) {
    val colors = DS.colors
    Box(
        Modifier
            .size(64.dp)
            .shadow(6.dp, CircleShape)
            .background(if (isProminent) colors.brand else colors.surface, CircleShape)
            .then(if (isProminent) Modifier else Modifier.border(1.dp, colors.stroke, CircleShape))
            .pressable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (isProminent) colors.onBrand else colors.textSecondary, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun DoneCard(strings: MessageDeckStrings, onReplay: () -> Unit) {
    val colors = DS.colors
    Column(
        Modifier.dsCard(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DSSpacing.s),
    ) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.steady, modifier = Modifier.size(30.dp))
        Text(strings.doneTitle, style = DSFont.heading, color = colors.textPrimary, textAlign = TextAlign.Center)
        Text(strings.doneBody, style = DSFont.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
        DSTertiaryButton(strings.replay, onClick = onReplay)
    }
}

// MARK: - Swipe tip

@Composable
fun SwipeTip(text: String) {
    val colors = DS.colors
    Row(
        Modifier.padding(DSSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(DSSpacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(36.dp).background(colors.brandSoft, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Swipe, contentDescription = null, tint = colors.brand, modifier = Modifier.size(20.dp))
        }
        Text(text, style = DSFont.callout, color = colors.textPrimary, modifier = Modifier.widthIn(max = 240.dp))
    }
}

// MARK: - Banner

enum class BannerKind { Info, Notice }

@Composable
fun Banner(kind: BannerKind, text: String, modifier: Modifier = Modifier) {
    val colors = DS.colors
    val tint = if (kind == BannerKind.Info) colors.sky else colors.gentle
    val soft = if (kind == BannerKind.Info) colors.skySoft else colors.gentleSoft
    Row(
        modifier
            .fillMaxWidth()
            .background(soft, RoundedCornerShape(DSRadius.small))
            .padding(DSSpacing.s)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs),
    ) {
        Icon(
            if (kind == BannerKind.Info) Icons.Outlined.Info else Icons.Outlined.Lightbulb,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(text, style = DSFont.callout, color = colors.textPrimary, modifier = Modifier.weight(1f))
    }
}

/** A footnote line with a leading info icon (`Label` with `info.circle` on iOS). */
@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier) {
    val colors = DS.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(DSSpacing.xs)) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp).padding(top = 1.dp))
        Text(text, style = DSFont.footnote, color = colors.textSecondary, modifier = Modifier.weight(1f))
    }
}
