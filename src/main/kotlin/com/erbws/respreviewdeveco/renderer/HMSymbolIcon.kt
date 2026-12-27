package com.erbws.respreviewdeveco.renderer

import com.intellij.ui.JBColor
import java.awt.Color
import java.awt.Component
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Rectangle2D
import javax.swing.Icon

class HMSymbolIcon(
    private val baseFont: Font,
    private val codePoint: Int,
    private val size: Int = 16,
    private val explicitColor: Color? = null,
) : Icon {
    private val glyphString: String = String(Character.toChars(codePoint))

    override fun getIconWidth(): Int = size

    override fun getIconHeight(): Int = size

    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)

            val padding = if (size >= 32) size * 0.12 else 1.0
            val targetSize = (size - padding * 2).coerceAtLeast(1.0)
            val sizedFont = baseFont.deriveFont(targetSize.toFloat())
            val gv = sizedFont.createGlyphVector(g2.fontRenderContext, glyphString)
            val bounds: Rectangle2D = gv.visualBounds

            // Keep a uniform font size so stroke weight matches the font design;
            // only shrink if a glyph actually overflows the target box.
            val maxDim = maxOf(bounds.width, bounds.height)
            val finalGv = if (maxDim > targetSize) {
                val adjustedSize = targetSize * (targetSize / maxDim)
                baseFont.deriveFont(adjustedSize.toFloat()).createGlyphVector(g2.fontRenderContext, glyphString)
            } else {
                gv
            }
            val finalBounds = finalGv.visualBounds

            val drawX = x + (size - finalBounds.width) / 2.0 - finalBounds.x
            val drawY = y + (size - finalBounds.height) / 2.0 - finalBounds.y

            g2.color = explicitColor ?: JBColor.foreground()
            g2.drawGlyphVector(finalGv, drawX.toFloat(), drawY.toFloat())
        } finally {
            g2.dispose()
        }
    }
}
