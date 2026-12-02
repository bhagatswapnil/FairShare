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
import com.splitexpense.data.model.DebtTransaction
import com.splitexpense.data.model.MemberBalance
import com.splitexpense.data.model.formatMoney
import com.splitexpense.data.model.formatPercent
import com.splitexpense.data.model.toWeightInput
import com.splitexpense.ui.theme.categoryTileColors
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A4 expense report in the app's light palette: page 1 is the summary (KPIs, member balances,
 * payments to settle, spending by category), pages 2+ the chronological expense ledger with every
 * split and bill item. Uses the bundled fonts (Plus Jakarta Sans titles, Instrument Sans text,
 * Spline Sans Mono figures) and the app's locale-independent money format.
 */
class PdfExporter(private val context: Context) {

    // ── Page geometry ────────────────────────────────────────────────────────
    private val PW = 595f       // A4 width  (pt)
    private val PH = 842f       // A4 height (pt)
    private val M  = 40f        // margin
    private val CW = PW - 2 * M // content width

    // ── Palette (the app's light theme) ──────────────────────────────────────
    private val INK       = Color.parseColor("#18181B")
    private val INK_MID   = Color.parseColor("#52525B")
    private val INK_LIGHT = Color.parseColor("#71717A")
    private val RULE      = Color.parseColor("#E4E4E7")
    private val ROW_ALT   = Color.parseColor("#F4F4F5")
    private val CHIP_BG   = Color.parseColor("#EEEEF0")
    private val EMERALD   = Color.parseColor("#00633F")
    private val EMERALD_SOFT = Color.parseColor("#C6FFDB")
    private val GREEN     = Color.parseColor("#00633F")
    private val GREEN_BG  = Color.parseColor("#D1F7E5")
    private val RED       = Color.parseColor("#BA1A1A")
    private val RED_BG    = Color.parseColor("#FDE8E8")
    private val AMBER     = Color.parseColor("#92400E")
    private val AMBER_BG  = Color.parseColor("#FEF3C7")
    private val WHITE     = Color.WHITE

