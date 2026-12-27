package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.SdkResourceLocator
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Font
import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

data class ResolvedSymbol(
    val font: Font,
    val codePoint: Int,
)

class HMSymbolResolver(
    val font: Font?,
    private val nameToCodePoint: Map<String, Int>,
) : ResourceResolver<ResolvedSymbol> {
    val size: Int get() = nameToCodePoint.size

    override fun supports(ref: ResourceReference): Boolean =
        ref.kind == ResourceKind.HM_SYMBOL && ref.scope == ResourceScope.SYS

    override fun resolve(contextFile: VirtualFile?, ref: ResourceReference): ResolvedSymbol? {
        val loadedFont = font ?: return null
        val codePoint = resolveCodePoint(ref.name) ?: return null
        if (!loadedFont.canDisplay(codePoint)) return null
        return ResolvedSymbol(loadedFont, codePoint)
    }

    fun resolveCodePoint(symbolName: String): Int? = nameToCodePoint[symbolName]

    fun canDisplay(codePoint: Int): Boolean = font?.canDisplay(codePoint) == true

    companion object {
        private val HEX_CODEPOINT_REGEX = Regex("""^0[xX][0-9a-fA-F]+$""")
        private val LOG = Logger.getInstance(HMSymbolResolver::class.java)

        @Volatile
        private var cachedInstance: HMSymbolResolver? = null

        fun getInstance(): HMSymbolResolver {
            cachedInstance?.let { return it }
            synchronized(this) {
                cachedInstance?.let { return it }
                val loaded = loadFromEnvironment()
                cachedInstance = loaded
                return loaded
            }
        }

        fun loadFromEnvironment(): HMSymbolResolver {
            val paths = SdkResourceLocator.locate()
            if (paths == null) {
                LOG.warn("HMSymbol font not found in any candidate DevEco SDK root")
                return HMSymbolResolver(null, emptyMap())
            }
            val font = runCatching {
                Files.newInputStream(paths.fontFile).use { stream ->
                    Font.createFont(Font.TRUETYPE_FONT, stream)
                }
            }.onFailure {
                LOG.warn("Failed to load HMSymbol font from ${paths.fontFile}", it)
            }.getOrNull()
            val map = paths.resourcesFile?.let { parseResourcesFile(it) } ?: emptyMap()
            LOG.info("Loaded HMSymbol font=${font?.fontName} from ${paths.fontFile}, symbols=${map.size}")
            return HMSymbolResolver(font, map)
        }

        fun parseResourcesFile(path: Path): Map<String, Int> {
            return runCatching {
                Files.newBufferedReader(path, StandardCharsets.UTF_8).use { reader ->
                    parseResourcesReader(reader)
                }
            }.getOrDefault(emptyMap())
        }

        internal fun parseResourcesReader(reader: BufferedReader): Map<String, Int> {
            val result = HashMap<String, Int>(8192)
            ResourceTxtParser.forEachEntry(reader) { entry ->
                // Only read the default LTR 'base' section (or headerless files in tests);
                // skip RTL/locale overrides like 'ar', 'fa', 'he' which map to mirrored glyphs.
                if (entry.section != null && entry.section != "base") return@forEachEntry
                if (!HEX_CODEPOINT_REGEX.matches(entry.rawValue)) return@forEachEntry
                val codePoint = entry.rawValue.substring(2).toIntOrNull(16) ?: return@forEachEntry
                result[entry.name] = codePoint
            }
            return result
        }
    }
}
