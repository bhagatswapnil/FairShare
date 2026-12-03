package com.splitexpense.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.splitexpense.R
import com.splitexpense.data.db.entity.Category
import com.splitexpense.data.db.entity.Expense
import com.splitexpense.data.db.entity.ExpenseItem
import com.splitexpense.data.db.entity.ExpenseItemShare
import com.splitexpense.data.db.entity.ExpenseSplit
import com.splitexpense.data.db.entity.Group
import com.splitexpense.data.db.entity.ItemSplitMode
import com.splitexpense.data.db.entity.Member
import com.splitexpense.data.db.entity.Settlement
import com.splitexpense.data.db.entity.SplitType
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.formatShare
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A4 expense report (J1 / J2), always in the light "Warm paper" palette.
 *
 * Page 1: ink header band (wordmark, "Expense Report", timestamp), the group with its period, three
 * stat tiles, Member balances (Paid / Share / Balance, linked accounts with member sub-rows),
 * Payments to settle (owe rows, then settled rows) and Spending by category (legend + donut, the
 * same whole-percent rounding as the app). Category gets its own page when it doesn't fit.
 *
 * Page 2+: Expenses — Date · Expense ("Paid by X · Category") · Split summary · Amount, newest
 * first. Itemised expenses expand into a Bill items sub-table (item · assigned to · amount, ∝ for
 * proportional lines) ending in "Total from items". A final Total row closes the table.
 *
 * Archivo throughout (tabular figures); money via the app's locale-independent [formatMoney].
 */
class PdfExporter(private val context: Context) {

    // ── Page geometry (pt) ───────────────────────────────────────────────────────────────────
    private val PW = 595f
    private val PH = 842f
    private val M = 36f
    private val CW = PW - 2 * M
    private val BOTTOM = PH - 48f          // content must end above the footer

    // ── Palette (light tokens) ───────────────────────────────────────────────────────────────
    private val INK = Color.parseColor("#201E1D")
    private val INK2 = Color.parseColor("#605D5D")
    private val LINE = Color.parseColor("#E2E0E0")
    private val TILE = Color.parseColor("#EFEEEE")
    private val ON_INK = Color.parseColor("#F3F2F2")
    private val ON_INK_SOFT = Color.parseColor("#C9C6C6")
    private val ACCENT_ON_INK = Color.parseColor("#FF563C")
    private val OWED = Color.parseColor("#1C6E3D")
    private val OWED_BG = Color.parseColor("#E4F1E7")
    private val OWE = Color.parseColor("#AE1800")
    private val OWE_BG = Color.parseColor("#FFF2EF")
    private val WHITE = Color.WHITE

    private val periodFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    private val dayFmt = SimpleDateFormat("d MMM", Locale.getDefault())
    private val tsFmt = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    private val stamp: String by lazy { tsFmt.format(Date()) }

    // Archivo (bundled), one static file per weight.
    private val archivo: Map<Int, Typeface> by lazy {
        mapOf(
            400 to font(R.font.archivo_regular, Typeface.DEFAULT),
            500 to font(R.font.archivo_medium, Typeface.DEFAULT),
            600 to font(R.font.archivo_semibold, Typeface.DEFAULT_BOLD),
            700 to font(R.font.archivo_bold, Typeface.DEFAULT_BOLD),
            800 to font(R.font.archivo_extrabold, Typeface.DEFAULT_BOLD),
        )
    }

    private fun font(res: Int, fallback: Typeface): Typeface =
        runCatching { ResourcesCompat.getFont(context, res) }.getOrNull() ?: fallback

    private fun archivoFor(weight: Int): Typeface = archivo.getValue(archivo.keys.minBy { kotlin.math.abs(it - weight) })

    // ── Public API ───────────────────────────────────────────────────────────────────────────

