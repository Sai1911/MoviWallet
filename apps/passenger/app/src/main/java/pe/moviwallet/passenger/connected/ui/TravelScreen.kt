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
import androidx.compose.material.icons.filled.HourglassTop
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

/** Tarjeta principal: guía hasta poder pagar y, ya listo, el pago en un toque. */
@Composable
private fun PassCard(state: PassengerState, actions: PassengerActions) {
    val result = state.payResult
    Surface(shape = RoundedCornerShape(28.dp), color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(Movi.Navy, Movi.BlueDark, Movi.Blue)), RoundedCornerShape(28.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when {
                state.identityPending -> {
                    PassIcon(Icons.Filled.HourglassTop, pulse = false)
                    Headline("Tu identidad está en revisión")
                    Steps(listOf("Confirma tu identidad con tu DNI" to false, "Vincula este celular" to false))
                    Text("Ya recibimos tus fotos. Te avisaremos cuando esté lista.", color = Color.White,
                        style = MaterialTheme.typography.bodyLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                !state.identityApproved -> {
                    PassIcon(Icons.Filled.Lock, pulse = false)
                    Headline("Activa tu pase en 2 pasos")
                    Steps(listOf("Confirma tu identidad con tu DNI" to false, "Vincula este celular" to false))
                    BigButton("Confirmar mi identidad", onClick = { state.page = pe.moviwallet.passenger.connected.Page.IDENTITY }, container = Color.White, content = Movi.BlueDark)
                }
                state.credential.isBlank() -> {
                    PassIcon(Icons.Filled.PhonelinkRing, pulse = false)
                    Headline("Vincula este celular")
                    Steps(listOf("Identidad confirmada" to true, "Vincula este celular" to false))
                    BigButton("Vincular este dispositivo", onClick = actions::bind, enabled = !state.busy, container = Color.White, content = Movi.BlueDark)
                }
                state.paying -> {
                    PassIcon(Icons.Filled.Contactless, pulse = true)
                    Text("Acerca tu celular…", color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
                    Body("Mantenlo cerca del validador del bus hasta que termine.")
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp), color = Movi.Mint, trackColor = Color.White.copy(alpha = 0.25f))
                }
                result != null -> PayResult(state, result)
                else -> {
                    PassIcon(Icons.Filled.Contactless, pulse = false)
                    Headline("Acerca tu celular para pagar")
                    Body("Elige dónde subes: Corredor o Tren. Se cobra al instante.")
                    emergencyHint(state)?.let { Body(it) }
                    val p = state.wallet?.optJSONObject("pricing")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val fare = { base: Int -> p?.let { Texts.fareFor(state.profile, base, it) } }
                        OperatorButton("A", p?.let { fare(it.optInt("a")) }, p?.optInt("a"), Icons.Filled.DirectionsBus, Modifier.weight(1f), !state.busy) { actions.pay("A") }
                        OperatorButton("B", p?.let { fare(it.optInt("b")) }, p?.optInt("b"), Icons.Filled.Train, Modifier.weight(1f), !state.busy) { actions.pay("B") }
                    }
                }
            }
        }
    }
}

@Composable
private fun OperatorButton(op: String, fare: Int?, full: Int?, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(20.dp), color = Color.White,
        modifier = modifier.heightIn(min = 112.dp).semantics { contentDescription = "Pagar en " + Texts.operatorThe(op) + (fare?.let { ", tarifa " + Texts.money(it) } ?: "") }
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, tint = Movi.BlueDark, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(6.dp))
            Text(Texts.operatorName(op), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            if (fare != null) Text(Texts.money(fare), style = MaterialTheme.typography.titleLarge, color = Movi.BlueDark)
            if (fare != null && full != null && fare < full) Text(if (fare == 0) "Pase libre" else "Medio pasaje", style = MaterialTheme.typography.labelLarge, color = Movi.SuccessInk)
        }
    }
}

@Composable
private fun PayResult(state: PassengerState, r: org.json.JSONObject) {
    val op = r.optString("operator")
    when (r.optString("status")) {
        "APPROVED" -> {
            val e = r.optJSONObject("entry")
            PassIcon(Icons.Filled.CheckCircle, pulse = false, tint = Movi.Mint)
            Headline("¡Pago aprobado!")
            Text(Texts.money(e?.optInt("amount") ?: 0), color = Color.White, style = MaterialTheme.typography.displaySmall)
            Body("${Texts.operatorName(op)} · Saldo: ${Texts.money(e?.optInt("balance_after") ?: (state.estimatedBalance ?: 0))}")
            if (r.optBoolean("offline")) Body("Pagado sin conexión. Se registrará cuando vuelva internet.")
            val saved = (e?.optInt("transfer_discount") ?: 0) + (e?.optInt("profile_discount") ?: 0)
            if (saved > 0) Body("Ahorraste ${Texts.moneyInline(saved)} en este viaje.")
            if ((e?.optInt("advance") ?: 0) > 0) Body("Usamos ${Texts.moneyInline(e!!.optInt("advance"))} de tu pasaje de emergencia.")
            BigButton("Listo", onClick = { state.payResult = null }, container = Color.White, content = Movi.BlueDark)
        }
        "REPEATED" -> {
            PassIcon(Icons.Filled.CheckCircle, pulse = false)
            Headline("Este viaje ya se cobró")
            Body("Acabas de pagar en ${Texts.operatorThe(op)}. No se cobró dos veces.")
            BigButton("Entendido", onClick = { state.payResult = null }, container = Color.White, content = Movi.BlueDark)
        }
        "INSUFFICIENT" -> {
            PassIcon(Icons.Filled.Lock, pulse = false, tint = Movi.Sun)
            Headline("Saldo insuficiente")
            Body("Necesitas ${Texts.moneyInline(r.optInt("required"))} y tienes ${Texts.moneyInline(r.optInt("balance"))}. No se cobró nada." +
                if (r.optBoolean("offline")) " Sin conexión solo puedes usar tu saldo." else "")
            if (r.optBoolean("offline")) BigButton("Entendido", onClick = { state.payResult = null }, container = Color.White, content = Movi.BlueDark)
            else {
                BigButton("Recargar saldo", onClick = { state.payResult = null; state.tab = PassengerTab.TOPUP }, container = Color.White, content = Movi.BlueDark)
                TextButton(onClick = { state.payResult = null }) { Text("Volver", color = Color.White) }
            }
        }
        else -> {
            Headline("No se pudo cobrar")
            Body("No se cobró nada. Inténtalo otra vez.")
            BigButton("Volver", onClick = { state.payResult = null }, container = Color.White, content = Movi.BlueDark)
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
                    Text("Tu primer viaje fue en ${Texts.operatorThe(w.optString("origin_operator"))}. Sube al ${if (w.optString("origin_operator") == "A") "Tren" else "Corredor"} hasta las ${Texts.hour(end)}",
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
        SectionTitle("Descuentos")
        MenuRow(Icons.Filled.SwapHoriz, "Transbordo", "Al cambiar entre Corredor y Tren antes de 2 horas, ahorras S/ 0.50 una vez.", Movi.SuccessInk)
        MenuRow(Icons.Filled.School, "Medio pasaje",
            "Universitarios e institutos: de ${p.optInt("start_hour")}:00 a ${p.optInt("end_hour")}:00. Escolares: todo el día.", Color(0xFFB45309))
    }
}
