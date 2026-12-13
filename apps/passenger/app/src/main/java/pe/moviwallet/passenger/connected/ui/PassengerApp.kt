package pe.moviwallet.passenger.connected.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState
import pe.moviwallet.passenger.connected.PassengerTab
import pe.moviwallet.passenger.ui.components.Mascot
import pe.moviwallet.passenger.ui.components.MoviMood
import pe.moviwallet.passenger.ui.theme.MoviWalletTheme

/** Raíz de la billetera conectada: ingreso o pantallas con barra inferior. */
@Composable
fun PassengerApp(state: PassengerState, actions: PassengerActions) {
    val density = LocalDensity.current
    // "Letra más grande" suma 30 % al tamaño elegido en los ajustes del teléfono.
    val scaled = if (state.largeText) Density(density.density, density.fontScale * 1.3f) else density
    CompositionLocalProvider(LocalDensity provides scaled) {
        MoviWalletTheme {
            LaunchedEffect(state.token) {
                if (state.token.isBlank()) {
                    state.tab = PassengerTab.HOME; state.filter = "Todos"; state.doc = null; state.portrait = null
                    state.destination = ""; state.amountText = ""; state.receipt = null; state.confirmSend = false
                    if (state.dialog != Dialogs.RESET && state.dialog != Dialogs.HELP) state.dialog = Dialogs.NONE
                }
            }
            if (state.signedIn) SignedIn(state, actions) else LoginScreen(state, actions)
            PassengerDialogs(state, actions)
        }
    }
}

@Composable
private fun SignedIn(state: PassengerState, actions: PassengerActions) {
    Scaffold(
        containerColor = Movi.Background,
        bottomBar = {
            NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
                PassengerTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        PassengerTab.HOME -> Icons.Filled.Home
                        PassengerTab.TRAVEL -> Icons.Filled.Contactless
                        PassengerTab.HISTORY -> Icons.AutoMirrored.Filled.ReceiptLong
                        PassengerTab.ACCOUNT -> Icons.Filled.Person
                    }
                    NavigationBarItem(
                        selected = state.tab == tab,
                        onClick = { state.tab = tab },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Movi.BlueDark, selectedTextColor = Movi.BlueDark,
                            indicatorColor = Movi.InfoBg, unselectedIconColor = Movi.InkMuted, unselectedTextColor = Movi.InkMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TopBar(state, actions)
            AnimatedVisibility(state.message.isNotBlank()) {
                StatusBanner(state.message, state.tone, onClose = actions::dismissMessage)
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Movi.Blue, trackColor = Movi.InfoBg)
            Crossfade(state.tab, label = "Sección") { tab ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (tab) {
                        PassengerTab.HOME -> HomeScreen(state, actions)
                        PassengerTab.TRAVEL -> TravelScreen(state, actions)
                        PassengerTab.HISTORY -> HistoryScreen(state)
                        PassengerTab.ACCOUNT -> AccountScreen(state, actions)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TopBar(state: PassengerState, actions: PassengerActions) {
    val name = Texts.firstName(state.wallet?.optString("name").orEmpty())
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Mascot(if (state.busy) MoviMood.WAITING else state.mood, 52.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val title = if (state.tab == PassengerTab.HOME) (if (name.isNotBlank()) "Hola, $name" else "Hola") else state.tab.label
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Movi.Ink, modifier = Modifier.semantics { heading() })
            if (state.tab == PassengerTab.HOME) Text("¿A dónde vamos hoy?", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted)
        }
        FilledTonalIconButton(onClick = actions::refresh, enabled = !state.busy, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Filled.Refresh, contentDescription = "Actualizar saldo")
        }
    }
}
