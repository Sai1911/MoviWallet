package pe.moviwallet.passenger.connected.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.Fingerprint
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pe.moviwallet.passenger.connected.Dialogs
import pe.moviwallet.passenger.connected.Page
import pe.moviwallet.passenger.connected.Tone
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
                    state.tab = PassengerTab.HOME; state.page = Page.NONE; state.filter = "Todos"; state.doc = null; state.portrait = null
                    state.destination = ""; state.amountText = ""; state.receipt = null; state.confirmSend = false
                    if (state.dialog != Dialogs.RESET && state.dialog != Dialogs.HELP) state.dialog = Dialogs.NONE
                }
            }
            when {
                !state.signedIn -> LoginScreen(state, actions)
                state.locked -> LockScreen(state, actions)
                else -> SignedIn(state, actions)
            }
            PassengerDialogs(state, actions)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignedIn(state: PassengerState, actions: PassengerActions) {
    val onPage = state.page != Page.NONE
    val leave = { state.page = Page.NONE; state.verifyResult = null }
    BackHandler(enabled = onPage && !state.verifying) { leave() }
    Scaffold(
        containerColor = Movi.Background,
        topBar = {
            if (onPage) TopAppBar(
                title = { Text(state.page.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    if (!state.verifying) IconButton(onClick = leave, modifier = Modifier.size(56.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Movi.Background, titleContentColor = Movi.Ink)
            )
        },
        bottomBar = { if (!onPage) BottomNav(state) },
        snackbarHost = { MessageHost(state, actions) }
    ) { padding ->
        // Movimientos usa una lista perezosa propia (LazyColumn); no puede ir dentro de una columna con scroll.
        if (!onPage && state.tab == PassengerTab.HISTORY) {
            HistoryList(state, Modifier.fillMaxSize().padding(padding)) {
                TopBar(state, actions)
                OfflineBanner(state)
                if (state.busy && !state.verifying && !state.paying) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Movi.Blue, trackColor = Movi.InfoBg)
            }
            return@Scaffold
        }
        // Cada pestaña y pantalla abre desde arriba.
        val scroll = key(state.tab, state.page) { rememberScrollState() }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!onPage) TopBar(state, actions)
            OfflineBanner(state)
            if (state.busy && !state.verifying && !state.paying) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Movi.Blue, trackColor = Movi.InfoBg)
            Crossfade(state.page to state.tab, label = "Sección") { (page, tab) ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (page) {
                        Page.IDENTITY -> IdentityPage(state, actions)
                        Page.BENEFITS -> BenefitsPage(state, actions)
                        Page.EMERGENCY -> EmergencyPage(state, actions)
                        Page.NONE -> when (tab) {
                            PassengerTab.HOME -> HomeScreen(state, actions)
                            PassengerTab.TRAVEL -> TravelScreen(state, actions)
                            PassengerTab.HISTORY -> Unit
                            PassengerTab.TOPUP -> TopupScreen(state, actions)
                            PassengerTab.ACCOUNT -> AccountScreen(state, actions)
                        }
                    }
                }
            }
            // Espacio para que el aviso inferior no tape el último botón.
            Spacer(Modifier.height(if (state.message.isNotBlank()) 88.dp else 8.dp))
        }
    }
}

/** Barra inferior: cuatro destinos y, al centro, el botón grande para pagar el pasaje. */
@Composable
private fun BottomNav(state: PassengerState) {
    NavigationBar(containerColor = Color.White) {
        PassengerTab.entries.forEach { tab ->
            if (tab == PassengerTab.TRAVEL) {
                PayButton(selected = state.tab == tab) { state.tab = tab }
                return@forEach
            }
            val icon = when (tab) {
                PassengerTab.HOME -> Icons.Filled.Home
                PassengerTab.HISTORY -> Icons.AutoMirrored.Filled.ReceiptLong
                PassengerTab.TOPUP -> Icons.Filled.AddCard
                else -> Icons.Filled.Person
            }
            NavigationBarItem(
                selected = state.tab == tab,
                onClick = { state.tab = tab },
                icon = { Icon(icon, contentDescription = null) },
                label = { NavLabel(tab.label, if (state.tab == tab) Movi.BlueDark else Movi.InkMuted) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Movi.BlueDark, selectedTextColor = Movi.BlueDark,
                    indicatorColor = Movi.InfoBg, unselectedIconColor = Movi.InkMuted, unselectedTextColor = Movi.InkMuted
                )
            )
        }
    }
}

