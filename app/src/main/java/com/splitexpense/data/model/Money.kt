package com.splitexpense.data.model

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.floor

// Money helpers. Amounts are stored as REAL in the DB, but every amount that is written is a whole
// number of cents, and all split / balance arithmetic happens in Long cents. Doing the math in
// Double and rounding each share independently is what used to leak cents (100 / 3 → 3 × 33.33).

/**
 * Exact cents for an amount, rounded half-up. Goes through the shortest decimal representation
 * (`BigDecimal.valueOf`) so binary noise doesn't flip the rounding: 1.005 → 101, not 100.
 */
fun Double.toCents(): Long {
    require(isFinite()) { "Amount must be a finite number" }
    return BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).unscaledValue().toLong()
}

fun Long.centsToAmount(): Double = this / 100.0

/** [amount] rounded to whole cents. */
fun roundToCents(amount: Double): Double = amount.toCents().centsToAmount()

/**
 * Distributes exactly [totalCents] over the keys of [rawCents] (unrounded shares, in cents) by the
 * largest-remainder method: every key gets the floor of its share, and the cents left over go one
 * at a time to the largest fractional parts (ties: key iteration order). A negative remainder takes
 * cents from the smallest fractional parts. Result values always sum to [totalCents].
 */
fun <K> allocateCents(totalCents: Long, rawCents: Map<K, Double>): Map<K, Long> {
    if (rawCents.isEmpty()) return emptyMap()
    val keys = rawCents.keys.toList()
    val result = LinkedHashMap<K, Long>()
    keys.forEach { result[it] = floor(rawCents.getValue(it)).toLong() }
    var remainder = totalCents - result.values.sum()
    if (remainder == 0L) return result

    val byFractionDesc = keys.sortedByDescending { rawCents.getValue(it) - result.getValue(it) }
    val order = if (remainder > 0) byFractionDesc else byFractionDesc.asReversed()
    val step = if (remainder > 0) 1L else -1L
    var i = 0
    while (remainder != 0L) {
        val key = order[i % order.size]
        result[key] = result.getValue(key) + step
        remainder -= step
        i++
    }
    return result
}

/** [totalCents] split as evenly as possible over [keys]; the first keys get the spare cents. */
fun <K> splitEvenly(totalCents: Long, keys: List<K>): Map<K, Long> {
    if (keys.isEmpty()) return emptyMap()
    val each = totalCents.toDouble() / keys.size
    return allocateCents(totalCents, keys.associateWith { each })
}

/** [totalCents] split in proportion to [weights] (weights ≤ 0 are ignored). Empty if no weight is positive. */
fun <K> allocateByWeight(totalCents: Long, weights: Map<K, Double>): Map<K, Long> {
    val positive = weights.filterValues { it > 0 }
    val sum = positive.values.sum()
    if (sum <= 0) return emptyMap()
    return allocateCents(totalCents, positive.mapValues { (_, w) -> totalCents * w / sum })
}

/**
 * Makes split amounts sum exactly to [amountCents] when they're off only by rounding drift (at most
 * one cent per split). Anything bigger is a caller bug, not rounding, so it throws.
 */
fun <K> reconcileToTotal(amountCents: Long, splitCents: Map<K, Long>): Map<K, Long> {
    val drift = amountCents - splitCents.values.sum()
    if (drift == 0L) return splitCents
    require(splitCents.isNotEmpty() && abs(drift) <= splitCents.size) {
        "Split amounts must add up to the expense total"
    }
    return allocateCents(amountCents, splitCents.mapValues { (_, c) -> c + drift.toDouble() / splitCents.size })
}

// ── Text ↔ number (locale-independent) ────────────────────────────────────────

/**
 * Parses user / form text as an amount. Accepts a comma as the decimal separator, because
 * `KeyboardType.Decimal` shows "," on many locales (de, fr, es, id, pt-BR …).
 */
fun parseAmount(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

/**
 * Filters a keystroke in a decimal text field: digits with at most one separator ("." or "," —
 * `KeyboardType.Decimal` shows "," on many locales) and [maxDecimals] decimals. Returns the text
 * **unchanged** if valid, null to reject it. It deliberately doesn't rewrite "," to ".": changing the
 * text under the keyboard makes the IME resync, which can drop a keystroke typed at that moment.
 * Values are read with [parseAmount], which accepts either separator.
 */
fun sanitizeDecimalInput(text: String, maxDecimals: Int = 2): String? {
    val pattern = Regex("^\\d*[.,]?\\d{0,$maxDecimals}$")
    return if (text.isEmpty() || pattern.matches(text)) text else null
}

/**
 * An amount as text for an editable field: always "1234.50", never the device locale's "1234,50"
 * (which `String.format` without a Locale would produce, and which then failed to parse back).
 */
fun Double.toAmountInput(): String =
    BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).toPlainString()

/** A weight (percentage / quantity) as text without losing precision or adding noise: 60, 1.5, 33.33. */
fun Double.toWeightInput(): String =
    BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()

// ── Display formatting ────────────────────────────────────────────────────────

/** The real minus sign (U+2212), wider than a hyphen and read as "minus" by screen readers. */
const val MINUS_SIGN = "−"

