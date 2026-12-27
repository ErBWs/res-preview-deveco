package com.erbws.respreviewdeveco.renderer

import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.resolver.ResolvedSymbol
import javax.swing.Icon

/**
 * Converts a resolved resource value [T] into a Swing [Icon] for editor gutter or popup display.
 */
interface ResourceIconRenderer<T : Any> {
    fun render(cacheKey: String, value: T, isDark: Boolean, size: Int): Icon
}

object HMSymbolIconRenderer : ResourceIconRenderer<ResolvedSymbol> {
    const val DEFAULT_GUTTER_SIZE = 16

    override fun render(cacheKey: String, value: ResolvedSymbol, isDark: Boolean, size: Int): Icon {
        return IconPreviewCache.getOrPut(IconCacheKey(cacheKey, isDark, size)) {
            HMSymbolIcon(value.font, value.codePoint, size = size)
        }
    }
}

object ColorIconRenderer : ResourceIconRenderer<ColorPair> {
    const val DEFAULT_GUTTER_SIZE = ColorSwatchIcon.DEFAULT_GUTTER_SIZE

    override fun render(cacheKey: String, value: ColorPair, isDark: Boolean, size: Int): Icon {
        // ColorSwatchIcon paints both base and dark directly; include color values in key
        // so edits to color.json always produce an up-to-date icon.
        val valueKey = "$cacheKey:${value.base?.rgb}:${value.dark?.rgb}"
        return IconPreviewCache.getOrPut(IconCacheKey(valueKey, isDark, size)) {
            ColorSwatchIcon(baseColor = value.base, darkColor = value.dark, size = size)
        }
    }
}