    fun export(
        group: Group,
        members: List<Member>,
        expenses: List<Expense>,
        splits: List<ExpenseSplit>,
        balances: List<MemberBalance>,
        debts: List<DebtTransaction>,
        settlements: List<Settlement> = emptyList(),
        expenseItems: List<ExpenseItem> = emptyList(),
        itemShares: List<ExpenseItemShare> = emptyList(),
        // Currency is app-wide (AppSettingsManager); callers pass the live symbol. The default is
        // a legacy fallback to the group's vestigial currencyCode.
        currencySymbol: String = currencySymbolFor(group.currencyCode)
    ): Uri {
        val doc = PdfDocument()
        val memberMap = members.associateBy { it.id }
        val splitsMap = splits.groupBy { it.expenseId }
        val itemsMap = expenseItems.groupBy { it.expenseId }
        val sharesByItem = itemShares.groupBy { it.itemId }
        // Each member's raw expense share (sum of their split amounts) — the Share column reflects
        // expense obligations, not the settlement-adjusted net balance.
        val memberShareMap = splits.groupBy { it.memberId }.mapValues { (_, s) -> s.sumOf { it.amount } }

        val p1 = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), 1).create())
        val y = drawSummaryPage(p1.canvas, group, members, expenses, balances, debts, settlements, memberShareMap, currencySymbol)
        var nextPage = 2
        val catH = categorySectionHeight(expenses)
        if (catH == 0f || y + catH <= BOTTOM) {
            drawCategorySection(p1.canvas, y, expenses, currencySymbol)
            pageFooter(p1.canvas, 1)
            doc.finishPage(p1)
        } else {
            // Not enough room under the balances: spending by category gets its own page.
            pageFooter(p1.canvas, 1)
            doc.finishPage(p1)
            val p2 = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), nextPage).create())
            pageHeader(p2.canvas, group)
            drawCategorySection(p2.canvas, 80f, expenses, currencySymbol)
            pageFooter(p2.canvas, nextPage)
            doc.finishPage(p2)
            nextPage++
        }

        drawExpensePages(doc, nextPage, group, expenses, splitsMap, memberMap, itemsMap, sharesByItem, currencySymbol)

        val fileName = "FairShare_${group.name.replace(Regex("[^A-Za-z0-9]"), "_")}.pdf"
        val file = File(context.cacheDir, fileName)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    private fun money(amount: Double, symbol: String, signed: Boolean = false) = formatMoney(amount, symbol, signed)

    // ── Page 1: summary ──────────────────────────────────────────────────────────────────────

    private fun drawSummaryPage(
        c: Canvas,
        group: Group,
        members: List<Member>,
        expenses: List<Expense>,
        balances: List<MemberBalance>,
        debts: List<DebtTransaction>,
        settlements: List<Settlement>,
        memberShares: Map<String, Double>,
        currencySymbol: String
    ): Float {
        // Ink header band: "Fair" + "Share" (accent), "Expense Report", timestamp.
        c.drawRect(0f, 0f, PW, 67f, fill(INK))
        val x = drawRun(c, "Fair", M, 31f, txt(WHITE, 15f, 800))
        drawRun(c, "Share", x, 31f, txt(ACCENT_ON_INK, 15f, 800))
        c.drawText("Expense Report", M, 49f, txt(ON_INK_SOFT, 9f))
        c.drawText(stamp, PW - M, 49f, txt(ON_INK_SOFT, 9f, right = true))

        // Group, description · period
        var y = 117f
        val titlePaint = txt(INK, 22f, 800)
        c.drawText(fit("${group.emoji} ${group.name}", titlePaint, CW), M, y, titlePaint)
        val period = if (expenses.isNotEmpty()) {
            "${periodFmt.format(Date(expenses.minOf { it.date }))} – ${periodFmt.format(Date(expenses.maxOf { it.date }))}"
        } else null
        val sub = listOfNotNull(group.description.takeIf { it.isNotBlank() }, period).joinToString(" · ")
        if (sub.isNotBlank()) {
            y += 20f
            c.drawText(fit(sub, txt(INK2, 10f), CW), M, y, txt(INK2, 10f))
        }
        y += 19f

        // Stat tiles
        val total = expenses.sumOf { it.amount }
        val tiles = listOf(money(total, currencySymbol) to "Total spent", "${expenses.size}" to "Expenses", "${members.size}" to "Members")
        val tileW = (CW - 16f) / 3f
        tiles.forEachIndexed { i, (value, label) ->
            val bx = M + i * (tileW + 8f)
            c.drawRoundRect(RectF(bx, y, bx + tileW, y + 59f), 10f, 10f, fill(TILE))
            c.drawText(fit(value, txt(INK, 14f, 700), tileW - 24f), bx + 12f, y + 26f, txt(INK, 14f, 700))
            c.drawText(label, bx + 12f, y + 45f, txt(INK2, 10f))
        }
        y += 87f

        // ── Member balances ──
        sectionTitle(c, y, "Member balances"); y += 27f
        val colPaid = M + 285f
        val colShare = M + 404f
        val colBal = PW - M
        c.drawText("Member", M, y, txt(INK2, 9.5f, 600))
        c.drawText("Paid", colPaid, y, txt(INK2, 9.5f, 600, right = true))
        c.drawText("Share", colShare, y, txt(INK2, 9.5f, 600, right = true))
        c.drawText("Balance", colBal, y, txt(INK2, 9.5f, 600, right = true))
        y += 10f; line(c, y, 1f, INK); y += 18f

        val memberNameById = members.associate { it.id to it.name }
        for (bal in balances) {
            // A linked-account row covers several members — sum over all of them.
            val paid = expenses.filter { it.paidById in bal.memberIds }.sumOf { it.amount }
            val share = bal.memberIds.sumOf { memberShares[it] ?: 0.0 }
            val (netTxt, netColor) = when {
                bal.netBalance > 0.01 -> money(bal.netBalance, currencySymbol, signed = true) to OWED
                bal.netBalance < -0.01 -> money(bal.netBalance, currencySymbol) to OWE
                else -> "Settled" to INK2
            }
            c.drawText(fit(bal.memberName, txt(INK, 10f), colPaid - M - 110f), M, y, txt(INK, 10f))
            c.drawText(money(paid, currencySymbol), colPaid, y, txt(INK, 10f, right = true))
            c.drawText(money(share, currencySymbol), colShare, y, txt(INK, 10f, right = true))
            c.drawText(netTxt, colBal, y, txt(netColor, 10f, 700, right = true))
            // Linked accounts: per-member Paid / Share; no Balance — the account settles as one.
            if (bal.memberIds.size > 1) {
                bal.memberIds.sortedBy { memberNameById[it] ?: "" }.forEach { memberId ->
                    y += 16f
                    val mPaid = expenses.filter { it.paidById == memberId }.sumOf { it.amount }
                    c.drawText("· ${memberNameById[memberId] ?: "?"}", M + 10f, y, txt(INK2, 8.5f))
                    c.drawText(money(mPaid, currencySymbol), colPaid, y, txt(INK2, 8.5f, right = true))
                    c.drawText(money(memberShares[memberId] ?: 0.0, currencySymbol), colShare, y, txt(INK2, 8.5f, right = true))
                }
            }
            y += 10f; line(c, y, 0.75f, LINE); y += 16f
        }
        y += 8f

        // ── Payments to settle ──
        if (debts.isNotEmpty() || settlements.isNotEmpty()) {
            sectionTitle(c, y, "Payments to settle"); y += 12f
            // Linked accounts read as plural: "Rahul & Neha owe Priya".
            val pluralIds = balances.filter { it.memberIds.size > 1 }.map { it.memberId }.toSet()
            for (debt in debts) {
                c.drawRoundRect(RectF(M, y, PW - M, y + 26f), 6f, 6f, fill(OWE_BG))
                val by = y + 17f
                var rx = drawRun(c, debt.fromName, M + 10f, by, txt(INK, 10f, 700))
                rx = drawRun(c, if (debt.fromId in pluralIds) " owe " else " owes ", rx, by, txt(INK2, 10f))
                drawRun(c, debt.toName, rx, by, txt(INK, 10f, 700))
                c.drawText(money(debt.amount, currencySymbol), PW - M - 10f, by, txt(OWE, 10f, 700, right = true))
                y += 31f
            }
            for (s in settlements) {
                c.drawRoundRect(RectF(M, y, PW - M, y + 26f), 6f, 6f, fill(OWED_BG))
                val by = y + 17f
                var rx = drawRun(c, s.fromName, M + 10f, by, txt(INK, 10f, 700))
                rx = drawRun(c, " paid ", rx, by, txt(INK2, 10f))
                rx = drawRun(c, s.toName, rx, by, txt(INK, 10f, 700))
                drawRun(c, " (Settled ${dayFmt.format(Date(s.date))})", rx, by, txt(OWED, 10f))
                c.drawText(money(s.amount, currencySymbol), PW - M - 10f, by, txt(OWED, 10f, 700, right = true))
                y += 31f
            }
            y += 14f
        }
        return y
    }

    private fun categoryTotals(expenses: List<Expense>) = expenses.groupBy { it.category }
        .mapValues { (_, list) -> list.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }

    /** Height of the category section (0 when there are no expenses). */
    private fun categorySectionHeight(expenses: List<Expense>): Float {
        val n = categoryTotals(expenses).size
        return if (n == 0) 0f else 30f + maxOf(n * 24f, 140f)
    }

    /** Spending by category: legend on the left (swatch, name, amount, %), donut with the exact total on the right. */
    private fun drawCategorySection(c: Canvas, top: Float, expenses: List<Expense>, currencySymbol: String) {
        val catTotals = categoryTotals(expenses)
        if (catTotals.isEmpty()) return
        var y = top
        sectionTitle(c, y, "Spending by category"); y += 27f
        val grandTotal = expenses.sumOf { it.amount }

        // Donut: 64 pt outer radius, 22 pt ring, white gaps between slices.
        val outer = 64f
        val ring = 22f
        val r = outer - ring / 2f
        val cx = PW - M - outer
        val cy = top + 18f + outer
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ring }
        var start = -90f
        val gap = if (catTotals.size > 1) 1.6f else 0f
        for ((cat, amt) in catTotals) {
            val sweep = if (grandTotal > 0) (amt / grandTotal * 360.0).toFloat() else 0f
            arcPaint.color = categoryColorInt(cat)
            c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), start, (sweep - gap).coerceAtLeast(0.4f), false, arcPaint)
            start += sweep
        }
        c.drawText(fit(money(grandTotal, currencySymbol), txt(INK, 11f, 700), (outer - ring) * 2f - 6f), cx, cy + 2f, txt(INK, 11f, 700, center = true))
        c.drawText("Total", cx, cy + 14f, txt(INK2, 8f, center = true))

        val amtX = M + 311f
        val pctX = M + 348f
        for ((cat, amt) in catTotals) {
            c.drawRoundRect(RectF(M, y - 8.5f, M + 9f, y + 0.5f), 2.5f, 2.5f, fill(categoryColorInt(cat)))
            c.drawText(cat.displayName(), M + 17f, y, txt(INK, 10f))
            c.drawText(money(amt, currencySymbol), amtX, y, txt(INK, 10f, right = true))
            c.drawText(formatShare(amt, grandTotal), pctX, y, txt(INK2, 10f, right = true))
            y += 24f
        }
    }

    // ── Pages 2+: expenses ────────────────────────────────────────────────────────────────────

    private val colDate get() = M
    private val colExp get() = M + 56f
    private val colSplit get() = M + 291f
    private val colAmt get() = PW - M

    /** Split column text: "Equal · 5 people · ₹900.00 each", "Itemised · 7 lines", percentages or amounts. */
    private fun splitSummary(
        expense: Expense,
        splits: List<ExpenseSplit>,
        items: List<ExpenseItem>,
        memberMap: Map<String, Member>,
        currencySymbol: String
    ): String {
        if (items.isNotEmpty() || expense.isItemised) return "Itemised · ${items.size} ${if (items.size == 1) "line" else "lines"}"
        val n = splits.size
        val people = "$n ${if (n == 1) "person" else "people"}"
        fun name(id: String) = memberMap[id]?.name ?: "?"
        return when (expense.splitType) {
            SplitType.EQUAL -> if (n > 0) "Equal · $people · ${money(expense.amount / n, currencySymbol)} each" else "Equal"
            SplitType.PERCENTAGE -> "Percent · " + splits.sortedBy { name(it.memberId) }.joinToString(" · ") {
                "${name(it.memberId)} ${formatPercent(if (expense.amount > 0.01) it.amount / expense.amount * 100 else 0.0)}"
            }
            SplitType.AMOUNT -> "Custom · " + splits.sortedBy { name(it.memberId) }.joinToString(" · ") {
                "${name(it.memberId)} ${money(it.amount, currencySymbol)}"
            }
        }
    }

    /** One expense: its main rows, plus the bill-items table when itemised. Measured before drawing. */
    private inner class ExpenseBlock(
        val expense: Expense,
        val payer: String,
        val splitLines: List<String>,
        val items: List<Triple<String, List<String>, String>>,   // name (+∝), wrapped "assigned to", amount
    ) {
        val mainH = 22f + maxOf(15f, (splitLines.size - 1) * 13f + 15f) + 12f
        val itemsH = if (items.isEmpty()) 0f else 10f + 24f + items.sumOf { (it.second.size * 13f + 8f).toDouble() }.toFloat() + 30f + 8f
        val height = mainH + itemsH + 6f
    }

    private fun drawExpensePages(
        doc: PdfDocument,
        firstPage: Int,
        group: Group,
        expenses: List<Expense>,
        splitsMap: Map<String, List<ExpenseSplit>>,
        memberMap: Map<String, Member>,
        itemsMap: Map<String, List<ExpenseItem>>,
        sharesByItem: Map<String, List<ExpenseItemShare>>,
        currencySymbol: String
    ) {
        if (expenses.isEmpty()) return
        val sorted = expenses.sortedByDescending { it.date }
        val splitPaint = txt(INK2, 9.5f)
        val assignPaint = txt(INK, 9f)
        val subTableX = colExp
        val assignX = subTableX + 159f
        val assignW = colAmt - 10f - 70f - assignX

        val blocks = sorted.map { e ->
            val items = itemsMap[e.id].orEmpty()
            val itemRows = items.map { item ->
                val who = itemShareLabel(item.splitMode, sharesByItem[item.id].orEmpty(), memberMap.size) { id -> memberMap[id]?.name }
                val proportional = item.isAdjustment && item.splitMode == ItemSplitMode.PERCENTAGE.name
                Triple(item.name + if (proportional) " ∝" else "", wrap(who, assignPaint, assignW), money(item.amount, currencySymbol))
            }
            ExpenseBlock(
                expense = e,
                payer = memberMap[e.paidById]?.name ?: "—",
                splitLines = wrap(splitSummary(e, splitsMap[e.id].orEmpty(), items, memberMap, currencySymbol), splitPaint, colAmt - 80f - colSplit),
                items = itemRows,
            )
        }

        var pageNum = firstPage
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
        var c = page.canvas

        fun columnHeader(y: Float): Float {
            c.drawText("Date", colDate, y, txt(INK2, 9.5f, 600))
            c.drawText("Expense", colExp, y, txt(INK2, 9.5f, 600))
            c.drawText("Split", colSplit, y, txt(INK2, 9.5f, 600))
            c.drawText("Amount", colAmt, y, txt(INK2, 9.5f, 600, right = true))
            line(c, y + 9f, 1f, INK)
            return y + 9f
        }

        // First expenses page: "Expenses" title with count · total.
        pageHeader(c, group)
        c.drawText("Expenses", M, 77f, txt(INK, 17f, 800))
        c.drawText("${sorted.size} ${if (sorted.size == 1) "expense" else "expenses"} · ${money(sorted.sumOf { it.amount }, currencySymbol)}",
            PW - M, 77f, txt(INK2, 9.5f, right = true))
        var y = columnHeader(109f)

        for (b in blocks) {
            if (y + b.height > BOTTOM) {
                pageFooter(c, pageNum)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
                c = page.canvas
                pageHeader(c, group)
                y = columnHeader(72f)
            }
            val e = b.expense
            val base = y + 22f
            c.drawText(dayFmt.format(Date(e.date)), colDate, base, txt(INK2, 9.5f))
            val namePaint = txt(INK, 9.5f, 600)
            c.drawText(fit(e.description, namePaint, colSplit - colExp - 12f), colExp, base, namePaint)
            val subPaint = txt(INK2, 9.5f)
            c.drawText(fit("Paid by ${b.payer} · ${e.category.displayName()}", subPaint, colSplit - colExp - 12f), colExp, base + 15f, subPaint)
            b.splitLines.forEachIndexed { i, l -> c.drawText(l, colSplit, base + i * 13f, splitPaint) }
            c.drawText(money(e.amount, currencySymbol), colAmt, base, txt(INK, 9.5f, 700, right = true))
            y += b.mainH

            if (b.items.isNotEmpty()) {
                val top = y
                c.drawRoundRect(RectF(subTableX, top, colAmt, top + b.itemsH - 8f), 8f, 8f, fill(TILE))
                var iy = top + 17f
                c.drawText("Bill items", subTableX + 10f, iy, txt(INK2, 8f, 600))
                c.drawText("Assigned to", assignX, iy, txt(INK2, 8f, 600))
                c.drawText("Amount", colAmt - 10f, iy, txt(INK2, 8f, 600, right = true))
                iy += 6f
                c.drawLine(subTableX + 10f, iy, colAmt - 10f, iy, stroke(LINE, 0.75f))
                iy += 15f
                for ((name, who, amount) in b.items) {
                    c.drawText(fit(name, txt(INK, 9f), assignX - subTableX - 20f), subTableX + 10f, iy, txt(INK, 9f))
                    who.forEachIndexed { i, l -> c.drawText(l, assignX, iy + i * 13f, txt(INK2, 9f)) }
                    c.drawText(amount, colAmt - 10f, iy, txt(INK, 9f, right = true))
                    iy += who.size * 13f + 8f
                }
                c.drawLine(subTableX + 10f, iy - 6f, colAmt - 10f, iy - 6f, stroke(LINE, 0.75f))
                iy += 9f
                c.drawText("Total from items", subTableX + 10f, iy, txt(INK, 9f, 700))
                c.drawText(money(b.expense.amount, currencySymbol), colAmt - 10f, iy, txt(INK, 9f, 700, right = true))
                y += b.itemsH
            }
            y += 6f
            line(c, y, 0.75f, LINE)
        }

        // Total
        if (y + 40f > BOTTOM) {
            pageFooter(c, pageNum)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
            c = page.canvas
            pageHeader(c, group)
            y = 72f
        }
        y += 10f; line(c, y, 1f, INK); y += 20f
        c.drawText("Total", colExp, y, txt(INK, 11f, 800))
        c.drawText(money(sorted.sumOf { it.amount }, currencySymbol), colAmt, y, txt(INK, 11f, 800, right = true))

        pageFooter(c, pageNum)
        doc.finishPage(page)
    }

    // ── Page furniture ───────────────────────────────────────────────────────────────────────

    /** Continuation pages: "🏖️ Goa Trip · Expense Report" with the timestamp, over a hairline. */
    private fun pageHeader(c: Canvas, group: Group) {
        var x = drawRun(c, "${group.emoji} ", M, 25f, txt(INK, 11f, 700))
        x = drawRun(c, fit(group.name, txt(INK, 11f, 700), CW - 220f), x, 25f, txt(INK, 11f, 700))
        drawRun(c, " · Expense Report", x, 25f, txt(INK2, 11f))
        c.drawText(stamp, PW - M, 25f, txt(INK2, 9f, right = true))
        c.drawLine(0f, 41f, PW, 41f, stroke(LINE, 0.75f))
    }

    private fun pageFooter(c: Canvas, page: Int) {
        c.drawLine(0f, PH - 33f, PW, PH - 33f, stroke(LINE, 0.75f))
        c.drawText("FairShare · Expense Report · Page $page", PW / 2f, PH - 16f, txt(INK2, 8f, center = true))
    }

    private fun sectionTitle(c: Canvas, y: Float, title: String) = c.drawText(title, M, y, txt(INK, 11f, 700))

    // ── Drawing helpers ──────────────────────────────────────────────────────────────────────

    /** Draws [text] at x and returns the x just after it. */
    private fun drawRun(c: Canvas, text: String, x: Float, y: Float, paint: Paint): Float {
        c.drawText(text, x, y, paint)
        return x + paint.measureText(text)
    }

    /** [text] shortened with "…" to fit [maxWidth] in [paint]. */
    private fun fit(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end).trimEnd() + "…"
    }

    /** [text] word-wrapped to lines no wider than [maxWidth]. */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val candidate = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) current = candidate
            else { lines += current; current = w }
        }
        if (current.isNotEmpty()) lines += current
        return lines.map { fit(it, paint, maxWidth) }.ifEmpty { listOf("") }
    }

    private fun line(c: Canvas, y: Float, width: Float, color: Int) = c.drawLine(M, y, PW - M, y, stroke(color, width))

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = width }

    private fun txt(
        color: Int = INK,
        size: Float = 9f,
        weight: Int = 400,
        right: Boolean = false,
        center: Boolean = false
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = size
        typeface = archivoFor(weight)
        fontFeatureSettings = "tnum"
        textAlign = when {
            right -> Paint.Align.RIGHT
            center -> Paint.Align.CENTER
            else -> Paint.Align.LEFT
        }
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** Category colour as an Android int — the app's palette ([color]), so chart and PDF never drift. */
    private fun categoryColorInt(cat: Category): Int = cat.color().toArgb()
}
