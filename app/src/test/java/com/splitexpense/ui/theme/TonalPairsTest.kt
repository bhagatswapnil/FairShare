package com.splitexpense.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.splitexpense.data.db.entity.Category
import com.splitexpense.util.avatarPalette
import com.splitexpense.util.color
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast of the derived avatar / category tile pairs, in both themes. */
class TonalPairsTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    @Test fun avatarInitialsMeetTextContrast() {
        // The palette plus the entity's default colour (0xFF6200EE).
        val hues = avatarPalette.map { Color(it) } + Color(0xFF6200EE)
        for (hue in hues) for (dark in listOf(false, true)) {
            val (bg, fg) = avatarColors(hue, dark)
            val c = contrast(bg, fg)
            assertTrue("avatar $hue dark=$dark contrast $c", c >= 4.5)
        }
    }

    @Test fun categoryIconsMeetGraphicsContrast() {
        for (cat in Category.entries) for (dark in listOf(false, true)) {
            val (tile, icon) = categoryTileColors(cat.color(), dark)
            val c = contrast(tile, icon)
            assertTrue("$cat dark=$dark contrast $c", c >= 3.0)
        }
    }

    @Test fun moneyTonesMeetTextContrast() {
        for (colors in listOf(LightFairShareColors, DarkFairShareColors)) {
            for (tone in listOf(colors.income, colors.expense, colors.pending)) {
                assertTrue(contrast(tone.color, tone.container) >= 4.5)
                assertTrue(contrast(tone.onColor, tone.color) >= 4.5)
                assertTrue(contrast(tone.onContainer, tone.container) >= 4.5)
                assertTrue(contrast(tone.color, colors.card) >= 4.5)
            }
        }
    }
}
