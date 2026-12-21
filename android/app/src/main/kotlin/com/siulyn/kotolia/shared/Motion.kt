package com.siulyn.kotolia.shared

import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Compose honors the system animator duration scale, including disabled animations.
internal object Motion {
    const val Press = 110
    const val Emphasis = 210
    const val Page = 320
    val Settle = CubicBezierEasing(.2f, 0f, .1f, 1f)
}

// Lists can scroll behind the dock but their final row must clear it.
internal val LocalDockInset = staticCompositionLocalOf { 0.dp }

/** Tabs are peers. Fade between them, and reserve horizontal movement for going deeper. */
@Composable
internal fun TabFade(target: Int, content: @Composable (Int) -> Unit) {
    AnimatedContent(target, Modifier.fillMaxSize(), transitionSpec = {
        (fadeIn(tween(Motion.Emphasis, delayMillis = 50)) + scaleIn(tween(Motion.Page, easing = Motion.Settle), .985f))
            .togetherWith(fadeOut(tween(Motion.Press)))
    }, label = "Tab") { content(it) }
}

/** Covers give slightly under the finger so a tap is felt before the player opens. */
@Composable
internal fun Modifier.pressScale(source: InteractionSource, down: Float = .965f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) down else 1f, spring(.7f, 700f), label = "Press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun <T> PageSlide(
    target: T, forward: (T, T) -> Boolean, key: (T) -> Any? = { it }, content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = target, modifier = Modifier.fillMaxSize().clipToBounds(),
        transitionSpec = {
            val sign = if (forward(initialState, targetState)) 1 else -1
            // The page underneath moves a quarter as far, like a sheet of paper below the one in hand.
            val enter = slideInHorizontally(tween(Motion.Page, easing = Motion.Settle)) { if (sign > 0) it else -it / 4 }
            val exit = slideOutHorizontally(tween(Motion.Page, easing = Motion.Settle)) { if (sign > 0) -it / 4 else it }
            (enter + fadeIn(tween(Motion.Emphasis))).togetherWith(exit + fadeOut(tween(Motion.Emphasis)))
                .apply { targetContentZIndex = sign.toFloat() }
        },
        label = "Page slide", contentKey = key,
    ) { page -> content(page) }
}
