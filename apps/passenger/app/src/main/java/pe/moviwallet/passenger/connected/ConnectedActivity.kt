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
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pe.moviwallet.passenger.connected.ui.PassengerApp
import pe.moviwallet.passenger.ui.components.MoviMood
import java.util.UUID

/**
 * Billetera conectada a la API local. Aquí vive la lógica (sesión, recargas, envíos,
 * solicitudes y pagos); las pantallas están en el paquete `connected.ui`.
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
        outState.putBoolean("locked", state.locked)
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
        // Último saldo confirmado y viajes sin conexión pendientes, para seguir funcionando sin internet.
        state.wallet = saved.optJSONObject("wallet")
        state.offlineQueue = saved.optJSONArray("queue")?.let { q -> (0 until q.length()).map { q.getJSONObject(it) } } ?: emptyList()
        state.largeText = prefs.getBoolean("large_text", false)
        // Bloqueo de la billetera: al abrir la app se pide huella, rostro o PIN (si el celular tiene uno).
        val skipLock = packageName.endsWith(".qa") && intent.getBooleanExtra(SKIP_LOCK, false)
        state.locked = savedInstanceState?.getBoolean("locked") ?: (state.token.isNotBlank() && !skipLock && lockAvailable())
        setContent { PassengerApp(state, this) }
        // Guarda cada saldo confirmado y reintenta sincronizar cada 20 s mientras falte conexión.
        lifecycleScope.launch { androidx.compose.runtime.snapshotFlow { state.wallet }.collect { if (it != null && state.token.isNotBlank()) save() } }
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                var tick = 0
                while (true) {
                    kotlinx.coroutines.delay(10_000); tick++
                    if (!state.signedIn || state.locked || state.busy) continue
                    if (state.offline || state.offlineQueue.isNotEmpty()) { if (tick % 2 == 0) refreshWallet(silent = true) }
                    // Con solicitudes en revisión se consulta cada 10 s; si no, cada 30 s, para ver decisiones del panel y dinero recibido.
                    else if (hasPending() || tick % 3 == 0) poll()
                }
            }
        }
        if (state.token.isNotBlank()) { if (state.locked) unlockApp() else refresh() }
    }

    override fun onStart() {
        super.onStart()
        // Vuelve a bloquearse si estuvo más de un minuto en segundo plano.
        if (stoppedAt > 0 && elapsed() - stoppedAt > 60_000 && state.signedIn && lockAvailable() && !intent.getBooleanExtra(SKIP_LOCK, false)) {
            state.locked = true; unlockApp()
        }
        // Al volver a la app, trae lo que cambió mientras no se veía (por ejemplo, una aprobación del panel).
        if (stoppedAt > 0 && state.signedIn && !state.locked) lifecycleScope.launch { if (!state.busy) poll() }
        stoppedAt = 0L
    }

    override fun onResume() {
        super.onResume()
        NfcAdapter.getDefaultAdapter(this)?.let { runCatching { CardEmulation.getInstance(it).setPreferredService(this, ComponentName(this, PassService::class.java)) } }
    }

    override fun onPause() {
        super.onPause()
        NfcAdapter.getDefaultAdapter(this)?.let { runCatching { CardEmulation.getInstance(it).unsetPreferredService(this) } }
    }

    private var stoppedAt = 0L

    override fun onStop() {
        super.onStop()
        stoppedAt = elapsed()
        PassGate.close()
        state.passUntil = 0L
    }

    private fun save() {
        session.save(JSONObject().put("base", state.base).put("token", state.token).put("credential", state.credential)
            .put("pending", state.pending).put("pendingKey", pendingKey).put("email", state.accountEmail)
            .put("wallet", state.wallet).put("queue", org.json.JSONArray(state.offlineQueue)))
    }

    private suspend fun api(path: String, body: JSONObject? = null, key: String? = null): JSONObject {
        val result = runCatching { withContext(Dispatchers.IO) { LocalApi.request(state.base, path, state.token, body, key) } }
        // Cualquier respuesta del servidor (aunque sea un error) confirma que hay conexión.
        state.offline = result.exceptionOrNull() is java.io.IOException
        return result.getOrThrow()
    }

    /** Envía los viajes pagados sin conexión. El servidor los cobra en orden y una sola vez. */
    private suspend fun syncOffline(): Int {
        val queue = state.offlineQueue
        if (queue.isEmpty() || state.token.isBlank()) return 0
        val tickets = org.json.JSONArray()
        queue.forEach { t -> tickets.put(JSONObject().put("id", t.getString("id")).put("credentialId", t.getString("credentialId"))
            .put("operator", t.getString("operator")).put("at", t.getLong("at")).put("signature", t.getString("signature"))) }
        val r = api("/pay/offline", JSONObject().put("tickets", tickets))
        val results = r.getJSONArray("results").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        val done = results.map { it.getString("id") }.toSet()
        val charged = results.count { it.optString("status") == "APPROVED" }
        val skipped = done.size - charged
        state.offlineQueue = state.offlineQueue.filterNot { it.getString("id") in done }
        save()
        state.wallet = api("/wallet")
        val first = when (charged) { 0 -> "No había viajes nuevos por cobrar."; 1 -> "Registramos tu viaje sin conexión."; else -> "Registramos $charged viajes sin conexión." }
        val extra = when (skipped) { 0 -> ""; 1 -> " 1 era repetido y no se cobró."; else -> " $skipped eran repetidos y no se cobraron." }
        state.say("$first$extra Tu saldo ya está al día.", Tone.SUCCESS, MoviMood.HAPPY)
        return done.size
    }

    /** Pago sin conexión: firma el viaje en el celular y lo descuenta del último saldo confirmado. */
    private fun payOffline(operator: String) {
        val pricing = state.wallet?.optJSONObject("pricing")
        val fare = pricing?.let { pe.moviwallet.passenger.connected.ui.Texts.fareFor(state.profile, it.optInt(operator.lowercase()), it) }
        val available = state.estimatedBalance
        if (fare == null || available == null) { state.say("Sin conexión no podemos cobrar todavía. Conéctate una vez para guardar tu saldo.", Tone.ERROR, MoviMood.WORRIED); return }
        if (available < fare) {
            state.payResult = JSONObject().put("status", "INSUFFICIENT").put("required", fare).put("balance", available).put("operator", operator).put("offline", true)
            return
        }
        val now = System.currentTimeMillis()
        // Misma regla que el servidor: dos cobros en la misma empresa en menos de 30 s son el mismo viaje.
        val w = state.wallet?.optJSONObject("wallet")
        val lastQueued = state.offlineQueue.lastOrNull()
        val (lastOp, lastAt) = if (lastQueued != null) lastQueued.optString("operator") to lastQueued.optLong("at")
            else (w?.optString("last_operator") ?: "") to (w?.optString("last_tap")?.takeIf { it.isNotBlank() && it != "null" }
                ?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L)
        if (lastOp == operator && kotlin.math.abs(now - lastAt) < 30_000) {
            state.payResult = JSONObject().put("status", "REPEATED").put("operator", operator).put("offline", true)
            return
        }
        val id = UUID.randomUUID().toString(); val at = now
        val signature = android.util.Base64.encodeToString(PassKeys.sign("MW-OFF|$id|${state.credential}|$operator|$at"), android.util.Base64.NO_WRAP)
        state.offlineQueue = state.offlineQueue + JSONObject().put("id", id).put("credentialId", state.credential).put("operator", operator)
            .put("at", at).put("signature", signature).put("amount", fare)
        save()
        state.payResult = JSONObject().put("status", "APPROVED").put("offline", true).put("operator", operator)
            .put("entry", JSONObject().put("amount", fare).put("balance_after", available - fare))
        state.mood = MoviMood.HAPPY
    }

    /** Ejecuta una operación de red de una en una y traduce los errores a un aviso visible. */
    private fun task(silent: Boolean = false, block: suspend () -> Unit) {
        if (state.busy) return
        state.busy = true
        if (!silent) { state.message = ""; state.mood = MoviMood.IDLE }
        lifecycleScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is ApiError && e.status == 401) {
                    state.token = ""; state.wallet = null; PassGate.close(); save()
                }
                if (e is java.io.IOException) {
                    // Sin conexión: el aviso fijo lo explica; aquí solo se recuerda si la persona hizo algo.
                    if (!silent) state.say("Sin conexión. Puedes seguir pagando tus pasajes; recargas, envíos y solicitudes vuelven con internet.", Tone.INFO, MoviMood.WORRIED)
                } else if (!silent || e is ApiError) state.say(friendlyError(e), Tone.ERROR, MoviMood.WORRIED)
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

    override fun refresh() = refreshWallet(silent = false)

    private fun hasPending(): Boolean {
        val apps = state.wallet?.optJSONArray("applications") ?: return false
        return (0 until apps.length()).any { apps.getJSONObject(it).optString("status") == "PENDING" }
    }

    /** Consulta silenciosa del saldo y las solicitudes. No ocupa la app: si la persona está pagando o enviando, no interfiere. */
    private suspend fun poll() {
        val before = state.wallet
        val fresh = runCatching { api("/wallet") }.getOrNull() ?: return
        if (state.busy || !state.signedIn) return
        state.wallet = fresh
        announceDecisions(before, fresh)
    }

    /** Avisa cuando el equipo decide una solicitud que estaba en revisión. */
    private fun announceDecisions(before: JSONObject?, after: JSONObject) {
        val old = before?.optJSONArray("applications") ?: return
        val pending = (0 until old.length()).map { old.getJSONObject(it) }.filter { it.optString("status") == "PENDING" }.associateBy { it.optString("id") }
        val apps = after.optJSONArray("applications") ?: return
        for (i in 0 until apps.length()) {
            val a = apps.getJSONObject(i)
            if (a.optString("id") !in pending) continue
            val name = if (a.optString("kind") == "IDENTITY") "Tu identidad" else pe.moviwallet.passenger.connected.ui.Texts.benefitName(a.optString("kind"))
            when (a.optString("status")) {
                "APPROVED" -> { state.say(if (a.optString("kind") == "IDENTITY") "¡Tu identidad fue confirmada!" else "¡$name fue aprobado!", Tone.SUCCESS, MoviMood.HAPPY); return }
                "REJECTED" -> { state.say("$name no fue aprobado. Revisa el motivo en Mi cuenta.", Tone.INFO, MoviMood.WORRIED); return }
            }
        }
    }

    private fun refreshWallet(silent: Boolean) = task(silent) {
        val synced = syncOffline()
        val before = state.wallet
        state.wallet = api("/wallet")
        announceDecisions(before, state.wallet!!)
        val ids = state.wallet!!.getJSONArray("credentials")
        if (state.credential.isNotBlank() && !PassKeys.exists()) { state.credential = ""; save() }
        if (state.credential.isNotBlank() && (0 until ids.length()).none { val item = ids.getJSONObject(it); item.getString("id") == state.credential && !item.getBoolean("revoked") }) {
            state.credential = ""; PassGate.close(); save()
        }
        if (synced == 0 && !silent) state.say("Saldo y solicitudes actualizados", Tone.SUCCESS)
    }

    override fun auth(register: Boolean, name: String, document: String, email: String, password: String) = task {
        val normalized = email.trim().lowercase()
        check(state.pending == null || state.accountEmail == normalized) { "Ingresa con la misma cuenta para terminar tu operación anterior" }
        val b = JSONObject().put("email", email.trim()).put("password", password)
        if (register) b.put("name", name.trim()).put("document", document.trim())
        // Al entrar, un 401 significa correo o contraseña incorrectos (no una sesión vencida):
        // se muestra el mensaje del servidor y no el de «Tu sesión terminó».
        val result = try { api(if (register) "/auth/register" else "/auth/login", b) } catch (e: ApiError) {
            if (e.status == 401) error(e.message ?: "Correo o contraseña incorrectos") else throw e
        }
        if (result.getJSONObject("user").getString("role") != "USER") {
            withContext(Dispatchers.IO) { LocalApi.request(state.base, "/auth/logout", result.getString("token"), JSONObject()) }
            error("Esta cuenta no es de pasajero. Usa tu cuenta personal.")
        }
        if (state.accountEmail != normalized) state.credential = ""
        state.accountEmail = normalized
        state.token = result.getString("token"); state.locked = false
        save()
        state.tab = PassengerTab.HOME
        state.wallet = api("/wallet")
        state.say(if (register) "¡Bienvenido a MoviWallet!" else "¡Hola de nuevo!", Tone.SUCCESS, MoviMood.WAVE)
    }

    override fun logout() = task {
        check(state.pending == null) { "Primero termina tu operación anterior" }
        // Se avisa al servidor si se puede, pero la salida en este celular no depende de eso:
        // si la sesión ya había vencido (401) o no hay internet, igual se cierra aquí.
        runCatching { api("/auth/logout", JSONObject()) }
        state.token = ""; state.wallet = null; state.credential = ""; state.dialog = Dialogs.NONE; state.locked = false
        session.clear()
        // Conserva la dirección del servidor para volver a entrar sin configurarla otra vez.
        session.save(JSONObject().put("base", state.base).put("email", state.accountEmail))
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

    override fun bind() = task {
        val publicKey = runCatching { PassKeys.publicKey() }.getOrElse {
            error("No pudimos preparar este celular para pagar. Inténtalo otra vez.")
        }
        val r = api("/credentials", JSONObject().put("publicKey", publicKey))
        state.credential = r.getString("id"); save()
        state.wallet = api("/wallet")
        state.say("¡Listo! Este celular ya puede pagar tus pasajes.", Tone.SUCCESS, MoviMood.HAPPY)
    }

    /**
     * Paga el pasaje: el validador del bus emite un desafío, este celular lo firma con su llave
     * (en el hardware) y la API cobra. La pantalla muestra «Acerca tu celular…» mientras tanto.
     */
    override fun pay(operator: String) {
        if (state.credential.isBlank()) { state.say("Primero vincula este celular.", Tone.INFO); return }
        state.payResult = null
        task {
            state.paying = true
            val started = elapsed()
            try {
                val c = try { api("/pay/challenge", JSONObject().put("operator", operator)) } catch (e: java.io.IOException) {
                    // Sin internet: el viaje se aprueba en el celular y se registra al volver la conexión.
                    kotlinx.coroutines.delay((2200 - (elapsed() - started)).coerceAtLeast(600))
                    payOffline(operator); return@task
                }
                val signature = android.util.Base64.encodeToString(PassKeys.sign(c.getString("payload")), android.util.Base64.NO_WRAP)
                val r = api("/pay", JSONObject().put("challengeId", c.getString("id")).put("credentialId", state.credential).put("signature", signature), UUID.randomUUID().toString())
                state.wallet = api("/wallet")
                kotlinx.coroutines.delay((2200 - (elapsed() - started)).coerceAtLeast(600))
                state.payResult = r.put("operator", operator)
                state.mood = if (r.optString("status") == "APPROVED") MoviMood.HAPPY else MoviMood.WORRIED
            } finally { state.paying = false }
        }
    }

    /** ¿El celular tiene huella, rostro o PIN para proteger la billetera? */
    private fun lockAvailable() = BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    override fun unlockApp() {
        if (!lockAvailable()) { state.locked = false; return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { state.locked = false; refresh() }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquea MoviWallet")
            .setSubtitle("Usa tu huella, tu rostro o el PIN de tu celular")
            .setAllowedAuthenticators(authenticators)
        if (authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL == 0) info.setNegativeButtonText("Cancelar")
        prompt.authenticate(info.build())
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

    override fun changePassword(current: String, password: String) = task {
        api("/auth/password", JSONObject().put("current", current).put("password", password))
        state.dialog = Dialogs.NONE
        state.say("Contraseña cambiada. Cerramos tu sesión en otros celulares.", Tone.SUCCESS, MoviMood.HAPPY)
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
        /** Solo en la versión de pruebas (.qa): abre sin bloqueo para las pruebas automáticas. */
        const val SKIP_LOCK = "skip_lock"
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
