package pe.moviwallet.passenger.connected.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.HourglassTop
import org.json.JSONObject
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import pe.moviwallet.passenger.connected.Page
import pe.moviwallet.passenger.connected.PassengerActions
import pe.moviwallet.passenger.connected.PassengerState
import pe.moviwallet.passenger.connected.PassengerTab
import pe.moviwallet.passenger.ui.components.rememberReducedMotion

/**
 * Verificación de identidad guiada, como en las billeteras y bancos digitales:
 * 1) foto del frente del DNI, 2) selfie, 3) revisar datos, luego el avance y el resultado.
 */
@Composable
fun IdentityPage(state: PassengerState, actions: PassengerActions) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    val result = state.verifyResult
    when {
        state.verifying -> VerifyingView()
        result != null -> ResultView(state, result) { step = it }
        // Ya mandó sus fotos: muestra que está en revisión en vez de pedirlas de nuevo.
        state.identityPending -> ResultView(state, JSONObject().put("status", "PENDING")) { step = it }
        else -> {
            StepHeader(step)
            when (step) {
                1 -> CaptureStep(
                    title = "Foto del frente de tu DNI",
                    tips = listOf("Usa buena luz y evita reflejos", "Que se lean tu nombre y tu número", "Pon el DNI sobre una superficie lisa"),
                    photo = state.doc, face = false, busy = state.busy,
                    onCamera = { actions.capture(false, true) }, onGallery = { actions.capture(false, false) },
                    onRetake = { actions.clearPhoto(false) }, onNext = { step = 2 }
                )
                2 -> CaptureStep(
                    title = "Tómate una selfie",
                    tips = listOf("Mira de frente a la cámara", "Sin lentes oscuros, gorra ni mascarilla", "Solo tu rostro, sin otras personas"),
                    photo = state.portrait, face = true, busy = state.busy,
                    onCamera = { actions.capture(true, true) }, onGallery = { actions.capture(true, false) },
                    onRetake = { actions.clearPhoto(true) }, onNext = { step = 3 }, onBack = { step = 1 }
                )
                else -> ReviewStep(state, actions, onEdit = { step = it })
            }
        }
    }
}

@Composable
private fun StepHeader(step: Int) {
    val labels = listOf("DNI", "Selfie", "Confirmar")
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "Paso $step de 3: ${labels[step - 1]}" }) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            labels.forEachIndexed { i, _ ->
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i < step) Movi.Blue else Movi.Line))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("Paso $step de 3 · ${labels[step - 1]}", style = MaterialTheme.typography.labelLarge, color = Movi.InkMuted)
    }
}

@Composable
private fun CaptureStep(
    title: String, tips: List<String>, photo: String?, face: Boolean, busy: Boolean,
    onCamera: () -> Unit, onGallery: () -> Unit, onRetake: () -> Unit, onNext: () -> Unit, onBack: (() -> Unit)? = null
) {
    Panel {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Movi.Ink, modifier = Modifier.semantics { heading() })
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            PhotoFrame(photo, face)
        }
        if (photo == null) {
            tips.forEach { tip ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Movi.SuccessInk, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tip, style = MaterialTheme.typography.bodyLarge, color = Movi.Ink)
                }
            }
            BigButton(if (face) "Abrir cámara frontal" else "Abrir cámara", onClick = onCamera, enabled = !busy, icon = Icons.Filled.CameraAlt)
            SoftButton("Elegir de mi galería", onClick = onGallery, enabled = !busy, icon = Icons.Filled.PhotoLibrary)
        } else {
            Text(if (face) "¿Se ve bien tu rostro?" else "¿Se leen bien tus datos?", style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
            BigButton("Sí, continuar", onClick = onNext, enabled = !busy)
            SoftButton("Tomar otra foto", onClick = onRetake, enabled = !busy, icon = Icons.Filled.CameraAlt)
        }
        if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Volver al paso anterior") }
    }
}

