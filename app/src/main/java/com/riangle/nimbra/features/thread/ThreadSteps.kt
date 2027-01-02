package com.riangle.nimbra.features.thread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.riangle.nimbra.R
import com.riangle.nimbra.design.FloatingChrome
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.glass
import com.riangle.nimbra.model.ThreadKey

/** The conversations above and below the one open, in the list it came from (iOS: ThreadSteps). */
class ThreadSteps(
    val previous: ThreadKey?,
    val next: ThreadKey?,
    val go: (ThreadKey, Direction) -> Unit,
) {
    enum class Direction { Previous, Next }
}

/** The previous and next thread, on one glass; each off at the list's end. */
@Composable
internal fun StepArrows(steps: ThreadSteps) {
    Row(Modifier.glass(CircleShape)) {
        for (direction in ThreadSteps.Direction.entries) {
            val isPrevious = direction == ThreadSteps.Direction.Previous
            val target = if (isPrevious) steps.previous else steps.next
            val name = stringResource(if (isPrevious) R.string.previous_thread else R.string.next_thread)
            Box(
                Modifier
                    .size(FloatingChrome.itemSize)
                    .clip(CircleShape)
                    .clickable(enabled = target != null, role = Role.Button) { target?.let { steps.go(it, direction) } }
                    .semantics { contentDescription = name }
                    .alpha(if (target != null) 1f else 0.4f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (isPrevious) NimbraIcon.Up else NimbraIcon.Down, size = FloatingChrome.glyphSize)
            }
        }
    }
}
