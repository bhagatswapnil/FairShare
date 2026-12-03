package com.splitexpense.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
        }
    }

    @Test fun harmonizeMovesHueAtMost15Degrees() {
        val blue = Color(0xFF1E88E5)
        val h = harmonize(LightMoney.owed, blue)
        val hsl = h.toHsl(); val orig = LightMoney.owed.toHsl()
        assertTrue(kotlin.math.abs(hsl[0] - orig[0]) <= 15.5f)
        assertTrue(kotlin.math.abs(hsl[0] - orig[0]) >= 1f)
    }
}
