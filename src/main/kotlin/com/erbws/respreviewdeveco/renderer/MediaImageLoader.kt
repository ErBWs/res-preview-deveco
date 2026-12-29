package com.erbws.respreviewdeveco.renderer

import com.erbws.respreviewdeveco.resolver.AppMediaResolver
import com.intellij.openapi.util.IconLoader
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.scale.ScaleContext
import com.intellij.ui.scale.ScaleType
import com.intellij.util.ui.ImageUtil
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.min
import kotlin.math.roundToInt

data class LoadedMediaImage(
    val image: BufferedImage,
    val originalWidth: Int,
    val originalHeight: Int,
    val format: String,
)

/**
 * Loads HarmonyOS media image assets (PNG/JPG/JPEG/GIF/SVG/WEBP/BMP) and downscales them
 * using progressive multi-step bilinear + final bicubic filtering for crisp gutter/popup previews.
 */
object MediaImageLoader {
    const val MAX_IMAGE_FILE_BYTES: Long = 10L * 1024 * 1024

    fun load(file: VirtualFile, targetMaxPx: Int, isDark: Boolean? = null): LoadedMediaImage? {
        if (!file.isValid || file.isDirectory) return null
        val ext = file.extension?.lowercase() ?: return null
        if (ext !in AppMediaResolver.SUPPORTED_IMAGE_EXTENSIONS) return null
        if (file.length <= 0 || file.length > MAX_IMAGE_FILE_BYTES) return null

        if (ext == "svg") {
            val url = runCatching { file.toNioPath().toUri().toURL() }.getOrNull()
                ?: VfsUtilCore.convertToURL(file.url)
                ?: return null
            return loadSvg(url, targetMaxPx, isDark)
        }

        val bytes = runCatching { file.contentsToByteArray() }.getOrNull() ?: return null
        return loadRaster(bytes, ext, targetMaxPx, isDark)
    }

    fun load(path: Path, targetMaxPx: Int, isDark: Boolean? = null): LoadedMediaImage? {
        if (!Files.isRegularFile(path)) return null
        val ext = path.fileName?.toString()?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (ext !in AppMediaResolver.SUPPORTED_IMAGE_EXTENSIONS) return null
        val size = runCatching { Files.size(path) }.getOrNull() ?: return null
        if (size <= 0 || size > MAX_IMAGE_FILE_BYTES) return null

        if (ext == "svg") {
            val url = runCatching { path.toUri().toURL() }.getOrNull() ?: return null
            return loadSvg(url, targetMaxPx, isDark)
        }

        val bytes = runCatching { Files.readAllBytes(path) }.getOrNull() ?: return null
        return loadRaster(bytes, ext, targetMaxPx, isDark)
    }

    private fun loadSvg(url: URL, targetMaxPx: Int, isDark: Boolean?): LoadedMediaImage? {
        val maxPx = targetMaxPx.coerceAtLeast(1)
        val icon = runCatching { IconLoader.findIcon(url, false) }.getOrNull() ?: return null
        val origWidth = icon.iconWidth
        val origHeight = icon.iconHeight
        if (origWidth <= 0 || origHeight <= 0) return null

        val targetScale = (maxPx.toDouble() / maxOf(origWidth, origHeight)).coerceIn(1.0, 32.0)
        val scaleContext = ScaleContext.createIdentity().apply {
            setScale(ScaleType.OBJ_SCALE.of(targetScale))
        }
        val rendered = runCatching { IconLoader.toImage(icon, scaleContext) }.getOrNull() ?: return null
        val decoded = runCatching { ImageUtil.toBufferedImage(rendered) }.getOrNull() ?: return null
        if (decoded.width <= 0 || decoded.height <= 0) return null

        val scaled = scaleToFit(decoded, maxPx, maxPx)
        val adapted = if (isDark != null) adaptForTheme(scaled, isDark) else scaled
        return LoadedMediaImage(
            image = adapted,
            originalWidth = origWidth,
            originalHeight = origHeight,
            format = "SVG",
        )
    }

