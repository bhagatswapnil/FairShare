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
 * same whole-percent rounding as the app). Balances and payments continue on further pages (with
 * the continuation header) when there are too many rows; category opens the expenses page when it
 * doesn't fit.
 *
 * Page 2+: Expenses — Date · Expense ("Paid by X · Category") · Split type · Amount, newest
 * first. The Split column has a headline ("Equal · ₹X each", "Percent", "Custom amounts",
 * "Itemised · n items") over one rounded chip per member ("four ₹2,498.53" / "four 40%" / name
 * only for Equal). Itemised expenses then get the Bill items tile (item · assigned to · amount,
 * ∝ for proportional lines, "Total from items"). A final Total row closes the table.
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

        // The summary can run onto more pages (many members / payments); it ends on [summary.page].
        val summary = drawSummaryPages(doc, group, members, expenses, balances, debts, settlements, memberShareMap, currencySymbol)
        val catH = categorySectionHeight(expenses)
        val categoryHere = catH == 0f || summary.y + catH <= BOTTOM
        var y = summary.y
        if (categoryHere) { drawCategorySection(summary.page.canvas, y, expenses, currencySymbol); y += catH + 14f }

        // The expenses continue on the same page when the title, header and a first row fit;
        // otherwise (and with category opening the page when it didn't fit above) on a new one.
        if (expenses.isNotEmpty() && categoryHere && y + 160f <= BOTTOM) {
            drawExpensePages(doc, summary.pageNum, group, expenses, splitsMap, memberMap, itemsMap, sharesByItem, currencySymbol,
                openPage = summary.page, openY = y - 77f + 24f)
        } else {
            pageFooter(summary.page.canvas, summary.pageNum)
            doc.finishPage(summary.page)
            drawExpensePages(doc, summary.pageNum + 1, group, expenses, splitsMap, memberMap, itemsMap, sharesByItem, currencySymbol,
                categoryFirst = !categoryHere)
        }

        val fileName = "FairShare_${group.name.replace(Regex("[^A-Za-z0-9]"), "_")}.pdf"
        val file = File(context.cacheDir, fileName)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    private fun money(amount: Double, symbol: String, signed: Boolean = false) = formatMoney(amount, symbol, signed)

    // ── Page 1: summary ──────────────────────────────────────────────────────────────────────

    /** Where the summary ended: the still-open page, its number, and the next free y. */
    private class SummaryEnd(val page: PdfDocument.Page, val pageNum: Int, val y: Float)

    private fun drawSummaryPages(
        doc: PdfDocument,
        group: Group,
        members: List<Member>,
        expenses: List<Expense>,
        balances: List<MemberBalance>,
        debts: List<DebtTransaction>,
        settlements: List<Settlement>,
        memberShares: Map<String, Double>,
        currencySymbol: String
    ): SummaryEnd {
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
        var c = page.canvas
        /** Starts a continuation page when [h] more points won't fit above the footer; returns the y to draw at. */
        fun room(y: Float, h: Float): Float {
            if (y + h <= BOTTOM) return y
            pageFooter(c, pageNum)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
            c = page.canvas
            pageHeader(c, group)
            return 80f
        }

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
        val colPaid = M + 285f
        val colShare = M + 404f
        val colBal = PW - M
        fun balanceHeader(top: Float): Float {
            var hy = top
            c.drawText("Member", M, hy, txt(INK2, 9.5f, 600))
            c.drawText("Paid", colPaid, hy, txt(INK2, 9.5f, 600, right = true))
            c.drawText("Share", colShare, hy, txt(INK2, 9.5f, 600, right = true))
            c.drawText("Balance", colBal, hy, txt(INK2, 9.5f, 600, right = true))
            hy += 10f; line(c, hy, 1f, INK); return hy + 18f
        }
        y = room(y, 27f + 28f + 26f)
        sectionTitle(c, y, "Member balances"); y += 27f
        y = balanceHeader(y)

        val memberNameById = members.associate { it.id to it.name }
        for (bal in balances) {
            val rowH = 26f + if (bal.memberIds.size > 1) bal.memberIds.size * 16f else 0f
            if (y - 12f + rowH > BOTTOM) { y = room(y, BOTTOM); y = balanceHeader(y) }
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
            y = room(y, 12f + 26f)
            sectionTitle(c, y, "Payments to settle"); y += 12f
            // Linked accounts read as plural: "Rahul & Neha owe Priya".
            val pluralIds = balances.filter { it.memberIds.size > 1 }.map { it.memberId }.toSet()
            for (debt in debts) {
                y = room(y, 26f)
                c.drawRoundRect(RectF(M, y, PW - M, y + 26f), 6f, 6f, fill(OWE_BG))
                val by = y + 17f
                var rx = drawRun(c, debt.fromName, M + 10f, by, txt(INK, 10f, 700))
                rx = drawRun(c, if (debt.fromId in pluralIds) " owe " else " owes ", rx, by, txt(INK2, 10f))
                drawRun(c, debt.toName, rx, by, txt(INK, 10f, 700))
                c.drawText(money(debt.amount, currencySymbol), PW - M - 10f, by, txt(OWE, 10f, 700, right = true))
                y += 31f
            }
            for (s in settlements) {
                y = room(y, 26f)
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
        return SummaryEnd(page, pageNum, y)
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
    private val colSplit get() = M + 236f
    private val colAmt get() = PW - M

    /** Split column headline: "Equal · ₹1,250.00 each", "Percent", "Custom amounts", "Itemised · 15 items". */
    private fun splitHeadline(expense: Expense, items: List<ExpenseItem>, people: Int, currencySymbol: String): String = when {
        items.isNotEmpty() || expense.isItemised -> "Itemised · ${items.size} ${if (items.size == 1) "item" else "items"}"
        expense.splitType == SplitType.EQUAL ->
            if (people > 0) "Equal · ${money(expense.amount / people, currencySymbol)} each" else "Equal"
        expense.splitType == SplitType.PERCENTAGE -> "Percent"
        else -> "Custom amounts"
    }

    /** A member's chip in the Split column: name (ink2) + figure (ink, semibold); figure may be blank. */
    private class ShareChip(val name: String, val figure: String)

    private val chipH = 14f
    private val chipGap = 4f
    private val chipPad = 5f
    private fun chipNamePaint() = txt(INK2, 7.5f)
    private fun chipFigPaint() = txt(INK, 7.5f, 600)
    private fun chipWidth(ch: ShareChip): Float =
        chipPad * 2 + chipNamePaint().measureText(ch.name) +
            if (ch.figure.isEmpty()) 0f else 3f + chipFigPaint().measureText(ch.figure)

    /** Lays chips out left to right, wrapping at [maxW]; returns each chip's (x offset, row). */
    private fun layoutChips(chips: List<ShareChip>, maxW: Float): List<Pair<Float, Int>> {
        var x = 0f; var row = 0
        return chips.map { ch ->
            val w = minOf(chipWidth(ch), maxW)
            if (x > 0f && x + w > maxW) { x = 0f; row++ }
            (x to row).also { x += w + chipGap }
        }
    }

    /**
     * One expense in the redesign layout: date, name with "Paid by X · Category" under it, the
     * Split column (headline + one chip per member: "four ₹2,498.53"; names only for Equal, whose
     * headline already says "₹X each"; "four 40%" for Percent), amount; itemised expenses then get
     * the Bill items tile. Returns the height; draws only when [c] is non-null, so the same code
     * measures and draws.
     */
    private fun expenseBlock(
        c: Canvas?,
        top: Float,
        e: Expense,
        payer: String,
        splits: List<ExpenseSplit>,
        items: List<ExpenseItem>,
        sharesByItem: Map<String, List<ExpenseItemShare>>,
        memberMap: Map<String, Member>,
        currencySymbol: String,
    ): Float {
        val base = top + 22f
        val textW = colSplit - colExp - 12f
        val splitW = colAmt - 74f - colSplit

        // Each member's share (summed splits), alphabetical.
        val rows = splits.groupBy { it.memberId }
            .map { (id, r) -> (memberMap[id]?.name ?: "—") to r.sumOf { it.amount } }
            .filter { kotlin.math.abs(it.second) >= 0.005 }
            .sortedBy { it.first.lowercase() }
        val itemised = items.isNotEmpty() || e.isItemised
        val chips = rows.map { (name, amt) ->
            ShareChip(name, when {
                itemised -> money(amt, currencySymbol)
                e.splitType == SplitType.EQUAL -> ""
                e.splitType == SplitType.PERCENTAGE -> formatPercent(Math.round((if (e.amount > 0.01) amt / e.amount * 100 else 0.0) * 10) / 10.0)
                else -> money(amt, currencySymbol)
            })
        }
        val placed = layoutChips(chips, splitW)
        val chipRows = (placed.maxOfOrNull { it.second } ?: -1) + 1
        val chipsTop = base + 7f

        // Long names wrap to a second line (then "…") rather than being cut short.
        val namePaint = txt(INK, 9.5f, 600)
        val nameLines = wrap(e.description, namePaint, textW).let { l ->
            if (l.size <= 2) l else listOf(l[0], fit(l.drop(1).joinToString(" "), namePaint, textW))
        }
        val subY = base + 15f + (nameLines.size - 1) * 13f
        if (c != null) {
            c.drawText(dayFmt.format(Date(e.date)), colDate, base, txt(INK2, 9.5f))
            nameLines.forEachIndexed { i, l -> c.drawText(l, colExp, base + i * 13f, namePaint) }
            val subPaint = txt(INK2, 9.5f)
            c.drawText(fit("Paid by $payer · ${e.category.displayName()}", subPaint, textW), colExp, subY, subPaint)
            c.drawText(fit(splitHeadline(e, items, rows.size, currencySymbol), txt(INK2, 9.5f), splitW), colSplit, base, txt(INK2, 9.5f))
            c.drawText(money(e.amount, currencySymbol), colAmt, base, txt(INK, 9.5f, 700, right = true))
            chips.forEachIndexed { i, ch ->
                val (dx, row) = placed[i]
                val x = colSplit + dx
                val y0 = chipsTop + row * (chipH + chipGap)
                val w = minOf(chipWidth(ch), splitW)
                c.drawRoundRect(RectF(x, y0, x + w, y0 + chipH), chipH / 2, chipH / 2, fill(TILE))
                val ty = y0 + 10f
                val np = chipNamePaint()
                val figW = if (ch.figure.isEmpty()) 0f else 3f + chipFigPaint().measureText(ch.figure)
                val nx = drawRun(c, fit(ch.name, np, w - chipPad * 2 - figW), x + chipPad, ty, np)
                if (ch.figure.isNotEmpty()) c.drawText(ch.figure, nx + 3f, ty, chipFigPaint())
            }
        }
        // Main row ends below the "Paid by" line or the last chip row, whichever is lower.
        val chipsBottom = if (chipRows == 0) base else chipsTop + chipRows * (chipH + chipGap) - chipGap
        var y = maxOf(subY, chipsBottom) + 14f

        // Bill items (redesign table): a tile with item · assigned to (wrapped, ∝ for proportional
        // lines) · amount, ending in "Total from items".
        if (items.isNotEmpty()) {
            val x0 = colExp
            val assignX = x0 + 159f
            val assignW = colAmt - 10f - 70f - assignX
            val assignPaint = txt(INK2, 9f)
            val rowsData = items.map { item ->
                val who = itemShareLabel(item.splitMode, sharesByItem[item.id].orEmpty(), memberMap.size) { id -> memberMap[id]?.name }
                val proportional = item.isAdjustment && item.splitMode == ItemSplitMode.PERCENTAGE.name
                Triple(item.name + if (proportional) " ∝" else "", wrap(who, assignPaint, assignW), item.amount)
            }
            val tileTop = y - 4f
            val tileH = 24f + rowsData.sumOf { (it.second.size * 13f + 8f).toDouble() }.toFloat() + 30f
            if (c != null) {
                c.drawRoundRect(RectF(x0, tileTop, colAmt, tileTop + tileH), 8f, 8f, fill(TILE))
                var iy = tileTop + 17f
                c.drawText("Bill items", x0 + 10f, iy, txt(INK2, 8f, 600))
                c.drawText("Assigned to", assignX, iy, txt(INK2, 8f, 600))
                c.drawText("Amount", colAmt - 10f, iy, txt(INK2, 8f, 600, right = true))
                iy += 6f
                c.drawLine(x0 + 10f, iy, colAmt - 10f, iy, stroke(LINE, 0.75f))
                iy += 15f
                for ((name, who, amount) in rowsData) {
                    c.drawText(fit(name, txt(INK, 9f), assignX - x0 - 20f), x0 + 10f, iy, txt(INK, 9f))
                    who.forEachIndexed { i, l -> c.drawText(l, assignX, iy + i * 13f, assignPaint) }
                    c.drawText(money(amount, currencySymbol), colAmt - 10f, iy, txt(INK, 9f, right = true))
                    iy += who.size * 13f + 8f
                }
                c.drawLine(x0 + 10f, iy - 6f, colAmt - 10f, iy - 6f, stroke(LINE, 0.75f))
                iy += 9f
                c.drawText("Total from items", x0 + 10f, iy, txt(INK, 9f, 700))
                c.drawText(money(e.amount, currencySymbol), colAmt - 10f, iy, txt(INK, 9f, 700, right = true))
            }
            y = tileTop + tileH + 14f
        }
        return y - 6f - top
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
        currencySymbol: String,
        categoryFirst: Boolean = false,
        openPage: PdfDocument.Page? = null,
        openY: Float = 0f,
    ) {
        if (expenses.isEmpty()) {
            openPage?.let { pageFooter(it.canvas, firstPage); doc.finishPage(it) }
            return
        }
        val sorted = expenses.sortedByDescending { it.date }

        var pageNum = firstPage
        var page = openPage ?: doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
        var c = page.canvas

        fun columnHeader(y: Float): Float {
            c.drawText("Date", colDate, y, txt(INK2, 9.5f, 600))
            c.drawText("Expense", colExp, y, txt(INK2, 9.5f, 600))
            c.drawText("Split", colSplit, y, txt(INK2, 9.5f, 600))
            c.drawText("Amount", colAmt, y, txt(INK2, 9.5f, 600, right = true))
            line(c, y + 9f, 1f, INK)
            return y + 9f
        }

        // First expenses page: (spending by category, when it didn't fit on page 1) then the
        // "Expenses" title with count · total.
        // [openPage]: continuing the summary page, which already has its header; [openY] shifts
        // the title down to where the summary ended.
        if (openPage == null) pageHeader(c, group)
        var shift = if (openPage != null) openY else 0f
        if (categoryFirst) {
            drawCategorySection(c, 80f, expenses, currencySymbol)
            shift = categorySectionHeight(expenses) + 14f
        }
        c.drawText("Expenses", M, 77f + shift, txt(INK, 17f, 800))
        c.drawText("${sorted.size} ${if (sorted.size == 1) "expense" else "expenses"} · ${money(sorted.sumOf { it.amount }, currencySymbol)}",
            PW - M, 77f + shift, txt(INK2, 9.5f, right = true))
        var y = columnHeader(109f + shift)

        for (e in sorted) {
            val payer = memberMap[e.paidById]?.name ?: "—"
            val splits = splitsMap[e.id].orEmpty()
            val items = itemsMap[e.id].orEmpty()
            val h = expenseBlock(null, 0f, e, payer, splits, items, sharesByItem, memberMap, currencySymbol)
            if (y + h + 8f > BOTTOM) {
                pageFooter(c, pageNum)
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
                c = page.canvas
                pageHeader(c, group)
                y = columnHeader(72f)
            }
            y += expenseBlock(c, y, e, payer, splits, items, sharesByItem, memberMap, currencySymbol) + 8f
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
