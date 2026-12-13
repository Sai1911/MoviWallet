package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.Page
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

/** Confirmar identidad: un solo dato obligatorio (el DNI) y un botón. */
@Composable
fun IdentityPage(state: PassengerState, actions: PassengerActions) {
    var dni by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.Bolt, Movi.Blue, 48.dp)
            Spacer(Modifier.width(12.dp))
            Text("Escribe tu DNI y lo comparamos al instante con el registro de identidad. Si no te encontramos, una persona del equipo lo revisa.",
                style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(
            dni, { dni = it.filter(Char::isDigit).take(8) },
            label = { Text("Número de DNI") },
            supportingText = { Text("8 números, el mismo con el que creaste tu cuenta") },
            leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done)
        )
        OptionalExtras(state, actions, note) { note = it }
        BigButton("Confirmar identidad", onClick = {
            actions.submitApplication("IDENTITY", dni, note) { dni = ""; note = ""; state.page = Page.NONE }
        }, enabled = !state.busy && dni.length == 8)
    }
}

private data class Benefit(val kind: String, val icon: ImageVector, val tint: Color, val field: String)

private val benefits = listOf(
    Benefit("UNIVERSITARIO", Icons.Filled.School, Color(0xFFB45309), "Código de estudiante"),
    Benefit("INSTITUTO", Icons.Filled.School, Color(0xFF6B3FD6), "Código de estudiante"),
    Benefit("ESCOLAR", Icons.Filled.School, Color(0xFF00788A), "Código del escolar o constancia"),
    Benefit("PNP", Icons.Filled.LocalPolice, Movi.Navy, "Número de carné policial"),
    Benefit("CONADIS", Icons.Filled.Accessible, Movi.SuccessInk, "Número de carné CONADIS")
)

/** Beneficios: primero elige cuál, luego aparece solo el dato que corresponde. */
@Composable
fun BenefitsPage(state: PassengerState, actions: PassengerActions) {
    if (!state.identityApproved) {
        Panel(color = Movi.WarnBg) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.Lock, Movi.WarnInk, 44.dp, Color.White)
                Spacer(Modifier.width(12.dp))
                Text("Primero confirma tu identidad. Después podrás pedir medio pasaje o pase libre.", color = Movi.WarnInk,
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
            BigButton("Confirmar mi identidad", onClick = { state.page = Page.IDENTITY }, container = Movi.WarnInk)
        }
        return
    }
    var kind by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val statusOf = state.applications.filter { it.optString("effective_status") in setOf("PENDING", "APPROVED") }
        .associate { it.optString("kind") to it.optString("effective_status") }

    Panel {
        SectionTitle("¿Cuál te corresponde?")
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            benefits.forEach { b ->
                val status = statusOf[b.kind]
                val taken = status != null
                val selected = kind == b.kind
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) Movi.InfoBg else Color.White,
                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Movi.Blue else Movi.Line),
                    modifier = Modifier.fillMaxWidth().selectable(selected = selected, enabled = !taken, onClick = { kind = b.kind; reference = "" }, role = Role.RadioButton)
                ) {
                    Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(b.icon, b.tint, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Texts.benefitName(b.kind), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                            Text(Texts.benefitHint(b.kind), style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
                        }
                        when (status) {
                            "APPROVED" -> StatusChip("Activo", Movi.SuccessInk, Movi.SuccessBg, Icons.Filled.CheckCircle)
                            "PENDING" -> StatusChip("En revisión", Movi.WarnInk, Movi.WarnBg, Icons.Filled.HourglassTop)
                            else -> RadioButton(selected = selected, onClick = null)
                        }
                    }
                }
            }
        }
    }

    val chosen = benefits.firstOrNull { it.kind == kind }
    if (chosen != null) Panel {
        SectionTitle("Tus datos")
        Text("Lo comprobamos con el registro oficial de tu DNI. Si no te encontramos, una persona del equipo lo revisa.",
            style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
        OutlinedTextField(
            reference, { reference = it.take(40) },
            label = { Text(chosen.field) },
            leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done)
        )
        OptionalExtras(state, actions, note) { note = it }
        BigButton("Enviar solicitud", onClick = {
            actions.submitApplication(chosen.kind, reference, note) { reference = ""; note = ""; kind = ""; state.page = Page.NONE }
        }, enabled = !state.busy && reference.trim().length >= 3)
    }
}

/** Comentario y fotos opcionales, plegados para no recargar el formulario. */
@Composable
private fun OptionalExtras(state: PassengerState, actions: PassengerActions, note: String, onNote: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(state.doc != null || state.portrait != null) }
    if (!open) {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Agregar fotos o un comentario (opcional)", style = MaterialTheme.typography.titleSmall)
        }
        return
    }
    OutlinedTextField(
        note, { onNote(it.take(500)) },
        label = { Text("Comentario para el equipo (opcional)") },
        minLines = 2, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
    )
    PhotoButton("Agregar foto del documento", "Foto del documento lista · Quitar", state.doc != null, Icons.Filled.CameraAlt, !state.busy, actions::pickDocument)
    PhotoButton("Agregar foto de tu rostro", "Foto de tu rostro lista · Quitar", state.portrait != null, Icons.Filled.Face, !state.busy, actions::pickPortrait)
    Text("Las fotos solo las ve quien revisa tu solicitud.", style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
}

@Composable
private fun PhotoButton(label: String, attachedLabel: String, attached: Boolean, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    SoftButton(
        if (attached) attachedLabel else label, onClick = onClick, enabled = enabled,
        icon = if (attached) Icons.Filled.Close else icon,
        ink = if (attached) Movi.SuccessInk else Movi.BlueDark
    )
}

@Composable
fun EmergencyPage(state: PassengerState, actions: PassengerActions) {
    EmergencySection(state, actions)
}
