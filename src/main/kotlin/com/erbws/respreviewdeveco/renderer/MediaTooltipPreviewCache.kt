package com.erbws.respreviewdeveco.renderer

import com.intellij.openapi.application.PathManager
import com.intellij.ui.scale.JBUIScale
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/**
 * Generates and caches pure, theme-matched PNG previews on disk so IntelliJ's HTML gutter tooltip
 * (`<img src="file:///...">`) renders all formats (including SVG and WebP) crisply at HiDPI scale.
 */
object MediaTooltipPreviewCache {
    const val LOGICAL_PREVIEW_SIZE = 96
    private const val MAX_ENTRIES = 256

    private data class CachedPreview(
        val pngUri: String,
        val sizePx: Int,
    )

    private val cache: MutableMap<String, CachedPreview> = object : LinkedHashMap<String, CachedPreview>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPreview>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    private val tempDir: Path by lazy {
        Paths.get(PathManager.getTempPath(), "res-preview-deveco", "tooltips").also { dir ->
            runCatching { Files.createDirectories(dir) }
        }
    }

    fun getOrCreatePreviewHtml(
        cacheIdentity: String,
        isDark: Boolean,
        loader: (targetMaxPx: Int) -> LoadedMediaImage?,
    ): String? {
        val previewPx = (LOGICAL_PREVIEW_SIZE * JBUIScale.sysScale())
            .roundToInt()
            .coerceAtLeast(LOGICAL_PREVIEW_SIZE)
        val fullKey = "$cacheIdentity:$isDark:$previewPx"
        val preview = getOrCreatePreview(fullKey, previewPx, isDark, loader) ?: return null

        return "<html><img src=\"${preview.pngUri}\" width=\"${preview.sizePx}\" height=\"${preview.sizePx}\"/></html>"
    }

    @Synchronized
    fun clear() {
        cache.clear()
    }

    private fun getOrCreatePreview(
        fullKey: String,
        previewPx: Int,
        isDark: Boolean,
        loader: (targetMaxPx: Int) -> LoadedMediaImage?,
    ): CachedPreview? {
        synchronized(this) {
            cache[fullKey]?.let { return it }
        }

        val loaded = loader(previewPx) ?: return null
        val pngFile = tempDir.resolve("${sha256Short(fullKey)}.png")
        val ok = runCatching {
            Files.createDirectories(tempDir)
            val rendered = MediaThumbnailIcon.renderPreviewImage(loaded.image, previewPx, isDark)
            ImageIO.write(rendered, "png", pngFile.toFile())
            pngFile.toFile().deleteOnExit()
            true
        }.getOrDefault(false)
        if (!ok) return null

        val entry = CachedPreview(
            pngUri = pngFile.toUri().toString(),
            sizePx = previewPx,
        )
        synchronized(this) {
            cache[fullKey] = entry
        }
        return entry
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
