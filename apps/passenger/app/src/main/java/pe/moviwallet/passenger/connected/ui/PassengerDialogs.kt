package pe.moviwallet.passenger.connected.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import pe.moviwallet.passenger.connected.ConnectedActivity
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState

@Composable
fun PassengerDialogs(state: PassengerState, actions: PassengerActions) {
    when (state.dialog) {
        Dialogs.SEND -> SendDialog(state, actions)
        Dialogs.VERIFY, Dialogs.RESET -> CodeDialog(state, actions, state.dialog)
        Dialogs.PASSWORD -> PasswordDialog(state, actions)
        Dialogs.HELP -> HelpDialog { state.dialog = Dialogs.NONE }
        Dialogs.CARD -> CardDialog(state, actions)
        Dialogs.REVOKE -> ConfirmDialog(
            "¿Desvincular este celular?",
            "Ya no podrás pagar con este celular hasta vincularlo otra vez. Tu saldo no cambia.",
            "Desvincular", onConfirm = actions::revoke, onDismiss = { state.dialog = Dialogs.NONE }, busy = state.busy
        )
        Dialogs.LOGOUT -> ConfirmDialog(
            "¿Salir de tu cuenta?",
            "Tu saldo queda guardado. Para volver, ingresa con tu correo y contraseña.",
            "Salir", onConfirm = actions::logout, onDismiss = { state.dialog = Dialogs.NONE }, busy = state.busy
        )
    }
    state.receipt?.let { ReceiptDialog(it) { state.receipt = null } }
}

@Composable
private fun SendDialog(state: PassengerState, actions: PassengerActions) {
    val amount = ConnectedActivity.parseAmount(state.amountText)
    val valid = amount in 1..1000000 && state.destination.contains("@") && state.pending == null
    val close = { if (!state.busy) { state.dialog = Dialogs.NONE; state.confirmSend = false } }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (state.confirmSend) "Revisa antes de enviar" else "Enviar saldo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.confirmSend) {
                    Text("Vas a enviar", style = MaterialTheme.typography.bodyLarge)
                    Text(Texts.money(amount), style = MaterialTheme.typography.headlineLarge, color = Movi.BlueDark)
                    Text("a ${state.destination}", style = MaterialTheme.typography.titleMedium)
                    Text("Revisa bien el correo: el envío no se puede deshacer.", style = MaterialTheme.typography.bodyLarge, color = Movi.WarnInk)
                } else {
                    Text("Pasa saldo a otra persona con cuenta MoviWallet.", style = MaterialTheme.typography.bodyLarge)
                    OutlinedTextField(state.destination, { state.destination = it.trim() }, label = { Text("Correo de destino") },
                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) }, singleLine = true, shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                    OutlinedTextField(state.amountText, { state.amountText = it.take(10) }, label = { Text("Monto en soles") },
                        leadingIcon = { Icon(Icons.Filled.Payments, contentDescription = null) }, supportingText = { Text("Ejemplo: 3.50") },
                        singleLine = true, shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
        },
        confirmButton = {
            Button(enabled = !state.busy && valid, onClick = {
                if (state.confirmSend) actions.transferReviewed() else state.confirmSend = true
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (state.confirmSend) "Confirmar" else "Revisar") }
        },
        dismissButton = {
            TextButton(enabled = !state.busy, onClick = {
                if (state.confirmSend) state.confirmSend = false else close()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (state.confirmSend) "Corregir" else "Cancelar") }
        }
    )
}

