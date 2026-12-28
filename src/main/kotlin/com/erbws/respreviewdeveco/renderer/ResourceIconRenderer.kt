package com.erbws.respreviewdeveco.renderer

import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.resolver.ResolvedSymbol
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.ui.JBUI
import java.nio.file.Files
import java.nio.file.Path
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

object MediaIconRenderer {
    const val DEFAULT_GUTTER_SIZE = MediaThumbnailIcon.DEFAULT_GUTTER_SIZE

    fun renderFile(
        cacheKey: String,
        file: VirtualFile,
        isDark: Boolean,
        size: Int = DEFAULT_GUTTER_SIZE,
        showBackground: Boolean = false,
    ): Icon? {
        val valueKey = "$cacheKey:${file.path}:${file.modificationStamp}:$showBackground"
        val key = IconCacheKey(valueKey, isDark, size)
        IconPreviewCache.get(key)?.let { return it }

        val targetMaxPx = (JBUI.scale(size) * 2).coerceAtLeast(32)
        val loaded = MediaImageLoader.load(file, targetMaxPx, isDark = isDark) ?: return null
        val icon = MediaThumbnailIcon(loaded.image, size = size, showBackground = showBackground, isDark = isDark)
        IconPreviewCache.put(key, icon)
        return icon
    }

    fun renderPath(
        cacheKey: String,
        path: Path,
        isDark: Boolean,
        size: Int = DEFAULT_GUTTER_SIZE,
        showBackground: Boolean = false,
    ): Icon? {
        val stamp = runCatching { Files.getLastModifiedTime(path).toMillis() }.getOrDefault(0L)
        val valueKey = "$cacheKey:${path.toAbsolutePath()}:$stamp:$showBackground"
        val key = IconCacheKey(valueKey, isDark, size)
        IconPreviewCache.get(key)?.let { return it }

        val targetMaxPx = (JBUI.scale(size) * 2).coerceAtLeast(32)
        val loaded = MediaImageLoader.load(path, targetMaxPx, isDark = isDark) ?: return null
        val icon = MediaThumbnailIcon(loaded.image, size = size, showBackground = showBackground, isDark = isDark)
        IconPreviewCache.put(key, icon)
        return icon
    }
}
