package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.PassengerState

/**
 * Movimientos como lista perezosa (LazyColumn): solo se dibujan las filas visibles, así el historial
 * sigue fluido aunque crezca. La cabecera (barra superior, avisos y filtros) llega como [header].
 */
@Composable
fun HistoryList(state: PassengerState, modifier: Modifier = Modifier, header: @Composable () -> Unit) {
    val entries = state.wallet?.optJSONArray("entries")
    val visible = remember(entries, state.filter) {
        (0 until (entries?.length() ?: 0)).map { entries!!.getJSONObject(it) }
            .filter { state.filter == "Todos" || Texts.filterOf(it) == state.filter }
    }
    val pending = if (state.filter == "Todos" || state.filter == "Viajes") state.offlineQueue.sortedByDescending { it.optLong("at") } else emptyList()
    val list = rememberLazyListState()
    LaunchedEffect(state.filter) { list.scrollToItem(0) }
    LazyColumn(modifier, state = list, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item(key = "cabecera") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                header()
                HistoryFilters(state)
                Spacer(Modifier.height(0.dp))
            }
        }
        // Viajes pagados sin conexión: aparecen arriba como «Pendiente» hasta que el servidor los registre.
        if (pending.isNotEmpty()) {
            item(key = "por-registrar") {
                Text("Por registrar", style = MaterialTheme.typography.titleMedium, color = Movi.WarnInk, modifier = Modifier.padding(bottom = 8.dp))
            }
            itemsIndexed(pending, key = { _, t -> "p-" + t.optString("id") }) { i, t ->
                Segment(i, pending.size, Movi.WarnBg) {
                    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Viaje en ${Texts.operatorThe(t.optString("operator"))} · Pendiente", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                            Text(Texts.date(java.time.Instant.ofEpochMilli(t.optLong("at")).toString()), style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
                        }
                        Text("− " + Texts.money(t.optInt("amount")), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                    }
                }
            }
            item(key = "separador") { Spacer(Modifier.height(16.dp)) }
        }
        if (visible.isEmpty()) item(key = "vacio") { EmptyMovements() }
        else itemsIndexed(visible, key = { _, e -> e.optString("id") }) { i, e ->
            Segment(i, visible.size, Color.White) { MovementRow(e) { state.receipt = e } }
        }
        // Espacio para que el aviso inferior no tape la última fila.
        item(key = "pie") { Spacer(Modifier.height(if (state.message.isNotBlank()) 88.dp else 8.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryFilters(state: PassengerState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    }
}

/** Una fila de la lista con el aspecto de tarjeta: la primera y la última redondean sus esquinas. */
@Composable
private fun Segment(index: Int, count: Int, color: Color, content: @Composable () -> Unit) {
    val r = 22.dp
    val shape = RoundedCornerShape(
        topStart = if (index == 0) r else 0.dp, topEnd = if (index == 0) r else 0.dp,
        bottomStart = if (index == count - 1) r else 0.dp, bottomEnd = if (index == count - 1) r else 0.dp
    )
    Surface(color = color, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = if (index == 0) 12.dp else 0.dp, bottom = if (index == count - 1) 12.dp else 0.dp)) {
            Box(Modifier.padding(vertical = 6.dp)) { content() }
            if (index < count - 1) HorizontalDivider(color = Movi.Line)
        }
    }
}
