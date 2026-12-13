package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.PassengerState

@Composable
fun HistoryScreen(state: PassengerState) {
    Text("Toca un movimiento para ver su comprobante.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
