package com.erbws.respreviewdeveco.resolver

import com.intellij.openapi.diagnostic.Logger
import java.awt.Font
import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class HMSymbolRegistry(
    val font: Font?,
    private val nameToCodePoint: Map<String, Int>,
) {
    val size: Int get() = nameToCodePoint.size

    fun resolveCodePoint(symbolName: String): Int? = nameToCodePoint[symbolName]

    fun canDisplay(codePoint: Int): Boolean = font?.canDisplay(codePoint) == true

    companion object {
        // Example line from previewer/common/resources/entry/resources.txt:
        // id:125830644, '0xF0000' 'ohos_wifi'
        private val RESOURCE_LINE_REGEX = Regex(
            """^\s*id:\d+,\s*'(0x[0-9a-fA-F]+)'\s+'([A-Za-z0-9_]+)'\s*$"""
        )

        @Volatile
        private var cachedInstance: HMSymbolRegistry? = null

        fun getInstance(): HMSymbolRegistry {
            cachedInstance?.let { return it }
            synchronized(this) {
                cachedInstance?.let { return it }
                val loaded = loadFromEnvironment()
                cachedInstance = loaded
                return loaded
            }
        }

        private val LOG = Logger.getInstance(HMSymbolRegistry::class.java)

        fun loadFromEnvironment(): HMSymbolRegistry {
            val paths = HMSymbolResourceLocator.locate()
            if (paths == null) {
                LOG.warn("HMSymbol font not found in any candidate DevEco SDK root")
                return HMSymbolRegistry(null, emptyMap())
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
            return HMSymbolRegistry(font, map)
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
            var currentSection: String? = null
            var expectSectionName = false
            reader.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("keyconfig:")) {
                    expectSectionName = true
                    return@forEachLine
                }
                if (expectSectionName) {
                    currentSection = trimmed
                    expectSectionName = false
                    return@forEachLine
                }
                // Only read the default LTR 'base' section (or headerless files in tests);
                // skip RTL/locale overrides like 'ar', 'fa', 'he' which map to mirrored glyphs.
                if (currentSection != null && currentSection != "base") return@forEachLine

                val match = RESOURCE_LINE_REGEX.matchEntire(line) ?: return@forEachLine
                val hex = match.groupValues[1].removePrefix("0x").removePrefix("0X")
                val codePoint = hex.toIntOrNull(16) ?: return@forEachLine
                val name = match.groupValues[2]
                result[name] = codePoint
            }
            return result
        }
    }
}