@Composable
private fun RowScope.PayButton(selected: Boolean, onClick: () -> Unit) {
    // Misma altura de etiqueta que los demás destinos: ícono arriba, texto a 50 dp del borde.
    Box(
        Modifier.weight(1f).height(80.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .semantics(mergeDescendants = true) { contentDescription = "Pagar pasaje" }
    ) {
        Surface(
            shape = CircleShape, color = if (selected) Movi.BlueDark else Movi.Blue, shadowElevation = 6.dp,
            modifier = Modifier.size(52.dp).align(Alignment.TopCenter).offset(y = (-6).dp)
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Contactless, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp)) }
        }
        NavLabel("Pagar", if (selected) Movi.BlueDark else Movi.Ink, Modifier.align(Alignment.TopCenter).padding(top = 50.dp))
    }
}

/** Etiqueta de la barra: se achica sola si la letra es grande, para no cortarse ni tocar el borde. */
@Composable
private fun NavLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelMedium
    androidx.compose.foundation.text.BasicText(
        text, modifier = modifier.padding(horizontal = 2.dp), style = style.copy(color = color), maxLines = 1,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize)
    )
}

/**
 * Aviso breve abajo de la pantalla (patrón snackbar de Material 3). Los de éxito o
 * información se ocultan solos a los 6 s; los errores quedan hasta que la persona los cierra.
 */
@Composable
private fun MessageHost(state: PassengerState, actions: PassengerActions) {
    LaunchedEffect(state.message, state.tone) {
        if (state.message.isNotBlank() && state.tone != Tone.ERROR) {
            val shown = state.message
            delay(6000)
            if (state.message == shown) actions.dismissMessage()
        }
    }
    // Al ocultarse, el aviso conserva su último texto para no mostrarse vacío durante la animación.
    var last by remember { mutableStateOf(state.message to state.tone) }
    if (state.message.isNotBlank()) last = state.message to state.tone
    AnimatedVisibility(
        state.message.isNotBlank(),
        enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()
    ) {
        StatusBanner(last.first, last.second, onClose = actions::dismissMessage, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), elevated = true)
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

/** Billetera bloqueada: nada se ve ni se usa hasta confirmar con huella, rostro o PIN. */
@Composable
private fun LockScreen(state: PassengerState, actions: PassengerActions) {
    // Íconos claros en la barra de estado sobre el fondo oscuro; al salir vuelven a ser oscuros.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
    Column(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Movi.Navy, Movi.BlueDark))).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Mascot(MoviMood.IDLE, 96.dp)
        Spacer(Modifier.height(16.dp))
        Text("MoviWallet está bloqueada", style = MaterialTheme.typography.headlineSmall, color = Color.White,
            modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text("Desbloquéala con tu huella, tu rostro o el PIN de tu celular.", style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.9f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        BigButton("Desbloquear", onClick = actions::unlockApp, icon = Icons.Filled.Fingerprint, container = Color.White, content = Movi.BlueDark)
        TextButton(onClick = { state.dialog = Dialogs.LOGOUT }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Entrar con otra cuenta", color = Color.White)
        }
    }
}

/** Aviso fijo sin conexión: el saldo que se ve es el último confirmado menos los viajes por registrar. */
@Composable
private fun OfflineBanner(state: PassengerState) {
    val pending = state.offlineQueue.size
    if (!state.offline && pending == 0) return
    Surface(color = Movi.WarnBg, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (state.offline) Icons.Filled.CloudOff else Icons.Filled.CloudSync, contentDescription = null, tint = Movi.WarnInk)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) {
                Text(if (state.offline) "Sin conexión" else "Registrando tus viajes…", style = MaterialTheme.typography.titleMedium, color = Movi.WarnInk)
                Text(
                    buildString {
                        append("Puedes pagar tus pasajes con tu saldo estimado")
                        state.estimatedBalance?.let { append(" de " + Texts.moneyInline(it)) }
                        append(".")
                        if (pending > 0) append(if (pending == 1) " 1 viaje se registrará al volver internet." else " $pending viajes se registrarán al volver internet.")
                    },
                    style = MaterialTheme.typography.bodyMedium, color = Movi.WarnInk
                )
            }
        }
    }
}