    private fun loadRaster(
        bytes: ByteArray,
        ext: String,
        targetMaxPx: Int,
        isDark: Boolean?,
    ): LoadedMediaImage? {
        if (bytes.isEmpty() || bytes.size.toLong() > MAX_IMAGE_FILE_BYTES) return null
        val maxPx = targetMaxPx.coerceAtLeast(1)

        val decoded = runCatching {
            ImageIO.read(ByteArrayInputStream(bytes))
        }.getOrNull() ?: return null
        if (decoded.width <= 0 || decoded.height <= 0) return null

        val scaled = scaleToFit(decoded, maxPx, maxPx)
        val adapted = if (isDark != null) adaptForTheme(scaled, isDark) else scaled
        return LoadedMediaImage(
            image = adapted,
            originalWidth = decoded.width,
            originalHeight = decoded.height,
            format = ext.uppercase(),
        )
    }

    /**
     * Remaps luminance of monochrome low-contrast icons (e.g. black `sys.media` SVGs on a dark theme,
     * or white icons on a light theme) while leaving colorful assets untouched.
     */
    fun adaptForTheme(src: BufferedImage, isDark: Boolean): BufferedImage {
        val w = src.width
        val h = src.height
        var visibleCount = 0
        var achromaticCount = 0
        var weightedLumSum = 0.0
        var totalAlpha = 0.0

        for (y in 0 until h) {
            for (x in 0 until w) {
                val argb = src.getRGB(x, y)
                val a = (argb ushr 24) and 0xFF
                if (a < 32) continue
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val maxC = maxOf(r, g, b)
                val minC = minOf(r, g, b)
                val chroma = (maxC - minC) / 255.0
                val lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0

                visibleCount++
                if (chroma <= 0.15) achromaticCount++
                val weight = a / 255.0
                weightedLumSum += lum * weight
                totalAlpha += weight
            }
        }

        if (visibleCount == 0 || totalAlpha <= 0.0) return src
        if (achromaticCount.toDouble() / visibleCount < 0.95) return src

        val avgLum = weightedLumSum / totalAlpha
        val factor = when {
            isDark && avgLum < 0.35 -> 0.86
            !isDark && avgLum > 0.78 -> 0.82
            else -> return src
        }

        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val argb = src.getRGB(x, y)
                val a = (argb ushr 24) and 0xFF
                if (a == 0) {
                    out.setRGB(x, y, 0)
                    continue
                }
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val nr = ((255 - r) * factor).roundToInt().coerceIn(0, 255)
                val ng = ((255 - g) * factor).roundToInt().coerceIn(0, 255)
                val nb = ((255 - b) * factor).roundToInt().coerceIn(0, 255)
                out.setRGB(x, y, (a shl 24) or (nr shl 16) or (ng shl 8) or nb)
            }
        }
        return out
    }

    internal fun scaleToFit(src: BufferedImage, maxWidth: Int, maxHeight: Int): BufferedImage {
        val targetMaxW = maxWidth.coerceAtLeast(1)
        val targetMaxH = maxHeight.coerceAtLeast(1)
        if (src.width <= targetMaxW && src.height <= targetMaxH) {
            return src
        }

        val scale = min(targetMaxW.toDouble() / src.width, targetMaxH.toDouble() / src.height)
        val targetW = (src.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (src.height * scale).roundToInt().coerceAtLeast(1)

        var current = src
        var w = src.width
        var h = src.height

        // Progressive halving prevents aliasing when downscaling large assets sharply
        while (w / 2 > targetW && h / 2 > targetH) {
            w = (w / 2).coerceAtLeast(targetW)
            h = (h / 2).coerceAtLeast(targetH)
            current = drawScaled(current, w, h, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        }

        return drawScaled(current, targetW, targetH, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    }

    private fun drawScaled(
        src: BufferedImage,
        targetW: Int,
        targetH: Int,
        interpolationHint: Any,
    ): BufferedImage {
        val out = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB)
        val g2 = out.createGraphics()
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolationHint)
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.drawImage(src, 0, 0, targetW, targetH, null)
        } finally {
            g2.dispose()
        }
        return out
    }
}
