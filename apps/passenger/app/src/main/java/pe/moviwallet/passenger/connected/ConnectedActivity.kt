package pe.moviwallet.passenger.connected

import android.content.ComponentName
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pe.moviwallet.passenger.connected.ui.PassengerApp
import pe.moviwallet.passenger.ui.components.MoviMood
import java.util.UUID

/**
 * Billetera conectada a la API local. Aquí vive la lógica (sesión, recargas, envíos,
 * solicitudes y pase NFC); las pantallas están en el paquete `connected.ui`.
 */
class ConnectedActivity : FragmentActivity(), PassengerActions {
    private lateinit var session: SecureSession
    @androidx.annotation.VisibleForTesting internal val state = PassengerState()
    private var pendingKey = ""
    private val prefs by lazy { getSharedPreferences("passenger_preferences", MODE_PRIVATE) }
    private val scenario = "SUCCESS"

    private val documentPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { photo(it, false) } }
    private val portraitPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { photo(it, true) } }
    /** Foto en tamaño completo (no la miniatura) guardada en un archivo temporal privado. */
    private var shotUri: android.net.Uri? = null
    private val documentCamera = registerForActivityResult(CameraShot(front = false)) { ok -> shotUri?.takeIf { ok }?.let { photo(it, false) } }
    private val selfieCamera = registerForActivityResult(CameraShot(front = true)) { ok -> shotUri?.takeIf { ok }?.let { photo(it, true) } }
    private fun newShot(): android.net.Uri {
        val dir = java.io.File(cacheDir, "fotos").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = java.io.File(dir, "foto-${UUID.randomUUID()}.jpg")
        return androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fotos", file).also { shotUri = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        shotUri?.let { outState.putString("shot", it.toString()) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Si Android cerró la app mientras estaba abierta la cámara, recupera dónde iba la foto.
        savedInstanceState?.getString("shot")?.let { shotUri = android.net.Uri.parse(it) }
        session = SecureSession(this)
        val saved = session.load()
        state.base = saved.optString("base", state.base)
        state.token = saved.optString("token")
        state.credential = saved.optString("credential")
        state.pending = saved.optJSONObject("pending")
        pendingKey = saved.optString("pendingKey")
        state.accountEmail = saved.optString("email")
        state.largeText = prefs.getBoolean("large_text", false)
        setContent { PassengerApp(state, this) }
        if (state.token.isNotBlank()) refresh()
    }

    override fun onResume() {
        super.onResume()
        NfcAdapter.getDefaultAdapter(this)?.let { runCatching { CardEmulation.getInstance(it).setPreferredService(this, ComponentName(this, PassService::class.java)) } }
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.let { runCatching { CardEmulation.getInstance(it).unsetPreferredService(this) } }
    }

    override fun onStop() {
        super.onStop()
        PassGate.close()
        state.passUntil = 0L
    }

    private fun save() {
        session.save(JSONObject().put("base", state.base).put("token", state.token).put("credential", state.credential)
            .put("pending", state.pending).put("pendingKey", pendingKey).put("email", state.accountEmail))
    }

    private suspend fun api(path: String, body: JSONObject? = null, key: String? = null) =
        withContext(Dispatchers.IO) { LocalApi.request(state.base, path, state.token, body, key) }

    /** Ejecuta una operación de red de una en una y traduce los errores a un aviso visible. */
    private fun task(block: suspend () -> Unit) {
        if (state.busy) return
        state.busy = true
        state.message = ""
        state.mood = MoviMood.IDLE
        lifecycleScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is ApiError && e.status == 401) {
                    state.token = ""; state.wallet = null; PassGate.close(); save()
                }
                state.say(friendlyError(e), Tone.ERROR, MoviMood.WORRIED)
            } finally {
                state.busy = false
            }
        }
    }

    private fun friendlyError(e: Exception): String = when {
        e is ApiError && e.status == 401 -> "Tu sesión terminó. Ingresa de nuevo para continuar."
        e is ApiError -> e.message ?: "No se pudo completar la operación. Inténtalo otra vez."
        e is java.io.IOException -> "No pudimos conectarnos. Revisa tu internet e inténtalo otra vez."
        else -> e.message ?: "Algo salió mal. Inténtalo otra vez."
    }

    private fun photo(uri: android.net.Uri, face: Boolean) = task {
        val data = withContext(Dispatchers.IO) {
            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
            require(options.outWidth > 0 && options.outHeight > 0) { "No pudimos leer esa imagen. Prueba con otra foto." }
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1280) options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            val bitmap = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) } ?: error("Selecciona otra foto")
            val bytes = java.io.ByteArrayOutputStream()
            try { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, bytes) } finally { bitmap.recycle() }
            require(bytes.size() <= 800000) { "La foto es muy pesada. Elige una más pequeña." }
            android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)
        }
        if (face) state.portrait = data else state.doc = data
    }

    private fun transfer(body: JSONObject) = task {
        if (state.pending == null) { state.pending = body; pendingKey = UUID.randomUUID().toString(); save() }
        check(state.pending?.has("email") == true)
        try {
            api("/transfers", state.pending, pendingKey)
        } catch (e: ApiError) {
            if (e.status == 400 || e.status == 409) { state.pending = null; pendingKey = ""; save() }
            throw e
        }
        state.pending = null; pendingKey = ""; save()
        state.destination = ""; state.amountText = ""; state.dialog = Dialogs.NONE
        state.wallet = api("/wallet")
        state.say("Transferencia realizada", Tone.SUCCESS, MoviMood.HAPPY)
    }

    override fun transferReviewed() {
        val amount = parseAmount(state.amountText)
        state.confirmSend = false
        state.dialog = Dialogs.NONE
        transfer(JSONObject().put("email", state.destination).put("amount", amount))
    }

    override fun refresh() = task {
        state.wallet = api("/wallet")
        val ids = state.wallet!!.getJSONArray("credentials")
        if (state.credential.isNotBlank() && (0 until ids.length()).none { val item = ids.getJSONObject(it); item.getString("id") == state.credential && !item.getBoolean("revoked") }) {
            state.credential = ""; PassGate.close(); save()
        }
        state.say("Saldo y solicitudes actualizados", Tone.SUCCESS)
    }

    override fun auth(register: Boolean, name: String, document: String, email: String, password: String) = task {
        val normalized = email.trim().lowercase()
        check(state.pending == null || state.accountEmail == normalized) { "Ingresa con la misma cuenta para terminar tu operación anterior" }
        val b = JSONObject().put("email", email.trim()).put("password", password)
        if (register) b.put("name", name.trim()).put("document", document.trim())
        val result = api(if (register) "/auth/register" else "/auth/login", b)
        if (result.getJSONObject("user").getString("role") != "USER") {
            withContext(Dispatchers.IO) { LocalApi.request(state.base, "/auth/logout", result.getString("token"), JSONObject()) }
            error("Esta cuenta no es de pasajero. Usa tu cuenta personal.")
        }
        if (state.accountEmail != normalized) state.credential = ""
        state.accountEmail = normalized
        state.token = result.getString("token")
        save()
        state.tab = PassengerTab.HOME
        state.wallet = api("/wallet")
        state.say(if (register) "¡Bienvenido a MoviWallet!" else "¡Hola de nuevo!", Tone.SUCCESS, MoviMood.WAVE)
    }

    override fun logout() = task {
        check(state.pending == null) { "Primero termina tu operación anterior" }
        api("/auth/logout", JSONObject())
        state.token = ""; state.wallet = null; state.credential = ""; state.dialog = Dialogs.NONE
        session.clear()
    }

    override fun topup(amount: Int) = task {
        if (state.pending == null) {
            if (state.card == null) { state.say("Vincula una tarjeta para recargar.", Tone.ERROR, MoviMood.WORRIED); return@task }
            state.pending = JSONObject().put("amount", amount).put("source", "CARD").put("scenario", scenario); pendingKey = UUID.randomUUID().toString(); save()
        }
        val result = try {
            api("/topups", state.pending, pendingKey)
        } catch (e: ApiError) {
            if (e.status == 400 || e.status == 409) { state.pending = null; pendingKey = ""; save() }
            throw e
        }
        state.pending = null; pendingKey = ""; save()
        state.wallet = api("/wallet")
        val repaid = result.optInt("repaid")
        // Tras cobrar, el monto se deselecciona para que un segundo toque no repita la recarga.
        if (result.optString("status") == "APPROVED") state.topupAmount = 0
        if (result.optString("status") == "APPROVED" && repaid > 0)
            state.say("Recarga aprobada. Usamos S/ %.2f para pagar tu pasaje de emergencia.".format(java.util.Locale.US, repaid / 100.0), Tone.SUCCESS, MoviMood.HAPPY)
        else if (result.optString("status") == "APPROVED") state.say("Recarga aprobada", Tone.SUCCESS, MoviMood.HAPPY)
        else if (result.optString("reason") == "CARD_DECLINED") state.say("Tu tarjeta rechazó el cobro. No se recargó saldo ni se te cobró nada. Prueba con otra tarjeta.", Tone.ERROR, MoviMood.WORRIED)
        else state.say("Recarga rechazada. No se cobró nada.", Tone.ERROR, MoviMood.WORRIED)
    }

    override fun retryPending() {
        val p = state.pending ?: return
        if (p.has("email")) transfer(p) else topup(p.optInt("amount", 1000))
    }

    /** Formas de confirmar el pago: huella o rostro; en Android 11+ también el PIN o patrón del celular. */
    private val authenticators get() =
        if (android.os.Build.VERSION.SDK_INT >= 30) BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        else BiometricManager.Authenticators.BIOMETRIC_STRONG

    private fun lockReady(): Boolean {
        if (BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) return true
        state.say("Para proteger tus pagos, registra una huella o un bloqueo de pantalla (PIN o patrón). Te llevamos a los ajustes.", Tone.ERROR, MoviMood.WORRIED)
        val enroll = if (android.os.Build.VERSION.SDK_INT >= 30)
            android.content.Intent(android.provider.Settings.ACTION_BIOMETRIC_ENROLL).putExtra(android.provider.Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, authenticators)
        else android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
        runCatching { startActivity(enroll) }.onFailure { runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) } }
        return false
    }

    override fun bind() {
        if (!lockReady()) return
        bindNow()
    }

    private fun bindNow() = task {
        val publicKey = runCatching { PassKeys.publicKey() }.getOrElse {
            error("No pudimos proteger este celular. Revisa que tengas una huella o un bloqueo de pantalla y vuelve a intentarlo.")
        }
        val r = api("/credentials", JSONObject().put("publicKey", publicKey))
        state.credential = r.getString("id"); save()
        state.wallet = api("/wallet")
        state.say("¡Listo! Este celular ya puede pagar tus pasajes.", Tone.SUCCESS, MoviMood.HAPPY)
    }

    override fun unlock() {
        when {
            state.credential.isBlank() -> { state.say("Primero vincula este celular.", Tone.INFO); return }
            NfcAdapter.getDefaultAdapter(this)?.isEnabled != true -> { state.say("Activa NFC en los ajustes de tu celular para pagar acercándolo al lector.", Tone.ERROR, MoviMood.WORRIED); return }
            !lockReady() -> return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                PassGate.open(state.credential)
                state.passSent = false
                state.passUntil = PassGate.until
                state.say("Acerca tu celular al lector", Tone.INFO, MoviMood.WAITING)
            }
            override fun onAuthenticationError(code: Int, error: CharSequence) {
                PassGate.close(); state.passUntil = 0L
                val cancelled = code in setOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED)
                state.say(if (cancelled) "Pago cancelado. Tu saldo no cambió." else error.toString(), if (cancelled) Tone.INFO else Tone.ERROR, MoviMood.WORRIED)
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Confirma que eres tú")
            .setSubtitle("Usa tu huella, tu rostro o el bloqueo de tu celular para pagar el pasaje")
            .setAllowedAuthenticators(authenticators)
        // Con PIN/patrón permitido, Android pone su propio botón; el «Cancelar» solo va con biometría sola.
        if (authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL == 0) info.setNegativeButtonText("Cancelar")
        prompt.authenticate(info.build())
    }

    /** Llamado por la pantalla de viaje cuando el lector recibió la firma. */
    override fun passFinished() {
        state.passUntil = 0L
        state.passSent = true
        state.say("¡Pago enviado al lector! Buen viaje.", Tone.SUCCESS, MoviMood.HAPPY)
    }

    override fun revoke() = task {
        if (state.credential.isNotBlank()) api("/credentials/${state.credential}/revoke", JSONObject())
        PassKeys.rotate()
        state.credential = ""; state.passUntil = 0L; save()
        state.dialog = Dialogs.NONE
        state.wallet = api("/wallet")
        state.say("Celular desvinculado. Vuelve a vincularlo para pagar con una clave nueva.", Tone.SUCCESS)
    }

    override fun submitApplication(kind: String, reference: String, evidence: String, onSent: () -> Unit) = task {
        // El comentario es opcional para la persona; la API guarda siempre una descripción de la solicitud.
        val detail = evidence.trim().ifBlank { "Solicitud de ${pe.moviwallet.passenger.connected.ui.Texts.benefitName(kind)} desde la app" }
        val r = api("/applications", JSONObject().put("kind", kind).put("documentRef", reference.trim()).put("evidence", detail)
            .put("documentPhoto", state.doc).put("portrait", state.portrait))
        state.doc = null; state.portrait = null
        state.wallet = api("/wallet")
        onSent()
        // La API consulta los padrones al instante; si no encuentra a la persona, pasa a revisión del equipo.
        when (r.optString("status")) {
            "APPROVED" -> state.say("¡Aprobado! " + r.optString("reason"), Tone.SUCCESS, MoviMood.HAPPY)
            "REJECTED" -> state.say("No pudimos aprobar tu solicitud: " + r.optString("reason"), Tone.ERROR, MoviMood.WORRIED)
            else -> state.say("Recibimos tu solicitud. Verás el resultado en Mi cuenta.", Tone.SUCCESS, MoviMood.HAPPY)
        }
    }

    override fun capture(face: Boolean, camera: Boolean) {
        runCatching {
            when {
                camera && face -> selfieCamera.launch(newShot())
                camera -> documentCamera.launch(newShot())
                face -> portraitPicker.launch("image/*")
                else -> documentPicker.launch("image/*")
            }
        }.onFailure { state.say("No encontramos una cámara. Elige la foto desde tu galería.", Tone.ERROR, MoviMood.WORRIED) }
    }

    override fun clearPhoto(face: Boolean) { if (face) state.portrait = null else state.doc = null }

    /** Envía DNI, foto y selfie; la pantalla muestra el avance al menos 3 s para que se pueda seguir. */
    override fun verifyIdentity(dni: String) = task {
        state.verifyResult = null; state.verifying = true
        val started = elapsed()
        try {
            val r = api("/applications", JSONObject().put("kind", "IDENTITY").put("documentRef", dni)
                .put("evidence", "Verificación desde la app con foto del DNI y selfie").put("documentPhoto", state.doc).put("portrait", state.portrait))
            state.wallet = api("/wallet")
            kotlinx.coroutines.delay((3000 - (elapsed() - started)).coerceAtLeast(0))
            state.doc = null; state.portrait = null
            state.verifyResult = r
            state.mood = if (r.optString("status") == "REJECTED") MoviMood.WORRIED else MoviMood.HAPPY
        } finally { state.verifying = false }
    }

    override fun requestCode(address: String, purpose: String) = task {
        api("/auth/code", JSONObject().put("email", address).put("purpose", purpose))
        state.say("Te enviamos un código a tu correo. Vence en 10 minutos. Si no llega, espera un minuto y pide otro.", Tone.INFO)
    }

    override fun confirmCode(address: String, purpose: String, code: String, password: String) = task {
        val b = JSONObject().put("email", address).put("purpose", purpose).put("code", code)
        if (purpose == Dialogs.RESET) b.put("password", password)
        api("/auth/confirm", b)
        state.dialog = Dialogs.NONE
        if (purpose == Dialogs.VERIFY) state.wallet = api("/wallet") else { state.credential = ""; save() }
        state.say(if (purpose == Dialogs.VERIFY) "Correo verificado" else "Contraseña actualizada. Ingresa con tu nueva contraseña.", Tone.SUCCESS, MoviMood.HAPPY)
    }

    override fun setLargeText(enabled: Boolean) {
        state.largeText = enabled
        prefs.edit { putBoolean("large_text", enabled) }
    }

    override fun dismissMessage() { state.message = "" }

    override fun linkCard(number: String, month: Int, year: Int, cvv: String, holder: String) = task {
        val r = api("/cards", JSONObject().put("number", number).put("expMonth", month).put("expYear", year).put("cvv", cvv).put("holder", holder))
        state.dialog = Dialogs.NONE
        state.wallet = api("/wallet")
        state.say("Tarjeta ${r.optString("brand")} •••• ${r.optString("last4")} vinculada. Ya puedes recargar" +
            (if (state.identityApproved) " y usar tu pasaje de emergencia." else "."), Tone.SUCCESS, MoviMood.HAPPY)
    }

    override fun removeCard() = task {
        api("/cards/remove", JSONObject())
        state.wallet = api("/wallet")
        state.say("Tarjeta quitada. El pasaje de emergencia queda desactivado.", Tone.INFO)
    }

    override fun payAdvance() = task {
        api("/advance/pay", JSONObject())
        state.wallet = api("/wallet")
        state.say("Listo, pagaste tu pasaje de emergencia con tu tarjeta.", Tone.SUCCESS, MoviMood.HAPPY)
    }

    companion object {
        /** Convierte "3,25" o "3.25" en céntimos; 0 si no es un monto válido. */
        fun parseAmount(text: String): Int =
            runCatching { text.trim().replace(',', '.').toBigDecimal().movePointRight(2).intValueExact() }.getOrDefault(0)

        fun elapsed() = SystemClock.elapsedRealtime()
    }
}

/** Toma una foto completa; para la selfie pide la cámara frontal (las apps de cámara que lo admiten la abren). */
private class CameraShot(private val front: Boolean) : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: android.content.Context, input: android.net.Uri): android.content.Intent =
        super.createIntent(context, input).apply {
            if (front) {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            }
        }
}
