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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Veya's presence while it listens: three glowing forms turning slowly, swelling and parting with
 * the user's voice ([level], 0 to 1). Still when the phone's animations are turned off. [overApp]
 * says there is no background of Veya's behind it, only the app the user is in.
 */
@Composable
fun VeyaOrb(
    level: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    overApp: Boolean = false,
) {
    val still = rememberAnimationsOff()
    // Read only while drawing: the orb moves every frame, and none of them should recompose.
    val voice =
        animateFloatAsState(
            targetValue = if (active) level else 0f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow),
            label = "orbVoice",
        )
    val motion = rememberOrbMotion(still)
    // Adding light burns to white on a light background, so there the forms mix like ink instead.
    val light = MaterialTheme.colorScheme.background.luminance() > HALF
    // Modulate over opaque tints is what Multiply comes to, but the GPU need not read back what is
    // drawn, which some Adreno drivers get wrong. It needs a background to tint.
    val ink = light && !overApp
    val blend =
        when {
            ink -> BlendMode.Modulate
            light -> BlendMode.SrcOver
            else -> BlendMode.Plus
        }
    val alpha =
        when {
            ink -> 1f
            light -> INK_ALPHA
            else -> BLOB_ALPHA
        }
    Spacer(
        modifier.drawWithCache {
            val radius = size.minDimension / 2f
            val center = size.center
            val halo = Brush.radialGradient(listOf(VIOLET, Color.Transparent), center, radius)
            val forms = ORB_COLORS.map { color ->
                val fade =
                    if (ink) listOf(lerp(Color.White, color, INK_ALPHA), Color.White)
                    else listOf(color, color.copy(alpha = 0f))
                Brush.radialGradient(fade, center, radius)
            }
            onDrawBehind {
                val loud = voice.value
                val breath = motion.breath.value * PI.toFloat()
                drawCircle(halo, radius, center, (HALO_ALPHA * (HALO_REST + loud)).coerceIn(0f, 1f))
                forms.forEachIndexed { i, form ->
                    val turned = motion.turn.value + i * FULL_TURN / forms.size
                    val angle = turned * PI.toFloat() / HALF_TURN
                    val spread = radius * (SPREAD + SPREAD_VOICE * loud)
                    val grown = BLOB + BLOB_VOICE * loud + BREATH * sin(breath + i)
                    withTransform(
                        {
                            translate(cos(angle) * spread, sin(angle) * spread)
                            scale(grown, grown, center)
                        },
                    ) {
                        drawCircle(form, radius, center, alpha, blendMode = blend)
                    }
                }
            }
        },
    )
}

private class OrbMotion(val turn: State<Float>, val breath: State<Float>)

/** The orb's slow turn, in degrees, and its breathing, 0 to 1; both rest when [still]. */
@Composable
private fun rememberOrbMotion(still: Boolean): OrbMotion {
    if (still) {
        return remember {
            OrbMotion(mutableFloatStateOf(0f), mutableFloatStateOf(STILL_BREATH))
        }
    }
    val transition = rememberInfiniteTransition(label = "orb")
    val turn =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing)),
            label = "orbTurn",
        )
    val breath =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(tween(BREATH_MILLIS), repeatMode = RepeatMode.Reverse),
            label = "orbBreath",
        )
    return remember(turn, breath) { OrbMotion(turn, breath) }
}

/** A glow along the bottom edge of the screen that brightens with the user's voice. */
@Composable
fun VoiceGlow(level: Float, modifier: Modifier = Modifier) {
    val voice = animateFloatAsState(level, spring(stiffness = Spring.StiffnessLow), label = "glow")
    Spacer(
        modifier.fillMaxWidth().height(GLOW_HEIGHT).drawWithCache {
            val glow = Brush.verticalGradient(listOf(Color.Transparent, VIOLET))
            onDrawBehind {
                drawRect(glow, alpha = (GLOW_ALPHA * (0.5f + voice.value)).coerceIn(0f, 1f))
            }
        },
    )
}

@Composable
private fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

internal val ORB_COLORS = listOf(Color(0xFFC9C3FF), Color(0xFFE58CFF), Color(0xFF5A4BFF))
private val VIOLET = Color(0xFF7B6CFF)
private val GLOW_HEIGHT = 140.dp
private const val FULL_TURN = 360f
private const val HALF_TURN = 180f
private const val TURN_MILLIS = 9_000
private const val BREATH_MILLIS = 2_400
private const val HALO_ALPHA = 0.45f
private const val HALO_REST = 0.4f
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
