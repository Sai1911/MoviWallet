package pe.moviwallet.passenger.domain

/** Umbrales de orientación en céntimos; no modifican la tarifa ni autorizan un viaje. */
enum class BalanceLevel(val label: String, val bars: Int) {
    LOW("Saldo bajo", 1), MEDIUM("Saldo medio", 2), OPTIMAL("Saldo óptimo", 3);

    companion object {
        fun fromCents(cents: Int): BalanceLevel = when {
            cents >= 1000 -> OPTIMAL
            cents >= 500 -> MEDIUM
            else -> LOW
        }
    }
}
