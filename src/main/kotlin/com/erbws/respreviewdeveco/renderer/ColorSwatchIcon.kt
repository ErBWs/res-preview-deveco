package com.erbws.respreviewdeveco.renderer

import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import javax.swing.Icon

/**
 * Renders a HarmonyOS color swatch matching IntelliJ / Android Studio / Flutter gutter conventions
 * (default 12x12 logical px, subtle 1px border, checkerboard behind translucent colors).
 * When both [baseColor] and [darkColor] are provided and differ, the square is diagonally split:
 * top-left = base (light), bottom-right = dark.
 */
class ColorSwatchIcon(
    private val baseColor: Color?,
    private val darkColor: Color?,
    size: Int = DEFAULT_GUTTER_SIZE,
) : Icon {
    private val scaledSize: Int = JBUI.scale(size)

    override fun getIconWidth(): Int = scaledSize

    override fun getIconHeight(): Int = scaledSize

    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

            val w = scaledSize.toDouble()
            val h = scaledSize.toDouble()
            val arc = JBUI.scale(if (scaledSize >= 28) 6 else 2).toDouble()
            val shape = RoundRectangle2D.Double(x.toDouble(), y.toDouble(), w - 1.0, h - 1.0, arc, arc)

            val oldClip = g2.clip
            g2.clip(shape)

            val showSplit = baseColor != null && darkColor != null && baseColor != darkColor
            val primary = baseColor ?: darkColor ?: Color(0, 0, 0, 0)
            val hasTransparency = primary.alpha < 255 || (showSplit && darkColor.alpha < 255)

            if (hasTransparency) {
                paintCheckerboard(g2, x, y, scaledSize, scaledSize)
            }

            if (showSplit) {
                val topLeft = Path2D.Double().apply {
                    moveTo(x.toDouble(), y.toDouble())
                    lineTo(x + w, y.toDouble())
                    lineTo(x.toDouble(), y + h)
                    closePath()
                }
                g2.color = baseColor
                g2.fill(topLeft)

                val bottomRight = Path2D.Double().apply {
                    moveTo(x + w, y.toDouble())
                    lineTo(x + w, y + h)
                    lineTo(x.toDouble(), y + h)
                    closePath()
                }
                g2.color = darkColor
                g2.fill(bottomRight)
            } else {
                g2.color = primary
                g2.fillRect(x, y, scaledSize, scaledSize)
            }

            g2.clip = oldClip

            // Subtle border so pure white/black swatches remain visible in any editor theme
            g2.color = BORDER_COLOR
            g2.draw(shape)
        } finally {
            g2.dispose()
        }
    }

    private fun paintCheckerboard(g2: Graphics2D, x: Int, y: Int, w: Int, h: Int) {
        val cell = JBUI.scale(if (w >= 28) 6 else 3).coerceAtLeast(2)
        g2.color = CHECKER_LIGHT
        g2.fillRect(x, y, w, h)
        g2.color = CHECKER_DARK
        var row = 0
        var py = y
        while (py < y + h) {
            var col = row % 2
            var px = x
            while (px < x + w) {
                if (col % 2 == 0) {
                    g2.fillRect(px, py, cell, cell)
                }
                px += cell
                col++
            }
            py += cell
            row++
        }
    }

    companion object {
        const val DEFAULT_GUTTER_SIZE = 12
        private val BORDER_COLOR = Color(128, 128, 128, 150)
        private val CHECKER_LIGHT = Color(0xF0, 0xF0, 0xF0)
        private val CHECKER_DARK = Color(0xB8, 0xB8, 0xB8)
    }
}
