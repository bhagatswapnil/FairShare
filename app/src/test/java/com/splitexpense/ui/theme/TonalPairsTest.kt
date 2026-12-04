package com.splitexpense.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.splitexpense.util.color
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast of the design tokens (text on surfaces, money colours) in both themes. */
class TonalPairsTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    @Test fun moneyColoursMeetTextContrast() {
        for ((p, m) in listOf(LightPalette to LightMoney, DarkPalette to DarkMoney)) {
            for ((tone, container) in listOf(m.owed to m.owedContainer, m.owe to m.oweContainer, m.pending to m.pendingContainer)) {
                assertTrue("$tone on its container", contrast(tone, container) >= 4.5)
                assertTrue("$tone on card", contrast(tone, p.card) >= 4.5)
                assertTrue("$tone on bg", contrast(tone, p.bg) >= 4.5)
            }
            // Destructive confirm button: oweContainer text on an owe fill.
            assertTrue(contrast(m.oweContainer, m.owe) >= 4.5)
        }
    }

    @Test fun paletteTextMeetsContrast() {
        for (p in listOf(LightPalette, DarkPalette)) {
            for (surface in listOf(p.bg, p.card, p.field, p.tile)) {
                assertTrue("ink on $surface", contrast(p.ink, surface) >= 4.5)
                assertTrue("ink2 on $surface", contrast(p.ink2, surface) >= 4.5)
            }
            assertTrue(contrast(p.onInk, p.ink) >= 4.5)
            assertTrue("note on its container", contrast(p.note, p.noteContainer) >= 4.5)
        }
    }

    @Test fun harmonizeMovesHueAtMost15Degrees() {
        val blue = Color(0xFF1E88E5)
        val h = harmonize(LightMoney.owed, blue)
        val hsl = h.toHsl(); val orig = LightMoney.owed.toHsl()
        assertTrue(kotlin.math.abs(hsl[0] - orig[0]) <= 15.5f)
        assertTrue(kotlin.math.abs(hsl[0] - orig[0]) >= 1f)
    }

    @Test fun accentColoursMeetContrast() {
        for (accent in AccentColor.entries) for (dark in listOf(false, true)) {
            val p = paletteFor(dark, accent)
            // Button / FAB / selected chip label on the action fill.
            assertTrue("$accent dark=$dark onAction", contrast(p.onAction, p.action) >= 4.5)
            // Links and selected segment text on cards and the page.
            assertTrue("$accent dark=$dark action on card", contrast(p.action, p.card) >= 4.5)
            assertTrue("$accent dark=$dark action on bg", contrast(p.action, p.bg) >= 4.5)
            // Icons on tinted tiles, nav pill.
            assertTrue("$accent dark=$dark onContainer", contrast(p.onActionContainer, p.actionContainer) >= 4.5)
        }
    }

    @Test fun huedAvatarsAndCategoryTilesMeetContrast() {
        val hues = com.splitexpense.util.avatarPalette.map { Color(it) }
        for (hue in hues) for (dark in listOf(false, true)) {
            val (bg, fg) = avatarColors(hue, dark)
            assertTrue("avatar $hue dark=$dark", contrast(bg, fg) >= 4.5)
        }
        for (cat in com.splitexpense.data.db.entity.Category.entries) for (dark in listOf(false, true)) {
            val (tile, icon) = categoryTileColors(cat.color(), dark)
            assertTrue("$cat dark=$dark", contrast(tile, icon) >= 3.0)
        }
    }
}
