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
import pe.moviwallet.passenger.domain.BalanceLevel
import pe.moviwallet.passenger.domain.soles

fun balanceColors(cents: Int): List<Color> = when (BalanceLevel.fromCents(cents)) {
    BalanceLevel.OPTIMAL -> listOf(Color(0xFF124B3D), Color(0xFF176447))
    BalanceLevel.MEDIUM -> listOf(Color(0xFF59370C), Color(0xFF795015))
    BalanceLevel.LOW -> listOf(Color(0xFF741F2C), Color(0xFF9C2433))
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
    Column(modifier.fillMaxWidth().heightIn(min = 238.dp)
        .background(Brush.linearGradient(balanceColors(balanceCents)), RoundedCornerShape(26.dp))
        .padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("MoviWallet · $profileLabel", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Column {
            Text("Saldo disponible", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            val displayed by animateIntAsState(balanceCents, tween(if (rememberReducedMotion()) 0 else 700), label = "Saldo")
            Text(displayed.soles(), modifier = Modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(balanceCents.soles()) }, color = Color.White, style = MaterialTheme.typography.headlineLarge)
        }
        BalanceIndicator(balanceCents)
        if (holder.isNotBlank()) Text(holder, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}