@Composable
private fun CodeDialog(state: PassengerState, actions: PassengerActions, purpose: String) {
    var address by remember(purpose) { mutableStateOf(if (purpose == Dialogs.VERIFY) state.accountEmail else "") }
    var code by remember(purpose) { mutableStateOf("") }
    var password by remember(purpose) { mutableStateOf("") }
    val close = { if (!state.busy) state.dialog = Dialogs.NONE }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (purpose == Dialogs.VERIFY) "Verificar correo" else "Recuperar contraseña") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("1. Pide un código. 2. Revisa tu correo. 3. Escribe el código aquí.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(address, { address = it.trim() }, enabled = purpose != Dialogs.VERIFY && !state.busy,
                    label = { Text("Correo de tu cuenta") }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedButton(enabled = !state.busy && address.isNotBlank(), onClick = { actions.requestCode(address, purpose) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Enviarme un código") }
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(8) }, label = { Text("Código de 8 dígitos") },
                    leadingIcon = { Icon(Icons.Filled.Pin, contentDescription = null) }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (purpose == Dialogs.RESET) OutlinedTextField(password, { password = it }, label = { Text("Nueva contraseña") },
                    supportingText = { Text("Mínimo 12 caracteres") }, visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (state.message.isNotBlank()) Text(state.message, style = MaterialTheme.typography.bodyLarge, color = Movi.InfoInk,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        },
        confirmButton = {
            Button(enabled = !state.busy && code.length == 8 && (purpose != Dialogs.RESET || password.length >= 12),
                onClick = { actions.confirmCode(address, purpose, code, password) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Confirmar") }
        },
        dismissButton = { TextButton(enabled = !state.busy, onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}

/** Cambio de contraseña con la sesión abierta. No necesita correo: pide la contraseña actual. */
@Composable
private fun PasswordDialog(state: PassengerState, actions: PassengerActions) {
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val close = { if (!state.busy) state.dialog = Dialogs.NONE }
    val mismatch = repeat.isNotEmpty() && repeat != password
    val same = password.isNotEmpty() && password == current
    val field = @Composable { value: String, onChange: (String) -> Unit, label: String, hint: String?, error: Boolean ->
        OutlinedTextField(value, onChange, label = { Text(label) }, supportingText = hint?.let { { Text(it) } }, isError = error,
            visualTransformation = PasswordVisualTransformation(), singleLine = true, enabled = !state.busy,
            shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth())
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Cambiar contraseña") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(current, { current = it }, "Contraseña actual", null, false)
                field(password, { password = it }, "Contraseña nueva", if (same) "Debe ser distinta de la actual" else "Mínimo 12 caracteres", same)
                field(repeat, { repeat = it }, "Repite la contraseña nueva", if (mismatch) "No coincide con la nueva" else null, mismatch)
                Text("Este celular sigue dentro. Se cerrará tu sesión en los demás.", style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
                if (state.message.isNotBlank()) Text(state.message, style = MaterialTheme.typography.bodyLarge, color = Movi.ErrorInk,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        },
        confirmButton = {
            Button(enabled = !state.busy && current.isNotEmpty() && password.length >= 12 && password == repeat && !same,
                onClick = { actions.changePassword(current, password) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Guardar") }
        },
        dismissButton = { TextButton(enabled = !state.busy, onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, busy: Boolean) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(onClick = onConfirm, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Movi.ErrorInk),
                modifier = Modifier.heightIn(min = 48.dp)) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}

/** Ayuda en lenguaje simple. Aquí quedan las condiciones del servicio, fuera de las pantallas de uso diario. */
@Composable
private fun HelpDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ayuda") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HelpItem("¿Cómo pago mi pasaje?", "Confirma tu identidad y vincula tu celular. Luego toca Pagar, elige Corredor o Tren y acerca tu celular. Se cobra al instante, sin volver a pedir tu huella.")
                HelpItem("¿Qué significan los colores del saldo?", "Rojo con una barra: saldo bajo, menos de S/ 5. Ámbar con dos barras: saldo medio, de S/ 5 a S/ 9.99. Verde con tres barras: saldo óptimo, desde S/ 10. El color es una guía; no asegura un número de viajes.")
                HelpItem("¿Qué es el pasaje de emergencia?", "Si te quedas sin saldo, te adelantamos tus pasajes hasta S/ 10, sin intereses. Se paga solo con tu próxima recarga; si no recargas en 3 días, se cobra a tu tarjeta vinculada. Mientras debas, no puedes enviar saldo.")
                HelpItem("¿Qué es el transbordo?", "Si cambias entre Corredor y Tren antes de 2 horas, el segundo pasaje cuesta S/ 0.50 menos. Se aplica una vez.")
                HelpItem("¿Cómo se revisan mis solicitudes?", "Al enviarla, confirmamos tus datos al instante con el padrón de identidad y los registros de matrícula, policía o discapacidad. Si no te encontramos, una persona del equipo la revisa. El resultado aparece en Mi cuenta.")
                HelpItem("¿Mi huella sale del celular?", "No. Tu huella o tu rostro solo abren tu billetera dentro de tu celular; MoviWallet nunca los recibe.")
            }
        },
        confirmButton = { Button(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Entendido") } }
    )
}

@Composable
private fun HelpItem(q: String, a: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(q, style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
        Text(a, style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
    }
}

@Composable
private fun ReceiptDialog(e: JSONObject, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Comprobante") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Texts.movement(e), style = MaterialTheme.typography.titleLarge, color = Movi.Ink)
                Text(Texts.signedMoney(e), style = MaterialTheme.typography.headlineMedium,
                    color = if (Texts.isIncome(e)) Movi.SuccessInk else Movi.Ink)
                HorizontalDivider(color = Movi.Line)
                Line("Fecha", Texts.date(e.optString("created_at")))
                if (e.optInt("profile_discount") > 0) Line("Descuento por beneficio", Texts.money(e.optInt("profile_discount")))
                if (e.optInt("transfer_discount") > 0) Line("Descuento por transbordo", Texts.money(e.optInt("transfer_discount")))
                if (e.optInt("advance") > 0) Line("Pasaje adelantado", Texts.money(e.optInt("advance")))
                Line("Saldo después", Texts.money(e.optInt("balance_after")))
                Line("Código de operación", e.optString("id"))
            }
        },
        confirmButton = { Button(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cerrar") } }
    )
}

@Composable
private fun Line(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Movi.Ink, modifier = Modifier.weight(1f))
    }
}

/** Vincular tarjeta para el pasaje de emergencia. Solo se guardan la marca y los últimos 4 dígitos. */
@Composable
private fun CardDialog(state: PassengerState, actions: PassengerActions) {
    var holder by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    val digits = number.filter(Char::isDigit)
    val exp = expiry.filter(Char::isDigit)
    val valid = holder.isNotBlank() && digits.length in 13..19 && exp.length == 4 && exp.take(2).toInt() in 1..12 && cvv.length in 3..4
    val close = { if (!state.busy) state.dialog = Dialogs.NONE }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Vincular tarjeta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Débito o crédito. La usamos solo cuando tú recargas y, si usas el pasaje de emergencia, para cobrarlo si no recargas en 3 días.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(holder, { holder = it.take(60) }, label = { Text("Nombre en la tarjeta") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                OutlinedTextField(digits, { number = it.filter(Char::isDigit).take(19) }, label = { Text("Número de tarjeta") },
                    visualTransformation = GroupDigits,
                    leadingIcon = { Icon(Icons.Filled.CreditCard, contentDescription = null) }, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(exp, { expiry = it.filter(Char::isDigit).take(4) }, visualTransformation = ExpirySlash,
                        label = { Text("Vence (MM/AA)") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(cvv, { cvv = it.filter(Char::isDigit).take(4) }, label = { Text("CVV") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = Movi.SuccessInk, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("No guardamos el número completo ni el CVV.", style = MaterialTheme.typography.bodyMedium, color = Movi.SuccessInk)
                }
            }
        },
        confirmButton = {
            Button(enabled = !state.busy && valid, onClick = {
                actions.linkCard(digits, exp.take(2).toInt(), exp.drop(2).toInt(), cvv, holder.trim())
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Vincular") }
        },
        dismissButton = { TextButton(enabled = !state.busy, onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") } }
    )
}

/** Muestra el número en grupos de 4 sin tocar lo escrito, así el cursor no salta. */
private val GroupDigits = VisualTransformation { text ->
    val raw = text.text
    val out = raw.chunked(4).joinToString(" ")
    TransformedText(AnnotatedString(out), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset + (if (offset == 0) 0 else (offset - 1) / 4)
        override fun transformedToOriginal(offset: Int) = (offset - offset / 5).coerceIn(0, raw.length)
    })
}

/** Muestra MM/AA agregando la barra solo en pantalla. */
private val ExpirySlash = VisualTransformation { text ->
    val raw = text.text
    val out = if (raw.length > 2) raw.take(2) + "/" + raw.drop(2) else raw
    TransformedText(AnnotatedString(out), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = if (offset > 2 && raw.length > 2) offset + 1 else offset
        override fun transformedToOriginal(offset: Int) = (if (offset > 2 && raw.length > 2) offset - 1 else offset).coerceIn(0, raw.length)
    })
}
