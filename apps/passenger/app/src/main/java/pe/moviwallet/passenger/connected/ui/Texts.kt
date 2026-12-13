package pe.moviwallet.passenger.connected.ui

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Textos y formatos en lenguaje sencillo para la billetera conectada. */
object Texts {
    private val lima = ZoneId.of("America/Lima")
    private val spanish = Locale.forLanguageTag("es-PE")
    private val dateTime = DateTimeFormatter.ofPattern("d 'de' MMMM, h:mm a", spanish)
    private val hour = DateTimeFormatter.ofPattern("h:mm a", spanish)

    fun money(cents: Int) = "S/ %.2f".format(Locale.US, cents / 100.0)

    /** true si el movimiento suma saldo. */
    fun isIncome(e: JSONObject) = e.optString("type") in listOf("TOPUP", "RECEIVED")

    fun signedMoney(e: JSONObject) = (if (isIncome(e)) "+ " else "− ") + money(e.optInt("amount"))

    fun movement(e: JSONObject) = when (e.optString("type")) {
        "TOPUP" -> "Recarga"
        "SENT" -> "Envío a " + e.optString("peer")
        "RECEIVED" -> "Recibido de " + e.optString("peer")
        else -> "Viaje en Empresa " + e.optString("operator_id")
    }

    fun filterOf(e: JSONObject) = when (e.optString("type")) {
        "TOPUP" -> "Recargas"
        "TRIP" -> "Viajes"
        else -> "Envíos y recibidos"
    }

    fun date(iso: String): String = runCatching { Instant.parse(iso).atZone(lima).format(dateTime) }.getOrDefault(iso)

    fun hour(instant: Instant): String = instant.atZone(lima).format(hour)

    fun benefitName(kind: String) = when (kind) {
        "IDENTITY" -> "Documento de identidad"
        "UNIVERSITARIO" -> "Universitario"
        "INSTITUTO" -> "Estudiante de instituto"
        "ESCOLAR" -> "Escolar"
        "PNP" -> "Policía en actividad"
        "CONADIS" -> "Persona con discapacidad (CONADIS)"
        else -> "Pasaje completo"
    }

    fun benefitHint(kind: String) = when (kind) {
        "IDENTITY" -> "Primer paso: confirma quién eres con tu DNI"
        "UNIVERSITARIO", "INSTITUTO" -> "Medio pasaje en el horario de estudio"
        "ESCOLAR" -> "Medio pasaje todo el día"
        "PNP", "CONADIS" -> "Pase libre"
        else -> ""
    }

    fun statusName(status: String) = when (status) {
        "PENDING" -> "En revisión"
        "APPROVED" -> "Aprobado"
        "REJECTED" -> "Rechazado"
        "EXPIRED" -> "Vencido"
        "REVOKED" -> "Anulado"
        else -> "En proceso"
    }

    fun firstName(name: String) = name.trim().split(" ").firstOrNull().orEmpty()
}
