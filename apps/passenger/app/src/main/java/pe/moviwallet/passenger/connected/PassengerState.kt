package pe.moviwallet.passenger.connected

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import pe.moviwallet.passenger.ui.components.MoviMood

/** Tono del aviso que se muestra arriba de cada pantalla. Siempre va con ícono y texto, no solo color. */
enum class Tone { INFO, SUCCESS, ERROR }

/** Secciones de la barra inferior, en su orden. Pagar va al centro y destacado. */
enum class PassengerTab(val label: String) {
    HOME("Inicio"), HISTORY("Historial"), TRAVEL("Pagar"), TOPUP("Recargar"), ACCOUNT("Mi cuenta")
}

/** Pantallas que se abren encima de una pestaña, con flecha para volver. */
enum class Page(val title: String) {
    NONE(""), IDENTITY("Confirma tu identidad"), BENEFITS("Medio pasaje y pase libre"), EMERGENCY("Pasaje de emergencia")
}

/** Diálogos de la billetera conectada. */
object Dialogs {
    const val NONE = ""
    const val SEND = "send"
    const val VERIFY = "verify"
    const val RESET = "reset"
    const val HELP = "help"
    const val REVOKE = "revoke"
    const val LOGOUT = "logout"
    const val CARD = "card"
    const val PASSWORD = "password"
}

/** Estado observable de la billetera conectada; lo modifica [ConnectedActivity] y lo dibujan las pantallas. */
class PassengerState {
    var base by mutableStateOf(pe.moviwallet.passenger.BuildConfig.API_URL)
    var token by mutableStateOf("")
    var credential by mutableStateOf("")
    var accountEmail by mutableStateOf("")
    var wallet by mutableStateOf<JSONObject?>(null)
    var message by mutableStateOf("")
    var tone by mutableStateOf(Tone.INFO)
    var mood by mutableStateOf(MoviMood.IDLE)
    var busy by mutableStateOf(false)
    var pending by mutableStateOf<JSONObject?>(null)
    var doc by mutableStateOf<String?>(null)
    var portrait by mutableStateOf<String?>(null)
    var dialog by mutableStateOf(Dialogs.NONE)
    var destination by mutableStateOf("")
    var amountText by mutableStateOf("")
    /** Monto elegido en Recargar, en céntimos. */
    var topupAmount by mutableStateOf(1000)
    var filter by mutableStateOf("Todos")
    var confirmSend by mutableStateOf(false)
    var receipt by mutableStateOf<JSONObject?>(null)
    var tab by mutableStateOf(PassengerTab.HOME)
    var page by mutableStateOf(Page.NONE)
    /** Fin del pase habilitado, en SystemClock.elapsedRealtime(); 0 si está cerrado. */
    var passUntil by mutableLongStateOf(0L)
    /** true cuando el lector ya recibió la firma del pase. */
    var passSent by mutableStateOf(false)
    var largeText by mutableStateOf(false)
    /** Verificación de identidad en curso y su resultado (respuesta de /applications). */
    /** La billetera está bloqueada hasta confirmar con huella, rostro o el PIN del celular. */
    var locked by mutableStateOf(false)
    /** Pago del pasaje: se está enviando y su resultado (respuesta de /pay). */
    var paying by mutableStateOf(false)
    var payResult by mutableStateOf<JSONObject?>(null)
    /** Sin conexión con el servidor (el último intento falló por red). */
    var offline by mutableStateOf(false)
    /** Viajes pagados sin conexión, firmados por el celular, que faltan enviar al servidor. */
    var offlineQueue by mutableStateOf<List<JSONObject>>(emptyList())
    var verifying by mutableStateOf(false)
    var verifyResult by mutableStateOf<JSONObject?>(null)

    val signedIn get() = token.isNotBlank()
    val identityApproved get() = wallet?.optBoolean("identityApproved") == true
    val balance get() = wallet?.optJSONObject("wallet")?.optInt("balance")
    /** Saldo confirmado menos los viajes sin conexión que aún no se registran. */
    val estimatedBalance get() = balance?.let { it - offlineQueue.sumOf { t -> t.optInt("amount") } }
    /** Pasaje de emergencia: límite, deuda, fecha de cobro y tarjeta vinculada. */
    val advance get() = wallet?.optJSONObject("advance")
    val card get() = advance?.optJSONObject("card")
    val debt get() = advance?.optInt("debt") ?: 0
    /** Beneficio con el que se cobra hoy (NORMAL si no tiene). */
    val profile get() = wallet?.optString("profile").orEmpty().ifBlank { "NORMAL" }
    val applications: List<JSONObject> get() {
        val list = wallet?.optJSONArray("applications") ?: return emptyList()
        return (0 until list.length()).map { list.getJSONObject(it) }
    }
    /** Ya envió sus fotos y el equipo las está revisando: no se vuelven a pedir. */
    val identityPending get() = !identityApproved &&
        applications.any { it.optString("kind") == "IDENTITY" && it.optString("effective_status") == "PENDING" }

    fun say(text: String, tone: Tone = Tone.INFO, mood: MoviMood = this.mood) {
        message = text; this.tone = tone; this.mood = mood
    }
}

/** Acciones que las pantallas piden a la actividad. */
interface PassengerActions {
    fun auth(register: Boolean, name: String, document: String, email: String, password: String)
    fun refresh()
    fun logout()
    fun topup(amount: Int)
    fun retryPending()
    fun transferReviewed()
    fun bind()
    /** Paga el pasaje en el bus de la empresa A o B. */
    fun pay(operator: String)
    /** Desbloquea la billetera con huella, rostro o PIN. */
    fun unlockApp()
    fun revoke()
    fun submitApplication(kind: String, reference: String, evidence: String, onSent: () -> Unit)
    /** Foto del DNI (face=false) o selfie (face=true), con la cámara o desde la galería. */
    fun capture(face: Boolean, camera: Boolean)
    fun clearPhoto(face: Boolean)
    fun verifyIdentity(dni: String)
    fun requestCode(address: String, purpose: String)
    fun confirmCode(address: String, purpose: String, code: String, password: String)
    fun changePassword(current: String, password: String)
    fun setLargeText(enabled: Boolean)
    fun linkCard(number: String, month: Int, year: Int, cvv: String, holder: String)
    fun removeCard()
    fun payAdvance()
    fun dismissMessage()
}
