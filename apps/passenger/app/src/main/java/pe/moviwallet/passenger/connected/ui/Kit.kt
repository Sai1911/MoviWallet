package pe.moviwallet.passenger.connected.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pe.moviwallet.passenger.connected.Tone
import pe.moviwallet.passenger.ui.components.rememberReducedMotion

/** Paleta de la billetera conectada. Cada par texto/fondo cumple contraste WCAG AA (≥ 4.5:1). */
object Movi {
    val Blue = Color(0xFF2457F5)
    val BlueDark = Color(0xFF1739B8)
    val Navy = Color(0xFF0B1F4B)
    val Mint = Color(0xFF10C9A0)
    val Sun = Color(0xFFFFC23D)
    val Coral = Color(0xFFFF6B5E)
    val Ink = Color(0xFF0E1630)
    val InkMuted = Color(0xFF4A536E)
    val Background = Color(0xFFF4F6FB)
    val Line = Color(0xFFDCE1EE)

    val SuccessBg = Color(0xFFE3F6EE); val SuccessInk = Color(0xFF0B5E46)
    val ErrorBg = Color(0xFFFDE7E9); val ErrorInk = Color(0xFF9C1C2B)
    val InfoBg = Color(0xFFE8EEFF); val InfoInk = Color(0xFF1739B8)
    val WarnBg = Color(0xFFFFF3DD); val WarnInk = Color(0xFF7A3E00)
}

/**
 * Aviso del resultado de la última acción. Se anuncia con TalkBack (región viva)
 * y lleva ícono además de color.
 */
@Composable
fun StatusBanner(message: String, tone: Tone, onClose: () -> Unit, modifier: Modifier = Modifier, elevated: Boolean = false) {
    val (bg, ink, icon) = when (tone) {
        Tone.SUCCESS -> Triple(Movi.SuccessBg, Movi.SuccessInk, Icons.Filled.CheckCircle)
        Tone.ERROR -> Triple(Movi.ErrorBg, Movi.ErrorInk, Icons.Filled.ErrorOutline)
        Tone.INFO -> Triple(Movi.InfoBg, Movi.InfoInk, Icons.Filled.Info)
    }
    Surface(color = bg, shape = RoundedCornerShape(16.dp), shadowElevation = if (elevated) 6.dp else 0.dp, border = if (elevated) BorderStroke(1.dp, ink.copy(alpha = 0.25f)) else null, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text(message, color = ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Cerrar aviso", tint = ink) }
        }
    }
}

/** Botón principal grande (mínimo 56 dp) que crece con el tamaño de letra y responde al toque. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    container: Color = Movi.Blue,
    content: Color = Color.White
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !rememberReducedMotion()) 0.97f else 1f, label = "Pulsación")
    Button(
        onClick = onClick, enabled = enabled, interactionSource = interactions,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).scale(scale),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        if (icon != null) { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, ink: Color = Movi.BlueDark) {
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, if (enabled) ink.copy(alpha = 0.5f) else Movi.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        if (icon != null) { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Tarjeta blanca con borde suave. */
@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = Color.White, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, Movi.Line), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Título de sección marcado como encabezado para que TalkBack permita saltar entre secciones. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = Movi.Ink, modifier = Modifier.weight(1f).semantics { heading() })
        if (action != null && onAction != null) TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(action, style = MaterialTheme.typography.titleSmall) }
    }
}

/** Círculo de color con ícono, decorativo. */
@Composable
fun IconBubble(icon: ImageVector, tint: Color, size: Dp = 48.dp, background: Color = tint.copy(alpha = 0.14f)) {
    Box(Modifier.size(size).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f))
    }
}

/** Etiqueta de estado con texto (nunca solo color). */
@Composable
fun StatusChip(text: String, ink: Color, bg: Color, icon: ImageVector? = null) {
    Surface(color = bg, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
            Text(text, color = ink, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Fila tocable de ajustes o menú, con área táctil amplia. */
@Composable
fun MenuRow(icon: ImageVector, title: String, subtitle: String? = null, tint: Color = Movi.Blue, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBubble(icon, tint, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
        }
        trailing?.invoke()
    }
}

