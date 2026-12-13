package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.ConnectedActivity
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

private val quick = listOf(500, 1000, 2000, 5000)
private const val MIN = 100
private const val MAX = 50000

/**
 * Recargar: 1) de dónde sale el dinero (tarjeta vinculada), 2) cuánto, 3) resumen y un solo
 * botón que repite el monto. El orden sigue la lectura natural de arriba hacia abajo.
 */
@Composable
fun TopupScreen(state: PassengerState, actions: PassengerActions) {
    state.pending?.let { PendingCard(it, state, actions) }

    // 1. Medio de pago
    Panel {
        SectionTitle("Pagas con")
        val card = state.card
        if (card == null) {
            MenuRow(Icons.Filled.CreditCard, "Aún no tienes una tarjeta", "Vincula tu tarjeta de débito o crédito para recargar al instante.", Movi.WarnInk)
            BigButton("Vincular tarjeta", onClick = { state.message = ""; state.dialog = Dialogs.CARD }, enabled = !state.busy, icon = Icons.Filled.AddCard)
        } else {
            MenuRow(Icons.Filled.CreditCard, card.optString("brand") + " •••• " + card.optString("last4"), "Vence " + card.optString("exp"), Movi.SuccessInk) {
                TextButton(onClick = { state.message = ""; state.dialog = Dialogs.CARD }, enabled = !state.busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cambiar") }
            }
        }
    }

    // 2. Monto
    var custom by rememberSaveable { mutableStateOf("") }
    val customCents = if (custom.isBlank()) null else ConnectedActivity.parseAmount(custom)
    val amount = customCents ?: state.topupAmount
    val valid = amount in MIN..MAX
    Panel {
        SectionTitle("¿Cuánto quieres recargar?")
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.forEach { value ->
                val selected = custom.isBlank() && state.topupAmount == value
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) Movi.Blue else Movi.InfoBg,
                    border = BorderStroke(1.5.dp, if (selected) Movi.Blue else Movi.Blue.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                        .selectable(selected, onClick = { custom = ""; state.topupAmount = value }, role = Role.RadioButton)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 14.dp)) {
                        Text(Texts.money(value).removeSuffix(".00"), style = MaterialTheme.typography.titleMedium,
                            color = if (selected) Color.White else Movi.BlueDark, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
        OutlinedTextField(
            custom, { custom = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(7) },
            label = { Text("Otro monto en soles") },
            supportingText = { Text(if (custom.isNotBlank() && !valid) "Elige entre S/ 1 y S/ 500" else "Desde S/ 1 hasta S/ 500") },
            isError = custom.isNotBlank() && !valid,
            prefix = { Text("S/ ") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
    }

    // 3. Resumen y confirmación
    Panel(color = Movi.InfoBg) {
        val balance = state.estimatedBalance ?: 0
        val repay = minOf(state.debt, if (valid) amount else 0)
        SummaryLine("Monto", if (valid) Texts.money(amount) else "—")
        if (repay > 0) SummaryLine("Paga tu pasaje de emergencia", "− " + Texts.money(repay))
        SummaryLine("Tu saldo quedará en", if (valid) Texts.money(balance + amount - repay) else "—", strong = true)
        BigButton(
            if (valid) "Recargar ${Texts.money(amount)}" else "Recargar",
            onClick = { actions.topup(amount); custom = "" },
            enabled = valid && state.card != null && !state.busy && state.pending == null,
            icon = Icons.Filled.Lock
        )
        Text("Cobramos a tu tarjeta solo cuando tocas Recargar.", style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
    }
}

@Composable
private fun SummaryLine(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = Movi.Ink, modifier = Modifier.weight(1f))
        Text(value, style = if (strong) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, color = Movi.Ink)
    }
}
