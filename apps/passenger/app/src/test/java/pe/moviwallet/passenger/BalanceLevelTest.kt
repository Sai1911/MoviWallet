package pe.moviwallet.passenger

import org.junit.Assert.assertEquals
import org.junit.Test
import pe.moviwallet.passenger.domain.BalanceLevel

class BalanceLevelTest {
    @Test fun boundariesUseCentsWithoutRounding() {
        listOf(0, 1, 499).forEach { assertEquals(BalanceLevel.LOW, BalanceLevel.fromCents(it)) }
        listOf(500, 501, 999).forEach { assertEquals(BalanceLevel.MEDIUM, BalanceLevel.fromCents(it)) }
        listOf(1000, 1001, 1000000).forEach { assertEquals(BalanceLevel.OPTIMAL, BalanceLevel.fromCents(it)) }
    }
    @Test fun topupsAndDebitsChangeLevelInBothDirections() {
        val balances = listOf(0, 500, 1000, 800, 400, 1400)
        assertEquals(listOf(1, 2, 3, 2, 1, 3), balances.map { BalanceLevel.fromCents(it).bars })
    }
}
