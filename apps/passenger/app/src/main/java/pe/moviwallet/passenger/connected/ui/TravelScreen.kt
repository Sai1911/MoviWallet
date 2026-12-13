package pe.moviwallet.passenger.connected.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhonelinkRing
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pe.moviwallet.passenger.connected.ConnectedActivity
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassGate
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState
import pe.moviwallet.passenger.connected.PassengerTab
import pe.moviwallet.passenger.ui.components.rememberReducedMotion
import java.time.Instant

@Composable
fun TravelScreen(state: PassengerState, actions: PassengerActions) {
    PassCard(state, actions)
    TransferWindow(state)
    Fares(state)
    if (state.credential.isNotBlank()) {
        Panel {
            SectionTitle("Este celular")
            MenuRow(Icons.Filled.VerifiedUser, "Vinculado a tu cuenta", "Solo este celular puede pagar con tu saldo.", Movi.SuccessInk)
            SoftButton("Desvincular este celular", onClick = { state.dialog = Dialogs.REVOKE }, enabled = !state.busy, icon = Icons.Filled.LinkOff, ink = Movi.ErrorInk)
        }
    }
}

/** Tarjeta principal: guía paso a paso hasta poder pagar acercando el celular. */
@Composable
private fun PassCard(state: PassengerState, actions: PassengerActions) {
    val now by produceState(ConnectedActivity.elapsed(), state.passUntil) {
        while (true) {
            value = ConnectedActivity.elapsed()
            // El lector cerró el pase al recibir la firma: el pago se envió.
            if (state.passUntil > 0 && PassGate.until == 0L && PassGate.lastResult.startsWith("Firma")) {
                actions.passFinished(); delay(1500); actions.refresh(); break
            }
            if (state.passUntil in 1..value) { state.passUntil = 0L; state.say("El tiempo para pagar terminó. Autoriza de nuevo cuando estés frente al lector.") }
            delay(250)
        }
    }
    val open = state.passUntil > now
    Surface(
        shape = RoundedCornerShape(28.dp), color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(Movi.Navy, Movi.BlueDark, Movi.Blue)), RoundedCornerShape(28.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when {
                !state.identityApproved -> {
                    PassIcon(Icons.Filled.Lock, pulse = false)
                    Headline("Activa tu pase en 3 pasos")
                    Steps(listOf("Confirma tu identidad con tu DNI" to false, "Vincula este celular" to false, "Confirma con tu huella y acerca el celular" to false))
                    BigButton("Confirmar mi identidad", onClick = { state.page = pe.moviwallet.passenger.connected.Page.IDENTITY }, container = Color.White, content = Movi.BlueDark)
                }
                state.credential.isBlank() -> {
                    PassIcon(Icons.Filled.PhonelinkRing, pulse = false)
                    Headline("Vincula este celular")
                    Steps(listOf("Identidad confirmada" to true, "Vincula este celular" to false, "Confirma con tu huella y acerca el celular" to false))
                    BigButton("Vincular este dispositivo", onClick = actions::bind, enabled = !state.busy, container = Color.White, content = Movi.BlueDark)
                }
                open -> {
                    val seconds = ((state.passUntil - now) / 1000).toInt() + 1
                    PassIcon(Icons.Filled.Contactless, pulse = true)
                    Headline("Acerca tu celular al lector")
                    Text("Tienes $seconds segundos", color = Color.White, style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Tienes $seconds segundos para pagar" })
                    LinearProgressIndicator(
                        progress = { ((state.passUntil - now) / 30000f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp), color = Movi.Mint, trackColor = Color.White.copy(alpha = 0.25f)
                    )
                    Body("Mantén esta pantalla abierta hasta que el lector confirme.")
                }
                state.passSent -> {
                    PassIcon(Icons.Filled.CheckCircle, pulse = false, tint = Movi.Mint)
                    Headline("¡Pago enviado!")
                    Body("Tu saldo se actualizará en unos segundos.")
                    BigButton("Pagar otro pasaje", onClick = actions::unlock, enabled = !state.busy, icon = Icons.Filled.Fingerprint, container = Color.White, content = Movi.BlueDark)
                }
                else -> {
                    PassIcon(Icons.Filled.Contactless, pulse = false)
                    Headline("Listo para viajar")
                    Body("Toca el botón, confirma con tu huella o tu rostro y acerca el celular al lector.")
                    emergencyHint(state)?.let { Body(it) }
                    BigButton("Pagar mi pasaje", onClick = actions::unlock, enabled = !state.busy, icon = Icons.Filled.Fingerprint, container = Color.White, content = Movi.BlueDark)
                }
            }
        }
    }
}

@Composable private fun Headline(text: String) =
    Text(text, color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })

