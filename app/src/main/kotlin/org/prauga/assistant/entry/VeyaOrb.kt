// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.entry

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Veya's presence while it listens: three glowing forms turning slowly, swelling and parting with
 * the user's voice ([level], 0 to 1). Still when the phone's animations are turned off.
 */
@Composable
fun VeyaOrb(level: Float, active: Boolean, modifier: Modifier = Modifier) {
    val still = rememberAnimationsOff()
    val voice by
        animateFloatAsState(
            targetValue = if (active) level else 0f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow),
            label = "orbVoice",
        )
    val (turn, breath) = rememberOrbMotion(still)
    // Adding light burns to white on a light background, so there the forms mix like ink instead.
    val light = MaterialTheme.colorScheme.background.luminance() > HALF
    val blend = if (light) BlendMode.Multiply else BlendMode.Plus
    val alpha = if (light) INK_ALPHA else BLOB_ALPHA
    Canvas(modifier) {
        val radius = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            Brush.radialGradient(
                listOf(VIOLET.copy(alpha = HALO_ALPHA * (0.4f + voice)), Color.Transparent),
                center,
                radius,
            ),
            radius,
            center,
        )
        COLORS.forEachIndexed { i, color ->
            val angle = (turn + i * FULL_TURN / COLORS.size) * PI.toFloat() / HALF_TURN
            val spread = radius * (SPREAD + SPREAD_VOICE * voice)
            val at = Offset(center.x + cos(angle) * spread, center.y + sin(angle) * spread)
            val blob =
                radius * (BLOB + BLOB_VOICE * voice + BREATH * sin(breath * PI.toFloat() + i))
            drawCircle(
                Brush.radialGradient(
                    listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                    at,
                    blob,
                ),
                blob,
                at,
                blendMode = blend,
            )
        }
    }
}

/** The orb's slow turn, in degrees, and its breathing, 0 to 1; both rest when [still]. */
@Composable
private fun rememberOrbMotion(still: Boolean): Pair<Float, Float> {
    if (still) return 0f to STILL_BREATH
    val transition = rememberInfiniteTransition(label = "orb")
    val turn by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing)),
            label = "orbTurn",
        )
    val breath by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(BREATH_MILLIS), repeatMode = RepeatMode.Reverse),
            label = "orbBreath",
        )
    return turn to breath
}

/** A glow along the bottom edge of the screen that brightens with the user's voice. */
@Composable
fun VoiceGlow(level: Float, modifier: Modifier = Modifier) {
    val voice by animateFloatAsState(level, spring(stiffness = Spring.StiffnessLow), label = "glow")
    Canvas(modifier.fillMaxWidth().height(GLOW_HEIGHT)) {
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, VIOLET.copy(alpha = GLOW_ALPHA * (0.5f + voice))),
            ),
        )
    }
}

@Composable
private fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

private val COLORS = listOf(Color(0xFFC9C3FF), Color(0xFFE58CFF), Color(0xFF5A4BFF))
private val VIOLET = Color(0xFF7B6CFF)
private val GLOW_HEIGHT = 140.dp
private const val FULL_TURN = 360f
private const val HALF_TURN = 180f
private const val TURN_MILLIS = 9_000
private const val BREATH_MILLIS = 2_400
private const val HALO_ALPHA = 0.45f
private const val GLOW_ALPHA = 0.55f
private const val SPREAD = 0.26f
private const val SPREAD_VOICE = 0.22f
private const val BLOB = 0.52f
private const val BLOB_VOICE = 0.28f
private const val BREATH = 0.04f

/** Low enough that three blobs adding up stay coloured instead of burning white. */
private const val BLOB_ALPHA = 0.55f
private const val INK_ALPHA = 0.85f
private const val HALF = 0.5f
private const val STILL_BREATH = 0.5f
