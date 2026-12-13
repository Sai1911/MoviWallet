package pe.moviwallet.passenger.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import pe.moviwallet.passenger.ui.theme.BrandBlue
import pe.moviwallet.passenger.ui.theme.BrandBlueDark
import pe.moviwallet.passenger.ui.theme.Ink
import pe.moviwallet.passenger.ui.theme.Mint

/** Estados de ánimo de Movi, el boletito que acompaña al pasajero. */
enum class MoviMood { IDLE, WAVE, HAPPY, WORRIED, WAITING }

/** true si la persona desactivó las animaciones del sistema. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Movi: un boleto de transporte con cara. Es decorativo (el texto de cada pantalla
 * dice lo que pasó), por eso se oculta a los lectores de pantalla.
 * Dibujado sobre una caja de 100 × 110 unidades.
 */
@Composable
fun Mascot(mood: MoviMood, size: Dp, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val idle = rememberInfiniteTransition(label = "movi")

    val breath = if (reduced) 1f else idle.animateFloat(
        1f, 1.035f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath"
    ).value
    val eyeOpen = if (reduced) 1f else idle.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 3600
            1f at 3300
            0.1f at 3400
            1f at 3500
        }),
        label = "blink"
    ).value
    val look = if (reduced || mood != MoviMood.WAITING) 0f else idle.animateFloat(
        -3.5f, 3.5f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "look"
    ).value

    // Gestos que ocurren una vez al aparecer: saltar, temblar o saludar.
    val jump = remember { Animatable(0f) }
    val tilt = remember { Animatable(0f) }
    val arm = remember { Animatable(0f) }
    LaunchedEffect(mood, reduced) {
        if (reduced) return@LaunchedEffect
        when (mood) {
            MoviMood.HAPPY -> repeat(2) {
                jump.animateTo(-12f, tween(180, easing = FastOutSlowInEasing))
                jump.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
            }
            MoviMood.WORRIED -> {
                repeat(3) {
                    tilt.animateTo(-6f, tween(70))
                    tilt.animateTo(6f, tween(70))
                }
                tilt.animateTo(0f, tween(90))
            }
            MoviMood.WAVE -> repeat(3) {
                arm.animateTo(28f, tween(220))
                arm.animateTo(-8f, tween(220))
            }
            else -> Unit
        }
    }

    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val u = this.size.width / 100f
        translate(top = jump.value * u) {
            rotate(tilt.value, pivot = Offset(50f * u, 100f * u)) {
                scale(1f, breath, pivot = Offset(50f * u, 100f * u)) {
                    drawMovi(u, mood, eyeOpen, look, arm.value)
                }
            }
        }
    }
}

private val Cheek = Color(0xFFFF8FA3)

private fun DrawScope.drawMovi(u: Float, mood: MoviMood, eyeOpen: Float, look: Float, armSwing: Float) {
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    val limb = Stroke(width = 6f * u, cap = StrokeCap.Round)

    // Sombra en el piso
    drawOval(Ink.copy(alpha = 0.10f), topLeft = p(24f, 102f), size = Size(52f * u, 7f * u))

    // Piernitas
    drawLine(BrandBlueDark, p(38f, 96f), p(36f, 104f), 6f * u, StrokeCap.Round)
    drawLine(BrandBlueDark, p(62f, 96f), p(64f, 104f), 6f * u, StrokeCap.Round)

    // Brazo izquierdo (siempre abajo)
    val leftDown = mood == MoviMood.WORRIED
    drawLine(BrandBlueDark, p(16f, 64f), if (leftDown) p(10f, 58f) else p(7f, 76f), limb.width, StrokeCap.Round)

    // Brazo derecho: saluda o celebra
    val raised = mood == MoviMood.WAVE || mood == MoviMood.HAPPY
    rotate(if (raised) -armSwing else 0f, pivot = p(84f, 64f)) {
        val hand = when {
            raised -> p(97f, 44f)
            leftDown -> p(90f, 58f)
            else -> p(93f, 76f)
        }
        drawLine(BrandBlueDark, p(84f, 64f), hand, limb.width, StrokeCap.Round)
        drawCircle(BrandBlueDark, 4.5f * u, hand)
    }

    // Cuerpo: el boleto
    drawRoundRect(BrandBlue, topLeft = p(14f, 20f), size = Size(72f * u, 80f * u), cornerRadius = CornerRadius(18f * u))
    // Talón superior menta, como el boletito de la combi
    drawRoundRect(Mint, topLeft = p(14f, 20f), size = Size(72f * u, 22f * u), cornerRadius = CornerRadius(18f * u))
    drawRect(Mint, topLeft = p(14f, 32f), size = Size(72f * u, 10f * u))
    // Troquel: línea de puntos
    var x = 20f
    while (x <= 80f) {
        drawCircle(Color.White, 1.6f * u, p(x, 42f))
        x += 6f
    }
    // Rayitas del talón (número de serie)
    drawLine(BrandBlueDark.copy(alpha = 0.55f), p(26f, 30f), p(46f, 30f), 2.6f * u, StrokeCap.Round)
    drawLine(BrandBlueDark.copy(alpha = 0.35f), p(52f, 30f), p(62f, 30f), 2.6f * u, StrokeCap.Round)

    // Ojos
    val eyeH = 10f * eyeOpen.coerceIn(0.1f, 1f)
    listOf(38f, 62f).forEach { ex ->
        drawOval(Color.White, topLeft = p(ex - 8f, 60f - eyeH), size = Size(16f * u, eyeH * 2f * u))
        if (eyeOpen > 0.4f) {
            val dy = if (mood == MoviMood.WORRIED) 2f else 0f
            drawCircle(Ink, 4.4f * u, p(ex + look, 61f + dy))
            drawCircle(Color.White, 1.4f * u, p(ex + look + 1.5f, 59f + dy))
        }
    }
    // Cejas de preocupación
    if (mood == MoviMood.WORRIED) {
        drawLine(Color.White, p(30f, 50f), p(42f, 45f), 2.6f * u, StrokeCap.Round)
        drawLine(Color.White, p(70f, 50f), p(58f, 45f), 2.6f * u, StrokeCap.Round)
    }

    // Cachetes
    drawCircle(Cheek.copy(alpha = 0.55f), 5f * u, p(27f, 76f))
    drawCircle(Cheek.copy(alpha = 0.55f), 5f * u, p(73f, 76f))

    // Boca
    val mouth = Stroke(width = 3.4f * u, cap = StrokeCap.Round)
    when (mood) {
        MoviMood.WORRIED -> drawPath(
            Path().apply { moveTo(43f * u, 84f * u); quadraticTo(50f * u, 77f * u, 57f * u, 84f * u) },
            Color.White, style = mouth
        )
        MoviMood.WAITING -> drawCircle(Color.White, 3.6f * u, p(50f, 81f), style = Stroke(2.8f * u))
        MoviMood.HAPPY -> drawPath(
            Path().apply {
                moveTo(41f * u, 76f * u); quadraticTo(50f * u, 90f * u, 59f * u, 76f * u); close()
            },
            Color.White
        )
        else -> drawPath(
            Path().apply { moveTo(42f * u, 77f * u); quadraticTo(50f * u, 86f * u, 58f * u, 77f * u) },
            Color.White, style = mouth
        )
    }
}
