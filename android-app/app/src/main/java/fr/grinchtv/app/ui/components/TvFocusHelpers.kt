package fr.grinchtv.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Safely requests focus on a FocusRequester without throwing if the target node
 * is not yet attached or was disposed during a tab/page switch.
 */
fun FocusRequester?.safeRequestFocus(): Boolean {
    if (this == null) return false
    return try {
        requestFocus()
        true
    } catch (_: Throwable) {
        false
    }
}

/**
 * Handles D-pad arrow keys at section boundaries BEFORE Compose's 2D focus search runs.
 * IMPORTANT: Always place this modifier on an ancestor layout OR strictly BEFORE `.tvFocusable(...)`
 * so Compose's FocusOwnerImpl visits it during key dispatch!
 */
fun Modifier.tvSectionBoundary(
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    onLeft: (() -> Boolean)? = null,
    onRight: (() -> Boolean)? = null,
    ignoreRepeatOnUp: Boolean = false
): Modifier = onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
    when (event.key) {
        Key.DirectionUp -> {
            if (ignoreRepeatOnUp && event.nativeKeyEvent.repeatCount > 0) true
            else onUp?.invoke() ?: false
        }
        Key.DirectionDown -> onDown?.invoke() ?: false
        Key.DirectionLeft -> onLeft?.invoke() ?: false
        Key.DirectionRight -> onRight?.invoke() ?: false
        else -> false
    }
}

/**
 * Eager wrapped FlowRow for TV filter chips (Platforms, Genres, Live TV Categories) with
 * 100% deterministic D-pad navigation:
 * - Up/Down moves to the closest chip on the line immediately above/below when inside the FlowRow
 * - Up from the very first line invokes [onUp]
 * - Down from the very last line invokes [onDown]
 * - Left/Right steps cleanly through consecutive chips
 * Zero reliance on Compose's buggy cross-scroll-container 2D focus search on Android TV!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> TvFlowChipGroup(
    items: List<T>,
    firstChipFocusRequester: FocusRequester? = null,
    horizontalSpacing: Dp = 7.dp,
    verticalSpacing: Dp = 7.dp,
    onUp: (() -> Boolean)? = null,
    onDown: (() -> Boolean)? = null,
    itemContent: @Composable (index: Int, item: T, focusRequester: FocusRequester) -> Unit
) {
    val requesters = remember(items.size, firstChipFocusRequester) {
        List(items.size) { idx ->
            if (idx == 0 && firstChipFocusRequester != null) firstChipFocusRequester else FocusRequester()
        }
    }
    val boundsMap = remember(items.size) { mutableStateMapOf<Int, Rect>() }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing)
    ) {
        items.forEachIndexed { idx, item ->
            val fr = requesters[idx]
            Box(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        if (!coords.isAttached) return@onGloballyPositioned
                        val pos = coords.positionInParent()
                        val sz = coords.size
                        boundsMap[idx] = Rect(
                            left = pos.x,
                            top = pos.y,
                            right = pos.x + sz.width,
                            bottom = pos.y + sz.height
                        )
                    }
                    .tvSectionBoundary(
                        onUp = {
                            val current = boundsMap[idx]
                            if (current == null) {
                                onUp?.invoke() ?: false
                            } else {
                                val above = boundsMap.entries
                                    .filter { it.key != idx && it.value.top < current.top - 10f }
                                if (above.isEmpty()) {
                                    onUp?.invoke() ?: false
                                } else {
                                    val targetRowTop = above.maxOf { it.value.top }
                                    val currentCx = (current.left + current.right) * 0.5f
                                    val nearest = above
                                        .filter { abs(it.value.top - targetRowTop) < 12f }
                                        .minByOrNull { abs((it.value.left + it.value.right) * 0.5f - currentCx) }
                                    if (nearest != null && requesters.getOrNull(nearest.key).safeRequestFocus()) {
                                        true
                                    } else {
                                        onUp?.invoke() ?: false
                                    }
                                }
                            }
                        },
                        onDown = {
                            val current = boundsMap[idx]
                            if (current == null) {
                                onDown?.invoke() ?: false
                            } else {
                                val below = boundsMap.entries
                                    .filter { it.key != idx && it.value.top > current.top + 10f }
                                if (below.isEmpty()) {
                                    onDown?.invoke() ?: false
                                } else {
                                    val targetRowTop = below.minOf { it.value.top }
                                    val currentCx = (current.left + current.right) * 0.5f
                                    val nearest = below
                                        .filter { abs(it.value.top - targetRowTop) < 12f }
                                        .minByOrNull { abs((it.value.left + it.value.right) * 0.5f - currentCx) }
                                    if (nearest != null && requesters.getOrNull(nearest.key).safeRequestFocus()) {
                                        true
                                    } else {
                                        onDown?.invoke() ?: false
                                    }
                                }
                            }
                        },
                        onLeft = {
                            if (idx > 0) requesters[idx - 1].safeRequestFocus() else true
                        },
                        onRight = {
                            if (idx < items.lastIndex) requesters[idx + 1].safeRequestFocus() else true
                        }
                    )
            ) {
                itemContent(idx, item, fr)
            }
        }
    }
}
