package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState
import pe.moviwallet.passenger.connected.PassengerTab
import pe.moviwallet.passenger.ui.components.BalanceCard

@Composable
fun HomeScreen(state: PassengerState, actions: PassengerActions) {
    val wallet = state.wallet
    val balance = state.balance
    if (wallet == null || balance == null) {
        Panel { Text(if (state.busy) "Consultando tu saldo…" else "No pudimos mostrar tu saldo. Toca el botón de actualizar.", style = MaterialTheme.typography.bodyLarge) }
    } else {
        BalanceCard(balance, state.accountEmail, Texts.benefitName(wallet.optString("profile")))
    }

    EmergencyHomeCard(state, actions)

    // Accesos directos grandes.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickAction(Icons.Filled.Contactless, "Pagar pasaje", Movi.Blue, Modifier.weight(1f), enabled = wallet != null) { state.tab = PassengerTab.TRAVEL }
        QuickAction(Icons.AutoMirrored.Filled.Send, "Enviar saldo", Color(0xFF6B3FD6), Modifier.weight(1f), enabled = !state.busy && state.pending == null && wallet != null) {
            state.message = ""; state.dialog = Dialogs.SEND
        }
    }

    state.pending?.let { PendingCard(it, state, actions) }

    // Recarga rápida.
    Panel {
        SectionTitle("Recargar saldo")
        Text("Elige un monto. Se suma a tu saldo al instante.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(500, 1000, 2000).forEach { amount ->
                OutlinedButton(
                    onClick = { actions.topup(amount) },
                    enabled = !state.busy && state.pending == null && wallet != null,
                    modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, Movi.Blue.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Movi.InfoBg, contentColor = Movi.BlueDark),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.AddCard, contentDescription = null, modifier = Modifier.size(22.dp))
                        Text(Texts.money(amount), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    // Últimos movimientos.
    val entries = wallet?.optJSONArray("entries")
    SectionTitle("Últimos movimientos", action = if ((entries?.length() ?: 0) > 0) "Ver todos" else null, onAction = { state.tab = PassengerTab.HISTORY })
    if (entries == null || entries.length() == 0) {
        EmptyMovements()
    } else {
        Panel {
            for (i in 0 until minOf(entries.length(), 4)) {
                val e = entries.getJSONObject(i)
                MovementRow(e) { state.receipt = e }
                if (i < minOf(entries.length(), 4) - 1) HorizontalDivider(color = Movi.Line)
            }
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, tint: Color, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(22.dp), color = Color.White,
        border = BorderStroke(1.dp, Movi.Line), modifier = modifier.heightIn(min = 96.dp)
    ) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            IconBubble(icon, if (enabled) tint else Movi.InkMuted, 52.dp)
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, color = if (enabled) Movi.Ink else Movi.InkMuted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PendingCard(pending: JSONObject, state: PassengerState, actions: PassengerActions) {
    val isTransfer = pending.has("email")
    Panel(color = Movi.WarnBg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.HourglassTop, Movi.WarnInk, 44.dp, Color.White)
            Spacer(Modifier.width(12.dp))
            Text(
                if (isTransfer) "Tu último envío no terminó. Revisa el resultado antes de enviar otra vez."
                else "Tu última recarga no terminó. Revisa el resultado antes de recargar otra vez.",
                color = Movi.WarnInk, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)
            )
        }
        BigButton(if (isTransfer) "Consultar envío pendiente" else "Consultar recarga pendiente", onClick = actions::retryPending,
            enabled = !state.busy, container = Movi.WarnInk)
    }
}

@Composable
fun EmptyMovements() {
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBubble(Icons.Filled.Inbox, Movi.Blue, 64.dp)
            Spacer(Modifier.height(10.dp))
            Text("Todavía no hay movimientos", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            Text("Tus recargas, viajes y envíos aparecerán aquí.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, textAlign = TextAlign.Center)
        }
    }
}

/** Fila de un movimiento; se lee completa con TalkBack y abre el comprobante. */
@Composable
fun MovementRow(e: JSONObject, onClick: () -> Unit) {
    val income = Texts.isIncome(e)
    val (icon, tint) = when (e.optString("type")) {
        "TOPUP" -> Icons.Filled.AddCard to Movi.SuccessInk
        "RECEIVED" -> Icons.Filled.ArrowDownward to Movi.SuccessInk
        "SENT" -> Icons.Filled.ArrowUpward to Color(0xFF6B3FD6)
        else -> Icons.Filled.DirectionsBus to Movi.BlueDark
    }
    Surface(onClick = onClick, color = Color.Transparent, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().semantics { role = Role.Button }) {
        Row(Modifier.heightIn(min = 64.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, tint, 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(Texts.movement(e), style = MaterialTheme.typography.titleMedium, color = Movi.Ink, maxLines = 2)
                Text(Texts.date(e.optString("created_at")), style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
            }
            Spacer(Modifier.width(8.dp))
            Text(Texts.signedMoney(e), style = MaterialTheme.typography.titleMedium, color = if (income) Movi.SuccessInk else Movi.Ink)
        }
    }
}
