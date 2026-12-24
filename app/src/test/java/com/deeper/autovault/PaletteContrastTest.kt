package com.deeper.autovault

import com.deeper.autovault.ui.DarkPalette
import com.deeper.autovault.ui.LightPalette
import com.deeper.autovault.ui.Palette
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Every text colour must reach WCAG AA (4.5:1) on every surface it is drawn on. */
class PaletteContrastTest {
    @Test
    fun darkThemeIsReadable() = check(DarkPalette)

    @Test
    fun lightThemeIsReadable() = check(LightPalette)

    private fun check(p: Palette) {
        val surfaces = listOf(p.background, p.surface, p.surfaceElevated)
        for (surface in surfaces) {
            for (text in listOf(p.textPrimary, p.textSecondary, p.textMuted, p.success, p.warning, p.error)) {
                expect(text, surface)
            }
            expect(p.primary, surface)
        }
        expect(p.textPrimary, p.surfaceSubtle)
        expect(p.textSecondary, p.surfaceSubtle)
        expect(p.textMuted, p.surfaceSubtle)
        expect(p.onPrimary, p.primary)
        expect(p.onSecondary, p.secondary)
        expect(p.onError, p.error)
        expect(p.onPrimaryContainer, p.primaryContainer)
        expect(p.success, p.successContainer)
        expect(p.warning, p.warningContainer)
        expect(p.error, p.errorContainer)
        for (container in listOf(p.successContainer, p.warningContainer, p.errorContainer)) {
            expect(p.textPrimary, container)
        }
    }

    private fun expect(text: Long, surface: Long) {
        val (high, low) = listOf(luminance(text), luminance(surface)).sortedDescending()
        val ratio = (high + 0.05) / (low + 0.05)
        assertTrue("${hex(text)} on ${hex(surface)} is only $ratio", ratio >= 4.5)
    }

    private fun hex(color: Long) = "#%06X".format(color and 0xFFFFFF)

    private fun luminance(color: Long): Double {
        fun channel(shift: Int): Double {
            val value = ((color shr shift) and 0xFF) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