    private val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val tsFmt   = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())

    // Bundled variable fonts; weight is applied per Paint with a 'wght' variation.
    private val jakarta: Typeface by lazy { font(R.font.plus_jakarta_sans, Typeface.DEFAULT_BOLD) }
    private val instrument: Typeface by lazy { font(R.font.instrument_sans, Typeface.DEFAULT) }
    private val mono: Typeface by lazy { font(R.font.spline_sans_mono, Typeface.MONOSPACE) }

    private fun font(res: Int, fallback: Typeface): Typeface =
        runCatching { ResourcesCompat.getFont(context, res) }.getOrNull() ?: fallback

    private enum class Face { TITLE, TEXT, MONO }

    // ── Public API ───────────────────────────────────────────────────────────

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
        val memberMap    = members.associateBy { it.id }
        val splitsMap    = splits.groupBy { it.expenseId }
        val itemsMap     = expenseItems.groupBy { it.expenseId }
        val sharesByItem = itemShares.groupBy { it.itemId }
        // Each member's raw expense share (sum of their split amounts) — the Share column reflects
        // expense obligations, not the settlement-adjusted net balance.
        val memberShareMap = splits.groupBy { it.memberId }.mapValues { (_, s) -> s.sumOf { it.amount } }

        val p1 = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), 1).create())
        val y = drawSummaryPage(p1.canvas, group, members, expenses, balances, debts, settlements, memberShareMap, currencySymbol)
        var nextPage = 2
        if (categorySectionHeight(expenses) == 0f || y + categorySectionHeight(expenses) <= PH - 40f) {
            drawCategorySection(p1.canvas, y, expenses, currencySymbol)
            pageFooter(p1.canvas, 1)
            doc.finishPage(p1)
        } else {
            // Not enough room under the balances: spending by category gets its own page.
            pageFooter(p1.canvas, 1)
            doc.finishPage(p1)
            val p2 = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), nextPage).create())
            drawBand(p2.canvas, "Spending by category", "Page $nextPage")
            drawCategorySection(p2.canvas, 86f, expenses, currencySymbol)
            pageFooter(p2.canvas, nextPage)
            doc.finishPage(p2)
            nextPage++
        }

        drawLedgerPages(doc, nextPage, expenses, splitsMap, memberMap, itemsMap, sharesByItem, currencySymbol)

        val fileName = "FairShare_${group.name.replace(Regex("[^A-Za-z0-9]"), "_")}.pdf"
        val file = File(context.cacheDir, fileName)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    private fun money(amount: Double, symbol: String, signed: Boolean = false) = formatMoney(amount, symbol, signed)

    // ── Page 1: summary ──────────────────────────────────────────────────────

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
        // Emerald header band
        c.drawRect(0f, 0f, PW, 64f, fill(EMERALD))
        c.drawText("FairShare", M, 30f, txt(WHITE, 16f, Face.TITLE, 700))
        c.drawText("Expense report", M, 47f, txt(EMERALD_SOFT, 9f))
        c.drawText("Generated ${tsFmt.format(Date())}", PW - M, 30f, txt(EMERALD_SOFT, 8f, right = true))
        c.drawText("Amounts in $currencySymbol", PW - M, 47f, txt(EMERALD_SOFT, 8f, right = true))

        var y = 102f
        c.drawText(fit("${group.emoji}  ${group.name}", txt(INK, 22f, Face.TITLE, 700), CW), M, y, txt(INK, 22f, Face.TITLE, 700))
        if (group.description.isNotBlank()) {
            y += 18f
            c.drawText(fit(group.description, txt(INK_MID, 10f), CW), M, y, txt(INK_MID, 10f))
        }
        if (expenses.isNotEmpty()) {
            y += 16f
            val earliest = dateFmt.format(Date(expenses.minOf { it.date }))
            val latest   = dateFmt.format(Date(expenses.maxOf { it.date }))
            c.drawText("$earliest – $latest", M, y, txt(INK_LIGHT, 8.5f, Face.MONO))
        }
        y += 18f

        // KPI strip
        val total = expenses.sumOf { it.amount }
        val kpis = listOf(
            "Total spent" to money(total, currencySymbol),
            "Expenses" to "${expenses.size}",
            "Members" to "${members.size}"
        )
        val kpiW = (CW - 2 * 8f) / 3f
        kpis.forEachIndexed { i, (label, value) ->
            val bx = M + i * (kpiW + 8f)
            c.drawRoundRect(RectF(bx, y, bx + kpiW, y + 48f), 10f, 10f, fill(ROW_ALT))
            c.drawText(fit(value, txt(INK, 15f, Face.MONO, 700), kpiW - 24f), bx + 12f, y + 24f, txt(INK, 15f, Face.MONO, 700))
            c.drawText(label, bx + 12f, y + 39f, txt(INK_MID, 8f, weight = 600))
        }
        y += 72f

        // ── Member balances ──
        sectionTitle(c, y, "Member balances"); y += 18f
        val colX = floatArrayOf(M + 8f, M + 260f, M + 380f, PW - M - 8f)
        c.drawText("Member",  colX[0], y, txt(INK_LIGHT, 7.5f, weight = 600))
        c.drawText("Paid",    colX[1], y, txt(INK_LIGHT, 7.5f, weight = 600, right = true))
        c.drawText("Share",   colX[2], y, txt(INK_LIGHT, 7.5f, weight = 600, right = true))
        c.drawText("Balance", colX[3], y, txt(INK_LIGHT, 7.5f, weight = 600, right = true))
        y += 5f; rule(c, y, 0.5f); y += 13f

        val SUB_ROW_H = 13f   // linked-account member sub-row
        val memberNameById = members.associate { it.id to it.name }
        for ((idx, bal) in balances.withIndex()) {
            // Linked accounts get one indented sub-row per member beneath the account row.
            val subRows = if (bal.memberIds.size > 1) bal.memberIds else emptyList()
            if (idx % 2 == 1) c.drawRect(M, y - 11f, PW - M, y + 6f + subRows.size * SUB_ROW_H, fill(ROW_ALT))
            // A linked-account row covers several members — sum over all of them.
            val paid  = expenses.filter { it.paidById in bal.memberIds }.sumOf { it.amount }
            val share = bal.memberIds.sumOf { memberShares[it] ?: 0.0 }
            val (netTxt, netColor) = when {
                bal.netBalance > 0.01  -> money(bal.netBalance, currencySymbol, signed = true) to GREEN
                bal.netBalance < -0.01 -> money(bal.netBalance, currencySymbol) to RED
                else                   -> "Settled" to INK_LIGHT
            }
            c.drawText(fit(bal.memberName, txt(INK, 9f, weight = 600), colX[1] - colX[0] - 90f), colX[0], y, txt(INK, 9f, weight = 600))
            c.drawText(money(paid, currencySymbol), colX[1], y, txt(INK_MID, 8.5f, Face.MONO, right = true))
            c.drawText(money(share, currencySymbol), colX[2], y, txt(INK_MID, 8.5f, Face.MONO, right = true))
            c.drawText(netTxt, colX[3], y, txt(netColor, 8.5f, Face.MONO, 700, right = true))
            // Per-member Paid / Share; no Balance — the account settles as one.
            subRows.forEach { memberId ->
                y += SUB_ROW_H
                val mPaid  = expenses.filter { it.paidById == memberId }.sumOf { it.amount }
                val mShare = memberShares[memberId] ?: 0.0
                c.drawText("· ${memberNameById[memberId] ?: "?"}", colX[0] + 12f, y, txt(INK_LIGHT, 8f))
                c.drawText(money(mPaid, currencySymbol), colX[1], y, txt(INK_LIGHT, 7.5f, Face.MONO, right = true))
                c.drawText(money(mShare, currencySymbol), colX[2], y, txt(INK_LIGHT, 7.5f, Face.MONO, right = true))
            }
            y += 18f
        }
        y += 6f

        // ── Payments to settle ──
        if (debts.isNotEmpty() || settlements.isNotEmpty()) {
            sectionTitle(c, y, "Payments to settle"); y += 16f
            // Linked accounts read as plural: "Rahul & Neha owe Asha".
            val pluralIds = balances.filter { it.memberIds.size > 1 }.map { it.memberId }.toSet()
            for (debt in debts) {
                c.drawRoundRect(RectF(M, y - 12f, PW - M, y + 6f), 6f, 6f, fill(RED_BG))
                val verb = if (debt.fromId in pluralIds) "  owe  " else "  owes  "
                var x = M + 10f
                x = drawRun(c, debt.fromName, x, y, txt(RED, 9f, weight = 700))
                x = drawRun(c, verb, x, y, txt(INK_MID, 9f))
                drawRun(c, debt.toName, x, y, txt(INK, 9f, weight = 700))
                c.drawText(money(debt.amount, currencySymbol), PW - M - 10f, y, txt(RED, 9f, Face.MONO, 700, right = true))
                y += 21f
            }
            for (s in settlements) {
                c.drawRoundRect(RectF(M, y - 12f, PW - M, y + 6f), 6f, 6f, fill(GREEN_BG))
                var x = M + 10f
                x = drawRun(c, s.fromName, x, y, txt(INK, 9f, weight = 700))
                x = drawRun(c, "  paid  ", x, y, txt(INK_MID, 9f))
                x = drawRun(c, s.toName, x, y, txt(INK, 9f, weight = 700))
                drawRun(c, "  ·  Settled ${dateFmt.format(Date(s.date))}", x, y, txt(GREEN, 8f, weight = 600))
                c.drawText(money(s.amount, currencySymbol), PW - M - 10f, y, txt(GREEN, 9f, Face.MONO, 600, right = true))
                y += 21f
            }
            y += 8f
        }

        return y
    }


    private fun categoryTotals(expenses: List<Expense>) = expenses.groupBy { it.category }
        .mapValues { (_, list) -> list.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }

    /** Height of the category section (0 when there are no expenses). */
    private fun categorySectionHeight(expenses: List<Expense>): Float {
        val n = categoryTotals(expenses).size
        return if (n == 0) 0f else 18f + maxOf(n * 16f, 170f)
    }

    /** Spending by category: table on the left, donut with the exact total on the right. */
    private fun drawCategorySection(c: Canvas, top: Float, expenses: List<Expense>, currencySymbol: String) {
        val catTotals = categoryTotals(expenses)
        if (catTotals.isEmpty()) return
        var y = top
        sectionTitle(c, y, "Spending by category"); y += 18f
        val grandTotal = expenses.sumOf { it.amount }
        val pieR = 74f
        val pieCx = PW - M - pieR - 6f
        val pieCy = y + pieR - 6f
        var start = -90f
        for ((cat, amt) in catTotals) {
            val sweep = if (grandTotal > 0) (amt / grandTotal * 360.0).toFloat() else 0f
            c.drawArc(RectF(pieCx - pieR, pieCy - pieR, pieCx + pieR, pieCy + pieR), start, sweep, true, fill(categoryColorInt(cat)))
            start += sweep
        }
        c.drawCircle(pieCx, pieCy, pieR * 0.62f, fill(WHITE))
        c.drawText(fit(money(grandTotal, currencySymbol), txt(INK, 9f, Face.MONO, 700), pieR * 1.15f),
            pieCx, pieCy + 2f, txt(INK, 9f, Face.MONO, 700, center = true))
        c.drawText("Total spent", pieCx, pieCy + 14f, txt(INK_LIGHT, 7f, center = true))

        val nameX = M + 18f
        val amtX = M + 270f
        val pctX = M + 320f
        for ((i, entry) in catTotals.withIndex()) {
            val (cat, amt) = entry
            if (i % 2 == 1) c.drawRect(M, y - 10f, pctX + 4f, y + 5f, fill(ROW_ALT))
            c.drawRoundRect(RectF(M + 4f, y - 8f, M + 12f, y), 2f, 2f, fill(categoryColorInt(cat)))
            c.drawText(cat.displayName(), nameX, y, txt(INK, 8.5f))
            c.drawText(money(amt, currencySymbol), amtX, y, txt(INK_MID, 8f, Face.MONO, right = true))
            val pct = if (grandTotal > 0.0) Math.round(amt / grandTotal * 100).toDouble() else 0.0
            c.drawText(formatPercent(pct), pctX, y, txt(INK_LIGHT, 8f, Face.MONO, right = true))
            y += 16f
        }
    }

    /** Emerald band at the top of continuation pages. */
    private fun drawBand(c: Canvas, title: String, right: String) {
        c.drawRect(0f, 0f, PW, 48f, fill(EMERALD))
        c.drawText(title, M, 30f, txt(WHITE, 13f, Face.TITLE, 700))
        c.drawText(right, PW - M, 30f, txt(EMERALD_SOFT, 8f, right = true))
    }

    // ── Ledger pages ─────────────────────────────────────────────────────────

    private fun drawLedgerPages(
        doc: PdfDocument,
        firstPage: Int,
        expenses: List<Expense>,
        splitsMap: Map<String, List<ExpenseSplit>>,
        memberMap: Map<String, Member>,
        itemsMap: Map<String, List<ExpenseItem>>,
        sharesByItem: Map<String, List<ExpenseItemShare>>,
        currencySymbol: String
    ) {
        if (expenses.isEmpty()) return
        val sorted = expenses.sortedByDescending { it.date }

        val ROW_H    = 16f   // main expense row
        val SPLIT_H  = 12f   // each per-member split line
        val ITEM_LBL = 11f   // "BILL ITEMS" mini-header
        val ITEM_H   = 21f   // two lines per item: name + amount, then the assignment line
        val GAP_H    = 7f    // space between expenses
        val HDR_Y    = 74f   // column header baseline
        val START_Y  = 92f   // first data row
        val BOTTOM   = PH - 60f

        val colDate = M + 6f
        val colDesc = M + 72f
        val colPaid = M + 250f
        val colCat  = M + 360f
        val colAmt  = PW - M - 6f

        var pageNum = firstPage
        var curPage = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
        var c = curPage.canvas
        var y = START_Y
        var rowIdx = 0

        fun drawPageHeader() {
            drawBand(c, "Expense ledger", "${sorted.size} expenses  ·  Page $pageNum")
            c.drawText("Date",        colDate, HDR_Y, txt(INK_LIGHT, 7.5f, weight = 600))
            c.drawText("Description", colDesc, HDR_Y, txt(INK_LIGHT, 7.5f, weight = 600))
            c.drawText("Paid by",     colPaid, HDR_Y, txt(INK_LIGHT, 7.5f, weight = 600))
            c.drawText("Category",    colCat,  HDR_Y, txt(INK_LIGHT, 7.5f, weight = 600))
            c.drawText("Amount",      colAmt,  HDR_Y, txt(INK_LIGHT, 7.5f, weight = 600, right = true))
            rule(c, HDR_Y + 6f, 0.8f)
        }
        drawPageHeader()

        for (expense in sorted) {
            val expSplits = (splitsMap[expense.id] ?: emptyList()).sortedBy { memberMap[it.memberId]?.name ?: "" }
            val expItems = itemsMap[expense.id] ?: emptyList()
            val itemsBlockH = if (expItems.isNotEmpty()) ITEM_LBL + expItems.size * ITEM_H else 0f
            val blockH = ROW_H + expSplits.size * SPLIT_H + itemsBlockH

            if (y + blockH + GAP_H > BOTTOM) {
                pageFooter(c, pageNum)
                doc.finishPage(curPage)
                pageNum++
                curPage = doc.startPage(PdfDocument.PageInfo.Builder(PW.toInt(), PH.toInt(), pageNum).create())
                c = curPage.canvas
                y = START_Y
                rowIdx = 0
                drawPageHeader()
            }

            if (rowIdx % 2 == 1) c.drawRect(M, y - 12f, PW - M, y - 12f + blockH + 6f, fill(ROW_ALT))

            val descPaint = txt(INK, 9f, weight = 600)
            c.drawText(dateFmt.format(Date(expense.date)), colDate, y, txt(INK_MID, 7.5f, Face.MONO))
            c.drawText(fit(expense.description, descPaint, colPaid - colDesc - 10f), colDesc, y, descPaint)
            val payerPaint = txt(INK_MID, 8f)
            c.drawText(fit(memberMap[expense.paidById]?.name ?: "—", payerPaint, colCat - colPaid - 10f), colPaid, y, payerPaint)
            drawCategoryChip(c, colCat, y, expense.category)
            c.drawText(money(expense.amount, currencySymbol), colAmt, y, txt(INK, 9f, Face.MONO, 700, right = true))
            y += ROW_H

            // Per-member split lines
            for (split in expSplits) {
                val pct = if (expense.amount > 0.01) split.amount / expense.amount * 100.0 else 0.0
                val linePaint = txt(INK_MID, 7.5f)
                c.drawText(fit("· ${memberMap[split.memberId]?.name ?: "—"}", linePaint, 200f), colDesc + 10f, y, linePaint)
                c.drawText(formatPercent(Math.round(pct * 10) / 10.0), colCat, y, txt(INK_LIGHT, 7f, Face.MONO))
                c.drawText(money(split.amount, currencySymbol), colAmt, y, txt(INK_MID, 7.5f, Face.MONO, right = true))
                y += SPLIT_H
            }

            // Bill items: line 1 = name (+ tax/fee tag) and amount; line 2 = qty / price and who shares it.
            if (expItems.isNotEmpty()) {
                c.drawText("BILL ITEMS", colDesc + 10f, y, txt(INK_LIGHT, 6.5f, weight = 700))
                y += ITEM_LBL
                for (item in expItems) {
                    val shares = sharesByItem[item.id].orEmpty()
                    val namePaint = txt(INK, 8f)
                    var x = colDesc + 10f
                    x = drawRun(c, fit("▸ ${item.name}", namePaint, 300f), x, y, namePaint)
                    if (item.isAdjustment) {
                        val tag = "Tax / fee"
                        val tp = txt(AMBER, 6.5f, weight = 700)
                        val tw = tp.measureText(tag)
                        c.drawRoundRect(RectF(x + 6f, y - 7.5f, x + 14f + tw, y + 2.5f), 3f, 3f, fill(AMBER_BG))
                        c.drawText(tag, x + 10f, y, tp)
                    }
                    c.drawText(money(item.amount, currencySymbol), colAmt, y,
                        txt(if (item.amount < 0) RED else INK_MID, 8f, Face.MONO, right = true))
                    y += 10f

                    val who = itemShareLabel(
                        item.splitMode, shares, memberMap.size,
                        everyone = "All members (equal)", separator = "  ·  "
                    ) { id -> memberMap[id]?.name }
                    val detail = when {
                        item.isAdjustment && item.splitMode == ItemSplitMode.PERCENTAGE.name ->
                            "In proportion to each person's items  ·  $who"
                        item.splitMode == ItemSplitMode.QUANTITY.name -> {
                            val qty = shares.sumOf { it.weight }
                            if (qty > 0) "${qty.toWeightInput()} × ${money(item.amount / qty, currencySymbol)}  ·  $who" else who
                        }
                        else -> who
                    }
                    val dp = txt(INK_LIGHT, 7f)
                    c.drawText(fit(detail, dp, colAmt - colDesc - 90f), colDesc + 22f, y, dp)
                    y += 11f   // 10 + 11 = ITEM_H
                }
            }
            y += GAP_H
            rowIdx++
        }

        // Grand total
        y += 4f; rule(c, y, 0.8f); y += 16f
        c.drawText("Grand total", colDesc, y, txt(INK, 10f, Face.TITLE, 700))
        c.drawText(money(sorted.sumOf { it.amount }, currencySymbol), colAmt, y, txt(INK, 11f, Face.MONO, 700, right = true))

        pageFooter(c, pageNum)
        doc.finishPage(curPage)
    }

    // ── Drawing helpers ──────────────────────────────────────────────────────

    /** Category name on its light-theme tile colours, like the app's category tiles. */
    private fun drawCategoryChip(c: Canvas, x: Float, y: Float, category: Category) {
        val (tile, ink) = categoryTileColors(category.color(), dark = false)
        val label = category.displayName()
        val p = txt(ink.toArgb(), 7f, weight = 600)
        val tw = p.measureText(label)
        c.drawRoundRect(RectF(x, y - 8.5f, x + tw + 10f, y + 3f), 4f, 4f, fill(tile.toArgb()))
        c.drawText(label, x + 5f, y, p)
    }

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

    private fun rule(c: Canvas, y: Float, width: Float) =
        c.drawLine(M, y, PW - M, y, Paint().apply { color = RULE; strokeWidth = width })

    private fun sectionTitle(c: Canvas, y: Float, title: String) {
        c.drawText(title.uppercase(), M, y, txt(EMERALD, 8f, weight = 700))
    }

    private fun pageFooter(c: Canvas, page: Int) {
        rule(c, PH - 26f, 0.5f)
        c.drawText("FairShare  ·  Expense report  ·  Page $page", PW / 2f, PH - 13f, txt(INK_LIGHT, 7.5f, center = true))
    }

    // ── Paints ───────────────────────────────────────────────────────────────

    private fun txt(
        color: Int = INK,
        size: Float = 9f,
        face: Face = Face.TEXT,
        weight: Int = 400,
        right: Boolean = false,
        center: Boolean = false
    ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = size
        typeface = when (face) {
            Face.TITLE -> jakarta
            Face.TEXT -> instrument
            Face.MONO -> mono
        }
        // Variable fonts: pick the weight on the axis (clamped by each font's own range).
        fontVariationSettings = "'wght' $weight"
        textAlign = when {
            right  -> Paint.Align.RIGHT
            center -> Paint.Align.CENTER
            else   -> Paint.Align.LEFT
        }
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** Category colour as an Android int — the app's palette ([color]), so chart and PDF never drift. */
    private fun categoryColorInt(cat: Category): Int = cat.color().toArgb()
}
