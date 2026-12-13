package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.PassengerState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(state: PassengerState) {
    Text("Toca un movimiento para ver su comprobante.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
    // Los filtros pasan a una segunda línea si no caben: ninguno queda cortado.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Todos", "Recargas", "Viajes", "Envíos y recibidos").forEach { label ->
            val selected = state.filter == label
            FilterChip(
                selected = selected, onClick = { state.filter = label },
                label = { Text(label, style = MaterialTheme.typography.titleSmall) },
                leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
    // Viajes pagados sin conexión: aparecen arriba como «Pendiente» hasta que el servidor los registre.
    if (state.offlineQueue.isNotEmpty() && (state.filter == "Todos" || state.filter == "Viajes")) Panel(color = Movi.WarnBg) {
        Text("Por registrar", style = MaterialTheme.typography.titleMedium, color = Movi.WarnInk)
        state.offlineQueue.sortedByDescending { it.optLong("at") }.forEach { t ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Viaje en ${Texts.operatorThe(t.optString("operator"))} · Pendiente", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                    Text(Texts.date(java.time.Instant.ofEpochMilli(t.optLong("at")).toString()), style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
                }
                Text("− " + Texts.money(t.optInt("amount")), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            }
        }
    }
    val entries = state.wallet?.optJSONArray("entries")
    val visible = (0 until (entries?.length() ?: 0)).map { entries!!.getJSONObject(it) }
        .filter { state.filter == "Todos" || Texts.filterOf(it) == state.filter }
    if (visible.isEmpty()) {
        EmptyMovements()
    } else {
        Panel {
            visible.forEachIndexed { i, e ->
                MovementRow(e) { state.receipt = e }
                if (i < visible.lastIndex) HorizontalDivider(color = Movi.Line)
            }
        }
    }
}
