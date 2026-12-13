package pe.moviwallet.passenger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.filled.Contactless
import pe.moviwallet.passenger.domain.BalanceLevel
import pe.moviwallet.passenger.domain.soles

fun balanceColors(cents: Int): List<Color> = when (BalanceLevel.fromCents(cents)) {
    // Degradados vivos que mantienen el texto blanco con contraste AA en todo el fondo.
    BalanceLevel.OPTIMAL -> listOf(Color(0xFF0A4F3C), Color(0xFF117A5A))
    BalanceLevel.MEDIUM -> listOf(Color(0xFF5C3300), Color(0xFF8F4F00))
    BalanceLevel.LOW -> listOf(Color(0xFF6E1424), Color(0xFFAE2A36))
}

@Composable
fun BalanceIndicator(balanceCents: Int, modifier: Modifier = Modifier) {
    val level = BalanceLevel.fromCents(balanceCents)
    val icon = when (level) {
        BalanceLevel.OPTIMAL -> Icons.Filled.CheckCircle
        BalanceLevel.MEDIUM -> Icons.Filled.RemoveCircle
        BalanceLevel.LOW -> Icons.Filled.Cancel
    }
    Column(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            Text(level.label, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { index ->
                Box(Modifier.size(width = 38.dp, height = 8.dp)
                    .background(if (index < level.bars) Color.White else Color.Transparent, RoundedCornerShape(4.dp))
                    .border(1.dp, Color.White, RoundedCornerShape(4.dp)))
            }
        }
    }
}

@Composable
fun BalanceCard(balanceCents: Int, holder: String, profileLabel: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(28.dp)
    Box(modifier.fillMaxWidth().heightIn(min = 238.dp).clip(shape).background(Brush.linearGradient(balanceColors(balanceCents)), shape)) {
        // Círculos decorativos: dan profundidad a la tarjeta sin afectar la lectura.
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            drawCircle(Color.White.copy(alpha = 0.08f), radius = size.height * 0.75f, center = Offset(size.width * 1.02f, -size.height * 0.05f))
            drawCircle(Color.White.copy(alpha = 0.06f), radius = size.height * 0.45f, center = Offset(size.width * 0.9f, size.height * 1.05f))
        }
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MoviWallet · $profileLabel", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Contactless, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column {
                Text("Saldo disponible", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                val displayed by animateIntAsState(balanceCents, tween(if (rememberReducedMotion()) 0 else 700), label = "Saldo")
                Text(displayed.soles(), modifier = Modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(balanceCents.soles()) }, color = Color.White, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 40.sp, lineHeight = 46.sp))
            }
            BalanceIndicator(balanceCents)
            if (holder.isNotBlank()) Text(holder, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
