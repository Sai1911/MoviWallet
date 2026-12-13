package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.Page
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

/**
 * Mi cuenta: un resumen corto con una fila por tema. Cada trámite largo (identidad,
 * beneficios, pasaje de emergencia) se abre en su propia pantalla para no mezclar formularios.
 */
@Composable
fun AccountScreen(state: PassengerState, actions: PassengerActions) {
    ProfileCard(state)

    Panel {
        SectionTitle("Identidad y beneficios")
        IdentityRow(state)
        if (state.identityApproved) {
            val active = state.profile != "NORMAL"
            MenuRow(
                Icons.Filled.School,
                if (active) Texts.benefitName(state.profile) else "Medio pasaje o pase libre",
                if (active) "Beneficio activo · ${Texts.benefitHint(state.profile)}" else "Solicítalo si eres estudiante, policía o tienes carné CONADIS",
                if (active) Movi.SuccessInk else Color(0xFFB45309),
                onClick = { state.message = ""; state.page = Page.BENEFITS }
            ) { Chevron() }
        }
        val requests = state.applications.filter { it.optString("effective_status") != "APPROVED" }.take(3)
        if (requests.isNotEmpty()) {
            HorizontalDivider(color = Movi.Line)
            Text("Mis solicitudes", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            requests.forEach { RequestRow(it) }
        }
    }

    Panel {
        SectionTitle("Pagos")
        val card = state.card
        if (card == null) {
            MenuRow(Icons.Filled.CreditCard, "Vincular tarjeta", "Débito o crédito, para recargar al instante", Movi.Blue,
                onClick = { state.message = ""; state.dialog = Dialogs.CARD }) { Chevron() }
        } else {
            MenuRow(Icons.Filled.CreditCard, card.optString("brand") + " •••• " + card.optString("last4"), "Vence " + card.optString("exp") + " · recargas y pasaje de emergencia", Movi.SuccessInk) {
                TextButton(onClick = actions::removeCard, enabled = !state.busy && state.debt == 0, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Quitar", color = if (state.debt == 0) Movi.ErrorInk else Movi.InkMuted)
                }
            }
            if (state.debt > 0) Text("Podrás quitarla cuando pagues tu pasaje de emergencia.", style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
        }
        state.advance?.let { advance ->
            MenuRow(
                Icons.AutoMirrored.Filled.DirectionsWalk, "Pasaje de emergencia",
                when {
                    state.debt > 0 -> "Debes ${Texts.moneyInline(state.debt)}"
                    card != null && state.identityApproved -> "Disponible hasta ${Texts.moneyInline(advance.optInt("available"))}"
                    else -> "Viaja aunque te falte saldo"
                },
                if (state.debt > 0) Movi.WarnInk else Movi.Blue,
                onClick = { state.message = ""; state.page = Page.EMERGENCY }
            ) { Chevron() }
        }
    }

    Panel {
        SectionTitle("Preferencias")
        MenuRow(Icons.Filled.TextIncrease, "Letra más grande", "Agranda los textos de la app", onClick = { actions.setLargeText(!state.largeText) }) {
            Switch(
                checked = state.largeText, onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    uncheckedThumbColor = Movi.InkMuted, uncheckedTrackColor = Color.White, uncheckedBorderColor = Movi.InkMuted,
                    checkedTrackColor = Movi.Blue
                )
            )
        }
        MenuRow(Icons.Filled.Key, "Cambiar contraseña", "Necesitas tu contraseña actual", onClick = { state.message = ""; state.dialog = Dialogs.PASSWORD }) { Chevron() }
        MenuRow(Icons.AutoMirrored.Filled.HelpOutline, "Ayuda", "Cómo funciona MoviWallet", onClick = { state.dialog = Dialogs.HELP }) { Chevron() }
        MenuRow(Icons.AutoMirrored.Filled.Logout, "Salir", "Cerrar sesión en este celular", Movi.ErrorInk, onClick = { state.dialog = Dialogs.LOGOUT })
    }
}

@Composable
private fun ProfileCard(state: PassengerState) {
    val name = state.wallet?.optString("name").orEmpty()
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
        if (state.wallet?.optBoolean("verified") == true) {
            StatusChip("Correo verificado", Movi.SuccessInk, Movi.SuccessBg, Icons.Filled.MarkEmailRead)
        } else {
            SoftButton("Verificar mi correo", onClick = { state.message = ""; state.dialog = Dialogs.VERIFY }, enabled = !state.busy, icon = Icons.Filled.Email)
        }
    }
}

@Composable
private fun IdentityRow(state: PassengerState) {
    val pending = state.applications.any { it.optString("kind") == "IDENTITY" && it.optString("effective_status") == "PENDING" }
    when {
        state.identityApproved -> MenuRow(Icons.Filled.CheckCircle, "Identidad confirmada", "Ya puedes pagar con tu celular", Movi.SuccessInk)
        pending -> MenuRow(Icons.Filled.HourglassTop, "Identidad en revisión", "Te avisaremos aquí cuando esté lista", Movi.WarnInk)
        else -> {
            MenuRow(Icons.Filled.Badge, "Confirma tu identidad", "Solo necesitas tu DNI. Es el primer paso para pagar con tu celular.", Movi.WarnInk)
            BigButton("Confirmar mi identidad", onClick = { state.message = ""; state.page = Page.IDENTITY }, enabled = !state.busy, icon = Icons.Filled.Badge)
        }
    }
}

@Composable
fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Movi.InkMuted)

/** Una solicitud con su estado en texto (no solo color) y el motivo cuando hay uno. */
@Composable
fun RequestRow(a: JSONObject) {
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
