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
    /** Monto dentro de una frase: el espacio no se parte, así «S/» no queda solo al final de una línea. */
    fun moneyInline(cents: Int) = money(cents).replace(' ', '\u00A0')
    private fun keepTime(s: String) = s.replace(Regex("[\\s\\u00A0\\u202F]([ap])\\.[\\s\\u00A0\\u202F]?m\\."), "\u00A0$1.\u00A0m.")

    /** true si el movimiento suma saldo. */
    fun isIncome(e: JSONObject) = e.optString("type") in listOf("TOPUP", "RECEIVED")

    fun signedMoney(e: JSONObject) = when {
        e.optString("type") == "REPAY" && e.optString("peer").startsWith("TARJETA") -> money(e.optInt("amount"))
        isIncome(e) -> "+ " + money(e.optInt("amount"))
        else -> "− " + money(e.optInt("amount"))
    }

    /** Nombre visible de cada servicio: A es el Corredor y B el Tren. */
    fun operatorName(op: String) = when (op) { "A" -> "Corredor"; "B" -> "Tren"; else -> op }
    /** Con artículo, para frases: «en el Corredor». */
    fun operatorThe(op: String) = "el " + operatorName(op)

    fun movement(e: JSONObject) = when (e.optString("type")) {
        "TOPUP" -> if (e.optString("peer").startsWith("TARJETA")) "Recarga con " + e.optString("peer").removePrefix("TARJETA ").replace(' ', '\u00A0') else "Recarga"
        "SENT" -> "Envío a " + e.optString("peer")
        "RECEIVED" -> "Recibido de " + e.optString("peer")
        "REPAY" -> if (e.optString("peer").startsWith("TARJETA")) "Pasaje de emergencia pagado con " + e.optString("peer").removePrefix("TARJETA ")
            else "Pasaje de emergencia pagado con tu recarga"
        else -> "Viaje en " + operatorThe(e.optString("operator_id")) +
            (if (e.optString("peer") == "SIN CONEXION") " sin conexión" else "") +
            if (e.optInt("advance") > 0) " (adelantado)" else ""
    }

    fun filterOf(e: JSONObject) = when (e.optString("type")) {
        "TOPUP" -> "Recargas"
        "TRIP", "REPAY" -> "Viajes"
        else -> "Envíos y recibidos"
    }

    fun date(iso: String): String = runCatching { keepTime(Instant.parse(iso).atZone(lima).format(dateTime)) }.getOrDefault(iso)

    fun hour(instant: Instant): String = keepTime(instant.atZone(lima).format(hour))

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

    fun dueDate(iso: String): String = runCatching { Instant.parse(iso).atZone(lima).format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM, h:mm a", spanish)) }.getOrDefault(iso)

    /** Lo que se cobrará hoy según el beneficio y la hora de Lima (misma regla que la API). */
    fun fareFor(profile: String, base: Int, pricing: JSONObject): Int {
        if (profile == "PNP" || profile == "CONADIS") return 0
        val hour = java.time.ZonedDateTime.now(lima).hour
        val studyHours = hour >= pricing.optInt("start_hour") && hour < pricing.optInt("end_hour")
        if ((profile == "UNIVERSITARIO" || profile == "INSTITUTO") && !studyHours) return base
        return if (profile in setOf("UNIVERSITARIO", "INSTITUTO", "ESCOLAR")) base / 2 else base
    }

    fun firstName(name: String) = name.trim().split(" ").firstOrNull().orEmpty()
}
