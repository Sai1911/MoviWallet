package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.CreditCardOff
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

private fun cardName(state: PassengerState) = state.card?.let { it.optString("brand") + " •••• " + it.optString("last4") }

/** Aviso en Inicio: deuda pendiente, adelanto disponible o invitación a activarlo. */
@Composable
fun EmergencyHomeCard(state: PassengerState, actions: PassengerActions) {
    val advance = state.advance ?: return
    when {
        advance.optBoolean("blocked") -> Panel(color = Movi.ErrorBg) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.Block, Movi.ErrorInk, 44.dp, Color.White)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Pasaje de emergencia pausado", style = MaterialTheme.typography.titleMedium, color = Movi.ErrorInk)
                    Text("Tu tarjeta rechazó el cobro de ${Texts.money(state.debt)}. Recarga saldo o vincula otra tarjeta para volver a usarlo.",
                        style = MaterialTheme.typography.bodyLarge, color = Movi.ErrorInk)
                }
            }
            SoftButton("Cambiar tarjeta", onClick = { state.message = ""; state.dialog = Dialogs.CARD }, enabled = !state.busy, icon = Icons.Filled.CreditCard, ink = Movi.ErrorInk)
        }
        state.debt > 0 -> Panel(color = Movi.WarnBg) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.EventAvailable, Movi.WarnInk, 44.dp, Color.White)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Debes ${Texts.money(state.debt)} de tu pasaje de emergencia", style = MaterialTheme.typography.titleMedium, color = Movi.WarnInk)
                    Text("Se paga solo con tu próxima recarga. Si no recargas, el ${Texts.dueDate(advance.optString("dueAt"))} se cobra a tu ${cardName(state)}.",
                        style = MaterialTheme.typography.bodyLarge, color = Movi.WarnInk)
                }
            }
            BigButton("Pagar ahora con mi tarjeta", onClick = actions::payAdvance, enabled = !state.busy, icon = Icons.Filled.CreditCard, container = Movi.WarnInk)
        }
        state.card != null -> Surface(color = Movi.SuccessBg, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = Movi.SuccessInk)
                Spacer(Modifier.width(10.dp))
                Text("Pasaje de emergencia activo: hasta ${Texts.money(advance.optInt("available"))} si te falta saldo.",
                    style = MaterialTheme.typography.bodyLarge, color = Movi.SuccessInk)
            }
        }
        state.identityApproved -> Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.AutoMirrored.Filled.DirectionsWalk, Movi.Blue, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("¿Te quedaste sin saldo?", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                    Text("Activa tu pasaje de emergencia y no tendrás que ir a pie.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
                }
            }
            SoftButton("Activar pasaje de emergencia", onClick = { state.message = ""; state.dialog = Dialogs.CARD }, enabled = !state.busy, icon = Icons.Filled.CreditCard)
        }
        else -> Unit
    }
}

/** Sección completa en Mi cuenta. */
@Composable
fun EmergencySection(state: PassengerState, actions: PassengerActions) {
    val advance = state.advance ?: return
    Panel {
        SectionTitle("Pasaje de emergencia")
        MenuRow(Icons.AutoMirrored.Filled.DirectionsWalk, "Viaja aunque te falte saldo", "Te adelantamos tus pasajes hasta ${Texts.money(advance.optInt("limit"))}, sin intereses.")
        MenuRow(Icons.Filled.Savings, "Se paga solo", "Tu próxima recarga cubre primero lo adelantado.")
        MenuRow(Icons.Filled.EventAvailable, "Plazo de 3 días", "Si no recargas, lo cobramos a tu tarjeta. Mientras debas, no puedes enviar saldo.")
        when {
            !state.identityApproved -> Text("Primero confirma tu identidad para activarlo.", style = MaterialTheme.typography.bodyLarge, color = Movi.WarnInk)
            state.card == null -> BigButton("Vincular tarjeta", onClick = { state.message = ""; state.dialog = Dialogs.CARD }, enabled = !state.busy, icon = Icons.Filled.CreditCard)
            else -> {
                MenuRow(Icons.Filled.CreditCard, cardName(state)!!, "Vence " + state.card!!.optString("exp"), Movi.SuccessInk)
                Text(
                    if (state.debt > 0) "Debes ${Texts.money(state.debt)}. Disponible: ${Texts.money(advance.optInt("available"))}."
                    else "Disponible: ${Texts.money(advance.optInt("available"))}.",
                    style = MaterialTheme.typography.titleMedium, color = Movi.Ink
                )
                if (state.debt > 0) BigButton("Pagar ahora con mi tarjeta", onClick = actions::payAdvance, enabled = !state.busy, icon = Icons.Filled.CreditCard)
                else SoftButton("Quitar tarjeta", onClick = actions::removeCard, enabled = !state.busy, icon = Icons.Filled.CreditCardOff, ink = Movi.ErrorInk)
            }
        }
    }
}

/** Línea para la pantalla Viajar cuando el adelanto está disponible. */
fun emergencyHint(state: PassengerState): String? {
    val a = state.advance ?: return null
    if (state.card == null || a.optBoolean("blocked") || a.optInt("available") <= 0) return null
    return "Si tu saldo no alcanza, usamos tu pasaje de emergencia (hasta ${Texts.money(a.optInt("available"))})."
}