/** Marco de la foto: rectángulo con la forma del DNI o círculo para el rostro. */
@Composable
private fun PhotoFrame(photo: String?, face: Boolean, size: Dp = 220.dp) {
    val image = remember(photo) {
        photo?.let { runCatching { Base64.decode(it, Base64.NO_WRAP).let { b -> BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } }.getOrNull() }
    }
    val shape = if (face) CircleShape else RoundedCornerShape(18.dp)
    val mod = if (face) Modifier.size(size) else Modifier.width(size * 1.3f).height(size * 0.82f)
    Box(
        mod.clip(shape).background(Movi.InfoBg).border(2.dp, if (image != null) Movi.SuccessInk else Movi.Blue.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(image, contentDescription = if (face) "Tu selfie" else "Foto de tu DNI", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(if (face) Icons.Filled.Face else Icons.Filled.Badge, contentDescription = null, tint = Movi.Blue.copy(alpha = 0.6f), modifier = Modifier.size(size * 0.4f))
        }
    }
}

@Composable
private fun ReviewStep(state: PassengerState, actions: PassengerActions, onEdit: (Int) -> Unit) {
    val name = state.wallet?.optString("name").orEmpty()
    val dni = state.wallet?.optString("document").orEmpty()
    Panel {
        Text("Revisa y confirma", style = MaterialTheme.typography.headlineSmall, color = Movi.Ink, modifier = Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PhotoFrame(state.doc, face = false, size = 96.dp)
                TextButton(onClick = { onEdit(1) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cambiar DNI") }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PhotoFrame(state.portrait, face = true, size = 96.dp)
                TextButton(onClick = { onEdit(2) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cambiar selfie") }
            }
        }
        HorizontalDivider(color = Movi.Line)
        Fact("Nombre", name)
        Fact("DNI", dni)
        Text("Compararemos estos datos con el registro de identidad. Tus fotos solo las ve el equipo de verificación.",
            style = MaterialTheme.typography.bodyMedium, color = Movi.InkMuted)
        BigButton("Verificar mi identidad", onClick = { actions.verifyIdentity(dni) },
            enabled = !state.busy && dni.isNotBlank() && state.doc != null && state.portrait != null, icon = Icons.Filled.Verified)
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, modifier = Modifier.width(90.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = Movi.Ink)
    }
}

/** Avance de la verificación: cada revisión se marca en orden mientras responde la API. */
@Composable
private fun VerifyingView() {
    val checks = listOf("Revisando la foto de tu DNI", "Revisando tu selfie", "Consultando el registro de identidad")
    var done by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (done < checks.size) { delay(900); done++ } }
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.padding(top = 8.dp).size(110.dp).background(Movi.InfoBg, CircleShape), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(84.dp), color = Movi.Blue, strokeWidth = 6.dp)
                Icon(Icons.Filled.Verified, contentDescription = null, tint = Movi.Blue, modifier = Modifier.size(40.dp))
            }
            Text("Verificando tu identidad", style = MaterialTheme.typography.headlineSmall, color = Movi.Ink, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
            Text("Esto toma unos segundos. No cierres la app.", style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, textAlign = TextAlign.Center)
        }
        checks.forEachIndexed { i, text ->
            Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                if (i < done) Icon(Icons.Filled.CheckCircle, contentDescription = "Listo", tint = Movi.SuccessInk, modifier = Modifier.size(24.dp))
                else CircularProgressIndicator(Modifier.size(22.dp), color = if (i == done) Movi.Blue else Movi.Line, strokeWidth = 3.dp)
                Spacer(Modifier.width(12.dp))
                Text(text, style = MaterialTheme.typography.bodyLarge, color = if (i <= done) Movi.Ink else Movi.InkMuted)
            }
        }
    }
}

@Composable
private fun ResultView(state: PassengerState, r: org.json.JSONObject, restart: (Int) -> Unit) {
    val status = r.optString("status")
    val reason = r.optString("reason", "").takeUnless { it.isBlank() || it == "null" }
    val (icon: ImageVector, ink: Color, bg: Color) = when (status) {
        "APPROVED" -> Triple(Icons.Filled.CheckCircle, Movi.SuccessInk, Movi.SuccessBg)
        "REJECTED" -> Triple(Icons.Filled.ErrorOutline, Movi.ErrorInk, Movi.ErrorBg)
        else -> Triple(Icons.Filled.HourglassTop, Movi.WarnInk, Movi.WarnBg)
    }
    val reduced = rememberReducedMotion()
    val grow = remember { Animatable(if (reduced) 1f else 0.4f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(120.dp).scale(grow.value).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(72.dp))
            }
            Text(
                when (status) { "APPROVED" -> "¡Identidad confirmada!"; "REJECTED" -> "No pudimos confirmar tu identidad"; else -> "Tu verificación está en revisión" },
                style = MaterialTheme.typography.headlineSmall, color = Movi.Ink, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
            )
            Text(
                when (status) {
                    "APPROVED" -> "Ya puedes vincular tu celular y pagar tus pasajes."
                    "REJECTED" -> reason ?: "Revisa tus datos e inténtalo otra vez."
                    else -> "Una persona del equipo la revisará. Verás el resultado en Mi cuenta."
                },
                style = MaterialTheme.typography.bodyLarge, color = Movi.InkMuted, textAlign = TextAlign.Center
            )
        }
        when (status) {
            "APPROVED" -> {
                BigButton("Vincular mi celular", onClick = { state.verifyResult = null; state.page = Page.NONE; state.tab = PassengerTab.TRAVEL }, icon = Icons.Filled.Contactless)
                SoftButton("Volver a Mi cuenta", onClick = { state.verifyResult = null; state.page = Page.NONE })
            }
            "REJECTED" -> {
                BigButton("Intentar de nuevo", onClick = { state.verifyResult = null; restart(1) })
                SoftButton("Volver a Mi cuenta", onClick = { state.verifyResult = null; state.page = Page.NONE })
            }
            else -> BigButton("Entendido", onClick = { state.verifyResult = null; state.page = Page.NONE })
        }
    }
}