@Composable private fun Body(text: String) =
    Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)

@Composable
private fun Steps(steps: List<Pair<String, Boolean>>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { i, (text, done) ->
            Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).background(if (done) Movi.Mint else Color.White.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                    if (done) Icon(Icons.Filled.CheckCircle, contentDescription = "Hecho", tint = Movi.Navy, modifier = Modifier.size(22.dp))
                    else Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = "Paso ${i + 1}" })
                }
                Spacer(Modifier.width(12.dp))
                Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Ícono del pase con ondas animadas cuando está listo para el lector (sin animación si el sistema la desactiva). */
@Composable
private fun PassIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, pulse: Boolean, tint: Color = Color.White) {
    val reduced = rememberReducedMotion()
    val waves = rememberInfiniteTransition(label = "ondas")
    val t by if (pulse && !reduced) waves.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "onda") else remember { mutableFloatStateOf(0f) }
    Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
        if (pulse) Canvas(Modifier.fillMaxSize()) {
            for (k in 0..2) {
                val p = (t + k / 3f) % 1f
                drawCircle(Color.White.copy(alpha = (1f - p) * 0.55f), radius = size.minDimension / 2 * (0.45f + 0.55f * p), style = Stroke(4f))
            }
        }
        Box(Modifier.size(84.dp).background(Color.White.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(48.dp))
        }
    }
}

@Composable
private fun TransferWindow(state: PassengerState) {
    val w = state.wallet?.optJSONObject("wallet") ?: return
    val end = runCatching { Instant.parse(w.optString("window_start")).plusSeconds(7200) }.getOrNull() ?: return
    if (!end.isAfter(Instant.now())) return
    Panel(color = Movi.SuccessBg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.SwapHoriz, Movi.SuccessInk, 48.dp, Color.White)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (w.optBoolean("discount_used")) {
                    Text("Ya usaste tu descuento de transbordo", style = MaterialTheme.typography.titleMedium, color = Movi.SuccessInk)
                    Text("Podrás usarlo otra vez en tu próximo viaje.", style = MaterialTheme.typography.bodyLarge, color = Movi.SuccessInk)
                } else {
                    Text("Ahorra S/ 0.50 en tu transbordo", style = MaterialTheme.typography.titleMedium, color = Movi.SuccessInk)
                    Text("Tu primer viaje fue en Empresa ${w.optString("origin_operator")}. Sube a otra empresa hasta las ${Texts.hour(end)}",
                        style = MaterialTheme.typography.bodyLarge, color = Movi.SuccessInk)
                }
            }
        }
    }
}

@Composable
private fun Fares(state: PassengerState) {
    val p = state.wallet?.optJSONObject("pricing") ?: return
    Panel {
        SectionTitle("Tarifas de hoy")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Fare(Icons.Filled.Train, "Empresa A", Texts.money(p.optInt("a")), Color(0xFF6B3FD6), Modifier.weight(1f))
            Fare(Icons.Filled.DirectionsBus, "Empresa B", Texts.money(p.optInt("b")), Color(0xFF00788A), Modifier.weight(1f))
        }
        MenuRow(Icons.Filled.SwapHoriz, "Transbordo", "Al cambiar de empresa antes de 2 horas, ahorras S/ 0.50 una vez.", Movi.SuccessInk)
        MenuRow(Icons.Filled.School, "Medio pasaje",
            "Universitarios e institutos: de ${p.optInt("start_hour")}:00 a ${p.optInt("end_hour")}:00. Escolares: todo el día.", Color(0xFFB45309))
    }
}

@Composable
private fun Fare(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, price: String, tint: Color, modifier: Modifier) {
    Column(modifier.background(tint.copy(alpha = 0.10f), RoundedCornerShape(18.dp)).padding(14.dp).semantics(mergeDescendants = true) {}) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = Movi.Ink)
        Text(price, style = MaterialTheme.typography.headlineSmall, color = Movi.Ink)
    }
}
