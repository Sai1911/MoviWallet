package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

@Composable
fun AccountScreen(state: PassengerState, actions: PassengerActions) {
    val wallet = state.wallet
    val name = wallet?.optString("name").orEmpty()

    // Perfil
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).background(Movi.Blue, CircleShape), contentAlignment = Alignment.Center) {
                Text(name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "M" },
                    color = Color.White, style = MaterialTheme.typography.headlineSmall)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge, color = Movi.Ink)
                Text(state.accountEmail, style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
            }
        }
        if (wallet?.optBoolean("verified") == true) {
            StatusChip("Correo verificado", Movi.SuccessInk, Movi.SuccessBg, Icons.Filled.MarkEmailRead)
        } else {
            SoftButton("Verificar correo", onClick = { state.message = ""; state.dialog = Dialogs.VERIFY }, enabled = !state.busy, icon = Icons.Filled.Email)
        }
    }

    BenefitsSection(state, actions)

    EmergencySection(state, actions)

    // Accesibilidad y ayuda
    Panel {
        SectionTitle("Preferencias")
        MenuRow(Icons.Filled.TextIncrease, "Letra más grande", "Agranda los textos de la app", onClick = { actions.setLargeText(!state.largeText) }) {
            Switch(checked = state.largeText, onCheckedChange = null)
        }
        MenuRow(Icons.AutoMirrored.Filled.HelpOutline, "Ayuda", "Cómo funciona MoviWallet", onClick = { state.dialog = Dialogs.HELP })
        MenuRow(Icons.AutoMirrored.Filled.Logout, "Salir", "Cerrar sesión en este celular", Movi.ErrorInk, onClick = { state.dialog = Dialogs.LOGOUT })
    }
}

private data class BenefitOption(val kind: String, val icon: ImageVector, val tint: Color)

private val options = listOf(
    BenefitOption("IDENTITY", Icons.Filled.Badge, Movi.BlueDark),
    BenefitOption("UNIVERSITARIO", Icons.Filled.School, Color(0xFFB45309)),
    BenefitOption("INSTITUTO", Icons.Filled.School, Color(0xFF6B3FD6)),
    BenefitOption("ESCOLAR", Icons.Filled.School, Color(0xFF00788A)),
    BenefitOption("PNP", Icons.Filled.LocalPolice, Movi.Navy),
    BenefitOption("CONADIS", Icons.Filled.Accessible, Movi.SuccessInk)
)

@Composable
private fun BenefitsSection(state: PassengerState, actions: PassengerActions) {
    val approved = state.identityApproved
    var kind by rememberSaveable(approved) { mutableStateOf(if (approved) "UNIVERSITARIO" else "IDENTITY") }
    var reference by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }

    Panel {
        SectionTitle("Identidad y beneficios")
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(if (approved) Icons.Filled.CheckCircle else Icons.Filled.HourglassTop, if (approved) Movi.SuccessInk else Movi.WarnInk, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (approved) "Identidad confirmada" else "Paso 1: confirma tu identidad", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                Text(
                    if (approved) "Ya puedes pagar con tu celular y pedir medio pasaje o pase libre."
                    else "Escribe tu DNI y lo confirmamos al instante. Luego podrás pagar con tu celular y pedir un beneficio.",
                    style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted
                )
            }
        }

        Text("¿Qué quieres solicitar?", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                val selected = kind == o.kind
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) Movi.InfoBg else Color.White,
                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Movi.Blue else Movi.Line),
                    modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = { kind = o.kind }, role = Role.RadioButton)
                ) {
                    Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(o.icon, o.tint, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Texts.benefitName(o.kind), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
                            Text(Texts.benefitHint(o.kind), style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
                        }
                        RadioButton(selected = selected, onClick = null)
                    }
                }
            }
        }

        Field(reference, { reference = it }, if (kind == "IDENTITY") "Número de DNI" else "Número de carné o constancia", Icons.Filled.Badge,
            KeyboardOptions(imeAction = ImeAction.Next))
        OutlinedTextField(
            evidence, { evidence = it },
            label = { Text("Cuéntanos tu caso") },
            supportingText = { Text("Por ejemplo: dónde estudias o qué carné tienes. Mínimo 10 caracteres.") },
            minLines = 2, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
        )
        Text("Fotos (opcional)", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
        PhotoButton("Agregar foto del documento", "Foto del documento lista · Quitar", state.doc != null, Icons.Filled.CameraAlt, enabled = !state.busy, onClick = actions::pickDocument)
        PhotoButton("Agregar foto de tu rostro", "Foto de tu rostro lista · Quitar", state.portrait != null, Icons.Filled.Face, enabled = !state.busy, onClick = actions::pickPortrait)
        Text("Solo el equipo que revisa tu solicitud puede ver tus fotos.", style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
        BigButton("Enviar solicitud", onClick = {
            actions.submitApplication(kind, reference, evidence) { reference = ""; evidence = "" }
        }, enabled = !state.busy && evidence.trim().length >= 10 && reference.isNotBlank())
    }

    val list = state.wallet?.optJSONArray("applications")
    if (list != null && list.length() > 0) {
        Panel {
            SectionTitle("Mis solicitudes")
            for (i in 0 until list.length()) {
                Request(list.getJSONObject(i))
                if (i < list.length() - 1) HorizontalDivider(color = Movi.Line)
            }
        }
    }
}

@Composable
private fun PhotoButton(label: String, attachedLabel: String, attached: Boolean, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    SoftButton(
        if (attached) attachedLabel else label,
        onClick = onClick, enabled = enabled,
        icon = if (attached) Icons.Filled.Close else icon,
        ink = if (attached) Movi.SuccessInk else Movi.BlueDark
    )
}

@Composable
private fun Request(a: JSONObject) {
    val status = a.optString("effective_status")
    val (ink, bg, icon) = when (status) {
        "APPROVED" -> Triple(Movi.SuccessInk, Movi.SuccessBg, Icons.Filled.CheckCircle)
        "PENDING" -> Triple(Movi.WarnInk, Movi.WarnBg, Icons.Filled.HourglassTop)
        else -> Triple(Movi.ErrorInk, Movi.ErrorBg, Icons.Filled.ErrorOutline)
    }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(Texts.benefitName(a.optString("kind")), style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
        StatusChip(Texts.statusName(status), ink, bg, icon)
        val reason = a.optString("reason", "").takeUnless { it == "null" || it.isBlank() }
        if (reason != null) Text(reason, style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
    }
}
