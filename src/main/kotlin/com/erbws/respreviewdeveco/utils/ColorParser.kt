package com.erbws.respreviewdeveco.utils

import java.awt.Color

data class ColorPair(
    val base: Color?,
    val dark: Color?,
)

object ColorParser {
    /**
     * Parses HarmonyOS HEX colors: #RGB, #ARGB, #RRGGBB, #AARRGGBB.
     * Note: 4- and 8-digit forms put alpha FIRST (unlike CSS #RRGGBBAA).
     */
    fun parse(raw: String?): Color? {
        val trimmed = raw?.trim()?.removePrefix("#") ?: return null
        return when (trimmed.length) {
            3 -> {
                val r = expandNibble(trimmed[0]) ?: return null
                val g = expandNibble(trimmed[1]) ?: return null
                val b = expandNibble(trimmed[2]) ?: return null
                Color(r, g, b, 255)
            }
            4 -> {
                val a = expandNibble(trimmed[0]) ?: return null
                val r = expandNibble(trimmed[1]) ?: return null
                val g = expandNibble(trimmed[2]) ?: return null
                val b = expandNibble(trimmed[3]) ?: return null
                Color(r, g, b, a)
            }
            6 -> {
                val rgb = trimmed.toIntOrNull(16) ?: return null
                Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, 255)
            }
            8 -> {
                val argb = trimmed.toLongOrNull(16) ?: return null
                val a = ((argb shr 24) and 0xFF).toInt()
                val r = ((argb shr 16) and 0xFF).toInt()
                val g = ((argb shr 8) and 0xFF).toInt()
                val b = (argb and 0xFF).toInt()
                Color(r, g, b, a)
            }
            else -> null
        }
    }

    fun formatArgbHex(color: Color): String {
        return String.format("#%02X%02X%02X%02X", color.alpha, color.red, color.green, color.blue)
    }

    fun formatDisplayHex(color: Color): String {
        return if (color.alpha < 255) {
            formatArgbHex(color)
        } else {
            String.format("#%02X%02X%02X", color.red, color.green, color.blue)
        }
    }

    private fun expandNibble(ch: Char): Int? {
        val v = ch.digitToIntOrNull(16) ?: return null
        return v * 17
    }
}
