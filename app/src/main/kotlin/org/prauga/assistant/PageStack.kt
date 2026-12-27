// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import com.prauga.pvot.designsystem.motion.PvotPageTransitions
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * Shows the top of [stack]. Pages slide over each other, follow the back gesture, and keep their
 * scroll position and input until they leave the stack.
 */
@Composable
internal fun PageStack(
    stack: List<Screen>,
    onBack: () -> Unit,
    content: @Composable (Page) -> Unit,
) {
    val page = stack.page()
    val shown = remember { SeekableTransitionState(page) }
    val saved = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val kept = remember { mutableSetOf<String>() }
    LaunchedEffect(stack) {
        val open = stack.mapIndexed { i, screen -> Page(i + 1, screen).key }.toSet()
        (kept - open).forEach(saved::removeState)
        kept.clear()
        kept += open
        shown.animateTo(page)
    }
    PredictiveBackHandler(enabled = stack.size > 1) { gesture ->
        val below = stack.dropLast(1).page()
        try {
            gesture.collect { shown.seekTo(it.progress, below) }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { shown.animateTo(page) }
            throw e
        }
    }
    rememberTransition(shown, label = "pages").AnimatedContent(
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { slide(initialState, targetState) },
        contentKey = Page::key,
    ) { current ->
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            saved.SaveableStateProvider(current.key) { content(current) }
        }
    }
}

private fun slide(from: Page, to: Page): ContentTransform =
    when {
        to.depth < from.depth -> PvotPageTransitions.pop()
        // A request from outside replaces the first page, which the user never saw.
        to.depth == 1 -> EnterTransition.None togetherWith ExitTransition.None
        else -> PvotPageTransitions.push()
    }
