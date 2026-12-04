package com.splitexpense.data.model

import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.Settlement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class MoneyTest {

    // ── Cents ─────────────────────────────────────────────────────────────────

    @Test
    fun toCents_roundsHalfUpWithoutBinaryNoise() {
        assertEquals(101L, 1.005.toCents())          // naive Math.round(1.005 * 100) gives 100
        assertEquals(3333L, (100.0 / 3).toCents())
        assertEquals(-1250L, (-12.5).toCents())
        assertEquals(30L, (0.1 + 0.2).toCents())
    }

    @Test
    fun splitEvenly_sumsExactly_andGivesSpareCentsToFirstKeys() {
        val shares = splitEvenly(10_000L, listOf("a", "b", "c"))
        assertEquals(mapOf("a" to 3334L, "b" to 3333L, "c" to 3333L), shares)
        assertEquals(10_000L, shares.values.sum())
    }

    @Test
    fun splitEvenly_sumsExactlyForManyAwkwardTotals() {
        for (total in listOf(1L, 2L, 99L, 100L, 101L, 9_999L, 123_457L)) {
            for (n in 1..7) {
                val shares = splitEvenly(total, (1..n).map { "m$it" })
                assertEquals("total=$total n=$n", total, shares.values.sum())
                assertTrue(shares.values.max() - shares.values.min() <= 1)
            }
        }
    }

    @Test
    fun allocateByWeight_sumsExactly() {
        val shares = allocateByWeight(10_000L, mapOf("a" to 33.33, "b" to 33.33, "c" to 33.34))
        assertEquals(10_000L, shares.values.sum())
        val skewed = allocateByWeight(1_001L, mapOf("a" to 1.0, "b" to 1.0, "c" to 1.0, "d" to 0.0))
        assertEquals(1_001L, skewed.values.sum())
        assertEquals(setOf("a", "b", "c"), skewed.keys)
    }

    @Test
    fun allocateCents_handlesNegativeTotals() {
        val shares = allocateCents(-1_000L, mapOf("a" to -333.3, "b" to -333.3, "c" to -333.4))
        assertEquals(-1_000L, shares.values.sum())
    }

    @Test
    fun reconcileToTotal_fixesDriftButRejectsRealMismatch() {
        val fixed = reconcileToTotal(10_000L, mapOf("a" to 3333L, "b" to 3333L, "c" to 3333L))
        assertEquals(10_000L, fixed.values.sum())
        val error = runCatching { reconcileToTotal(10_000L, mapOf("a" to 5_000L, "b" to 4_000L)) }
        assertTrue(error.exceptionOrNull() is IllegalArgumentException)
    }

    // ── The original leak, end to end ─────────────────────────────────────────

    @Test
    fun equalSplits_leaveNoPhantomBalance_evenAfterManyExpenses() {
        val members = listOf("a", "b", "c").map { Member(it, "g", it.uppercase()) }
        val expenses = (1..30).map { Expense("e$it", "g", "Lunch", 100.0, paidById = "a") }
        val splits = expenses.flatMap { e ->
            splitEvenly(e.amount.toCents(), members.map { it.id }).map { (id, c) ->
                ExpenseSplit("${e.id}-$id", e.id, id, c.centsToAmount())
            }
        }
        val balances = calculateBalances(members, expenses, splits)
        assertEquals(0L, balances.sumOf { it.netBalance.toCents() })

        // Settling every suggested debt brings everyone to exactly zero.
        val settlements = simplifyDebts(balances).mapIndexed { i, d ->
            Settlement("s$i", "g", d.fromId, d.toId, d.fromName, d.toName, d.amount)
        }
        val after = calculateBalances(members, expenses, splits, settlements)
        after.forEach { assertEquals(0L, it.netBalance.toCents()) }
        assertTrue(simplifyDebts(after).isEmpty())
    }

    @Test
    fun simplifyDebts_amountsAreWholeCents() {
        val balances = listOf(
            MemberBalance("a", "A", 0, 66.67),
            MemberBalance("b", "B", 0, -33.33),
            MemberBalance("c", "C", 0, -33.34)
        )
        val debts = simplifyDebts(balances)
        assertEquals(6_667L, debts.sumOf { it.amount.toCents() })
        debts.forEach { assertEquals(it.amount, roundToCents(it.amount), 0.0) }
    }

    // ── Locale-independent text ───────────────────────────────────────────────

    @Test
    fun formattingAndParsing_ignoreTheDeviceLocale() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)                       // "%.2f".format(100.0) == "100,00" here
            assertEquals("100.00", 100.0.toAmountInput())
            assertEquals("33.33", (100.0 / 3).toAmountInput())
            assertEquals(100.5, parseAmount("100,50")!!, 0.0)
            assertEquals(100.5, parseAmount(" 100.50 ")!!, 0.0)
            assertEquals("1.5", 1.5.toWeightInput())
            assertEquals("60", 60.0.toWeightInput())
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun parseAmount_rejectsGarbage() {
        assertNull(parseAmount(""))
        assertNull(parseAmount("abc"))
        assertNull(parseAmount("NaN"))
        assertNull(parseAmount("Infinity"))
    }

    @Test
    fun sanitizeDecimalInput_acceptsEitherSeparatorWithoutRewriting() {
        assertEquals("12,5", sanitizeDecimalInput("12,5"))     // kept as typed; parseAmount reads it
        assertEquals(12.5, parseAmount(sanitizeDecimalInput("12,5")!!)!!, 0.0)
        assertEquals("12.50", sanitizeDecimalInput("12.50"))
        assertEquals("", sanitizeDecimalInput(""))
        assertEquals("0,", sanitizeDecimalInput("0,"))
        assertNull(sanitizeDecimalInput("1.2,3"))
        assertNull(sanitizeDecimalInput("12.505"))
        assertNull(sanitizeDecimalInput("1,2,3"))
        assertNull(sanitizeDecimalInput("12a"))
    }
}
