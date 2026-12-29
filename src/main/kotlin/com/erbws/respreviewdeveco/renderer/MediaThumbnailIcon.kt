package com.erbws.respreviewdeveco.renderer

import com.intellij.ui.JBColor
import com.intellij.ui.scale.JBUIScale
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import javax.swing.Icon
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders a HarmonyOS media resource thumbnail preserving aspect ratio.
 * - In the editor gutter (`showBackground = false`), matches Android Studio's clean 16x16 drawable icon style.
 * - In preview cards (`showBackground = true`), frames the image with a theme-aware rounded checkerboard and border.
 */
class MediaThumbnailIcon(
    private val thumbnail: BufferedImage,
    size: Int = DEFAULT_GUTTER_SIZE,
    private val showBackground: Boolean = false,
    private val isDark: Boolean = !JBColor.isBright(),
) : Icon {
    private val scaledSize: Int = JBUI.scale(size)

    override fun getIconWidth(): Int = scaledSize

    override fun getIconHeight(): Int = scaledSize

    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val g2 = g.create() as Graphics2D
        try {
            paintInto(g2, thumbnail, x, y, scaledSize, showBackground, isDark, scaleFactor = JBUIScale.scale(1f).toDouble())
        } finally {
            g2.dispose()
        }
    }

    companion object {
        const val DEFAULT_GUTTER_SIZE = 16
        private val BORDER_COLOR = Color(128, 128, 128, 150)
        private val CHECKER_DARK_A = Color(0x2B, 0x2D, 0x30)
        private val CHECKER_DARK_B = Color(0x39, 0x3B, 0x40)
        private val CHECKER_LIGHT_A = Color(0xF0, 0xF0, 0xF0)
        private val CHECKER_LIGHT_B = Color(0xD4, 0xD4, 0xD4)

        fun renderPreviewImage(thumbnail: BufferedImage, size: Int, isDark: Boolean): BufferedImage {
            val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val g2 = out.createGraphics()
            try {
                paintInto(g2, thumbnail, 0, 0, size, showBackground = true, isDark = isDark, scaleFactor = 1.0)
            } finally {
                g2.dispose()
            }
            return out
        }

        private fun paintInto(
            g2: Graphics2D,
            thumbnail: BufferedImage,
            x: Int,
            y: Int,
            boxSize: Int,
            showBackground: Boolean,
            isDark: Boolean,
            scaleFactor: Double,
        ) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)

            val pad = if (showBackground) (4 * scaleFactor).roundToInt().coerceAtLeast(2) else 0
            if (showBackground) {
                val arc = (6 * scaleFactor).coerceAtLeast(4.0)
                val shape = RoundRectangle2D.Double(
                    x.toDouble(),
                    y.toDouble(),
                    boxSize - 1.0,
                    boxSize - 1.0,
                    arc,
                    arc,
                )
                val oldClip = g2.clip
                g2.clip(shape)
                paintCheckerboard(g2, x, y, boxSize, boxSize, isDark, scaleFactor)
                g2.clip = oldClip

                g2.color = BORDER_COLOR
                g2.draw(shape)
            }

            val availW = (boxSize - pad * 2).coerceAtLeast(1)
            val availH = (boxSize - pad * 2).coerceAtLeast(1)
            val scale = min(availW.toDouble() / thumbnail.width, availH.toDouble() / thumbnail.height)
            val drawW = (thumbnail.width * scale).roundToInt().coerceAtLeast(1)
            val drawH = (thumbnail.height * scale).roundToInt().coerceAtLeast(1)
            val drawX = x + (boxSize - drawW) / 2
            val drawY = y + (boxSize - drawH) / 2

            g2.drawImage(thumbnail, drawX, drawY, drawW, drawH, null)
        }

        private fun paintCheckerboard(
            g2: Graphics2D,
            x: Int,
            y: Int,
            w: Int,
            h: Int,
            isDark: Boolean,
            scaleFactor: Double,
        ) {
            val cell = (6 * scaleFactor).roundToInt().coerceAtLeast(4)
            g2.color = if (isDark) CHECKER_DARK_A else CHECKER_LIGHT_A
            g2.fillRect(x, y, w, h)
            g2.color = if (isDark) CHECKER_DARK_B else CHECKER_LIGHT_B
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
    }
}
