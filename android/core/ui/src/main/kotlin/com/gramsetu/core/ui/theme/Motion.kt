package com.gramsetu.core.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Motion durations and physics tuned for low-RAM responsiveness and accessibility.
 */
@Immutable
data class GramSetuMotionTokens(
    val fastDurationMs: Int = 150,
    val tabCrossfadeDurationMs: Int = 180,
    val standardDurationMs: Int = 250,
    val emphasizedDurationMs: Int = 300,
    val pulseDurationMs: Int = 1100,
    val reduceMotion: Boolean = false,
) {
    fun <T> standardTween() =
        tween<T>(
            durationMillis = if (reduceMotion) 0 else standardDurationMs,
            easing = FastOutSlowInEasing,
        )

    fun <T> fastTween() =
        tween<T>(
            durationMillis = if (reduceMotion) 0 else fastDurationMs,
            easing = FastOutSlowInEasing,
        )

    fun <T> responsiveSpring() =
        spring<T>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
}

val LocalGramSetuMotion = staticCompositionLocalOf { GramSetuMotionTokens() }

@Composable
fun rememberReduceMotion(): Boolean {
    val isPreview = LocalInspectionMode.current
    return remember(isPreview) {
        if (isPreview) {
            false
        } else {
            runCatching { !ValueAnimator.areAnimatorsEnabled() }.getOrDefault(false)
        }
    }
}

/**
 * Reusable screen & section transitions respecting system Reduce Motion.
 */
object GramSetuTransitions {
    private const val TAB_FADE_IN_MS = 180
    private const val TAB_FADE_OUT_MS = 150
    private const val PUSH_FADE_IN_MS = 250
    private const val PUSH_SLIDE_IN_MS = 300
    private const val PUSH_FADE_OUT_MS = 200
    private const val PUSH_SLIDE_OUT_MS = 250

    fun tabEnter(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) EnterTransition.None else fadeIn(tween(TAB_FADE_IN_MS, easing = FastOutSlowInEasing))

    fun tabExit(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) ExitTransition.None else fadeOut(tween(TAB_FADE_OUT_MS, easing = FastOutSlowInEasing))

    fun <S> AnimatedContentTransitionScope<S>.pushEnter(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween(PUSH_FADE_IN_MS, easing = FastOutSlowInEasing)) +
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = tween(PUSH_SLIDE_IN_MS, easing = FastOutSlowInEasing),
                    initialOffset = { it / 6 },
                )
        }

    fun <S> AnimatedContentTransitionScope<S>.pushExit(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(PUSH_FADE_OUT_MS, easing = FastOutSlowInEasing)) +
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = tween(PUSH_SLIDE_OUT_MS, easing = FastOutSlowInEasing),
                    targetOffset = { it / 10 },
                )
        }

    fun <S> AnimatedContentTransitionScope<S>.popEnter(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween(PUSH_FADE_IN_MS, easing = FastOutSlowInEasing)) +
                slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = tween(PUSH_SLIDE_IN_MS, easing = FastOutSlowInEasing),
                    initialOffset = { it / 6 },
                )
        }

    fun <S> AnimatedContentTransitionScope<S>.popExit(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(PUSH_FADE_OUT_MS, easing = FastOutSlowInEasing)) +
                slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = tween(PUSH_SLIDE_OUT_MS, easing = FastOutSlowInEasing),
                    targetOffset = { it / 6 },
                )
        }

    fun expandSection(reduceMotion: Boolean): EnterTransition =
        if (reduceMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween<Float>(PUSH_FADE_IN_MS)) +
                expandVertically(tween<IntSize>(PUSH_FADE_IN_MS, easing = FastOutSlowInEasing))
        }

    fun collapseSection(reduceMotion: Boolean): ExitTransition =
        if (reduceMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween<Float>(TAB_FADE_OUT_MS)) +
                shrinkVertically(tween<IntSize>(TAB_FADE_OUT_MS, easing = FastOutSlowInEasing))
        }

    @Suppress("UNUSED_PARAMETER")
    fun slideOffsetZero(): IntOffset = IntOffset.Zero
}

/**
 * Tactile 0.98f scale micro-interaction for buttons and clickable cards.
 */
fun Modifier.gramSetuPressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier =
    composed {
        val motion = GramSetuTheme.motion
        val isPressed by interactionSource.collectIsPressedAsState()
        val target = if (enabled && isPressed && !motion.reduceMotion) 0.98f else 1f
        val scale by animateFloatAsState(
            targetValue = target,
            animationSpec = motion.fastTween(),
            label = "gramSetuPressScale",
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
