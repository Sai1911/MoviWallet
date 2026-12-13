package pe.moviwallet.passenger.connected.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState
import pe.moviwallet.passenger.ui.components.Mascot
import pe.moviwallet.passenger.ui.components.MoviMood

@Composable
fun LoginScreen(state: PassengerState, actions: PassengerActions) {
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var document by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf(state.accountEmail) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var serverSettings by remember { mutableStateOf(false) }
    val canSend = !state.busy && email.contains("@") && password.length >= 12 &&
        (!register || (name.isNotBlank() && document.length == 8))

    Column(Modifier.fillMaxSize().background(Movi.Background).verticalScroll(rememberScrollState()).systemBarsPadding().imePadding()) {
        // Cabecera con color y la mascota saludando.
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Movi.BlueDark, Movi.Blue)), RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Mascot(if (state.busy) MoviMood.WAITING else if (state.mood == MoviMood.WORRIED) MoviMood.WORRIED else MoviMood.WAVE, 112.dp)
            Spacer(Modifier.height(8.dp))
            Text("MoviWallet", style = MaterialTheme.typography.headlineLarge, color = Color.White, modifier = Modifier.semantics { heading() })
            Text("Tu pasaje en el celular", style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
            if (!register) {
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Benefit(Icons.Filled.Contactless, "Paga acercando tu celular", Modifier.weight(1f))
                    Benefit(Icons.Filled.SwapHoriz, "Ahorra al hacer transbordo", Modifier.weight(1f))
                    Benefit(Icons.Filled.Savings, "Medio pasaje si estudias", Modifier.weight(1f))
                }
            }
        }

        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AnimatedVisibility(state.message.isNotBlank()) { StatusBanner(state.message, state.tone, onClose = actions::dismissMessage) }
            Text(if (register) "Crea tu cuenta" else "Bienvenido", style = MaterialTheme.typography.headlineSmall, color = Movi.Ink, modifier = Modifier.semantics { heading() })
            Text(
                if (register) "Solo te tomará un minuto." else "Ingresa con tu correo y contraseña.",
                style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted
            )
            if (register) {
                Field(name, { name = it }, "Nombre completo", Icons.Filled.Person, KeyboardOptions(imeAction = ImeAction.Next))
                Field(document, { document = it.filter(Char::isDigit).take(8) }, "DNI", Icons.Filled.Badge,
                    KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next), supporting = "8 números")
            }
            Field(email, { email = it }, "Correo", Icons.Filled.Email, KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next))
            OutlinedTextField(
                password, { password = it },
                label = { Text("Contraseña") },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showPassword) "Ocultar contraseña" else "Mostrar contraseña")
                    }
                },
                supportingText = { Text("Mínimo 12 caracteres") },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
            )
            BigButton(if (register) "Crear cuenta" else "Ingresar", onClick = {
                actions.auth(register, name, document, email, password); password = ""
            }, enabled = canSend)
            if (!register) TextButton(onClick = { state.message = ""; state.dialog = Dialogs.RESET }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Olvidé mi contraseña", style = MaterialTheme.typography.titleSmall)
            }
            HorizontalDivider(color = Movi.Line)
            SoftButton(if (register) "Ya tengo una cuenta" else "Soy nuevo, crear cuenta", onClick = { register = !register; state.message = "" })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { state.dialog = Dialogs.HELP }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Ayuda")
                }
                TextButton(onClick = { serverSettings = !serverSettings }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Conexión")
                }
            }
            AnimatedVisibility(serverSettings) {
                OutlinedTextField(state.base, { state.base = it.trim() }, label = { Text("Dirección del servidor") },
                    supportingText = { Text("Solo cámbiala si tu equipo te dio otra dirección.") },
                    enabled = state.pending == null, singleLine = true, shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, text: String, modifier: Modifier) {
    Column(modifier.background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(4.dp))
        Text(text, color = Color.White, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, icon: ImageVector? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default, supporting: String? = null, singleLine: Boolean = true, enabled: Boolean = true
) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, enabled = enabled,
        leadingIcon = icon?.let { { Icon(it, contentDescription = null) } },
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = keyboard, singleLine = singleLine, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()
    )
}