/** Currencies grouped the Indian way (1,23,45,678.00) rather than in thousands. */
private val INDIAN_GROUPING_SYMBOLS = setOf("₹", "₨")

/**
 * An amount for display: "₹83,663.50", "−₹6,248.98" (minus before the symbol), "+₹12.00" when
 * [signed]. Always "." for decimals and "," for grouping, never the device locale (a German phone
 * would otherwise show "83.663,50"). Rupee symbols use Indian grouping ("₹1,23,456.78").
 * Rounds half-up to cents; an amount that rounds to zero is unsigned ("₹0.00").
 */
fun formatMoney(amount: Double, symbol: String, signed: Boolean = false): String {
    val cents = if (amount.isFinite()) amount.toCents() else 0L
    val absCents = abs(cents)
    val whole = groupDigits((absCents / 100).toString(), indian = symbol in INDIAN_GROUPING_SYMBOLS)
    val fraction = (absCents % 100).toString().padStart(2, '0')
    val sign = when {
        cents < 0 -> MINUS_SIGN
        signed && cents > 0 -> "+"
        else -> ""
    }
    return "$sign$symbol$whole.$fraction"
}

/** Digits grouped in threes, or Indian style (last three, then twos) when [indian]. */
internal fun groupDigits(digits: String, indian: Boolean): String {
    if (digits.length <= 3) return digits
    val head = digits.dropLast(3)
    val tail = digits.takeLast(3)
    val size = if (indian) 2 else 3
    val groups = head.reversed().chunked(size).map { it.reversed() }.reversed()
    return groups.joinToString(",") + "," + tail
}

/** A percentage for display: "60%", "33.33%" (at most 2 decimals, "." always). */
fun formatPercent(value: Double): String {
    val v = if (value.isFinite()) value else 0.0
    return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%"
}

/**
 * A share of a total as a whole percentage: "74%", "18%", "<1%" for a non-zero share under 0.5%.
 * The one rounding rule for "share of total" figures — chart centre and legend, Who paid what, and
 * the PDF category table all use it, so the app and the report always agree.
 */
fun formatShare(part: Double, total: Double): String {
    if (!part.isFinite() || !total.isFinite() || total == 0.0) return "0%"
    val pct = part / total * 100
    val whole = BigDecimal.valueOf(pct).setScale(0, RoundingMode.HALF_UP).toInt()
    return if (whole == 0 && part != 0.0) "<1%" else "$whole%"
}

/**
 * Compact amount for tight spots (Home group rows and the Home summary strip only):
 * "₹83.7K", "₹1.54L", "₹2.5Cr" for rupees; "$83.7K", "$1.54M", "$2.1B" otherwise. Three
 * significant figures, uppercase units, "." always, minus before the symbol. Under 1,000 it shows
 * whole units ("₹950"), or cents for amounts under 1 ("₹0.40"). The amount is rounded to three
 * significant figures *before* the unit is chosen, so 99,999 becomes "₹1L", not "₹100K".
 */
fun formatMoneyCompact(amount: Double, symbol: String, signed: Boolean = false): String {
    val cents = if (amount.isFinite()) amount.toCents() else 0L
    val a = abs(cents) / 100.0
    val sign = when {
        cents < 0 -> MINUS_SIGN
        signed && cents > 0 -> "+"
        else -> ""
    }
    if (a < 1_000) {
        val body = if (a < 1 && cents != 0L) BigDecimal.valueOf(a).setScale(2, RoundingMode.HALF_UP).toPlainString()
        else BigDecimal.valueOf(a).setScale(0, RoundingMode.HALF_UP).toPlainString()
        return "$sign$symbol$body"
    }
    val rounded = BigDecimal.valueOf(a).round(java.math.MathContext(3, RoundingMode.HALF_UP)).toDouble()
    val units = if (symbol in INDIAN_GROUPING_SYMBOLS) {
        listOf(1e7 to "Cr", 1e5 to "L", 1e3 to "K")
    } else {
        listOf(1e9 to "B", 1e6 to "M", 1e3 to "K")
    }
    val (size, suffix) = units.first { rounded >= it.first }
    val v = rounded / size
    val body = BigDecimal.valueOf(v).round(java.math.MathContext(3, RoundingMode.HALF_UP))
        .stripTrailingZeros().toPlainString()
    return "$sign$symbol$body$suffix"
}

/**
 * Whole units for chart labels: "+₹19,007", "−₹15,483" (half-up from the exact cents, same grouping
 * and sign rules as [formatMoney]).
 */
fun formatMoneyWhole(amount: Double, symbol: String, signed: Boolean = false): String {
    val cents = if (amount.isFinite()) amount.toCents() else 0L
    val whole = BigDecimal.valueOf(abs(cents), 2).setScale(0, RoundingMode.HALF_UP).toLong()
    val sign = when {
        whole != 0L && cents < 0 -> MINUS_SIGN
        whole != 0L && signed && cents > 0 -> "+"
        else -> ""
    }
    return sign + symbol + groupDigits(whole.toString(), indian = symbol in INDIAN_GROUPING_SYMBOLS)
}
