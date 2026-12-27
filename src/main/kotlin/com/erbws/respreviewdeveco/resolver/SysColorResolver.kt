package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.utils.ColorParser
import com.erbws.respreviewdeveco.utils.SdkResourceLocator
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Color
import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

class SysColorResolver(
    private val baseColors: Map<String, Color>,
    private val darkColors: Map<String, Color>,
) : ResourceResolver<ColorPair> {
    val baseSize: Int get() = baseColors.size
    val darkSize: Int get() = darkColors.size

    override fun supports(ref: ResourceReference): Boolean =
        ref.kind == ResourceKind.COLOR && ref.scope == ResourceScope.SYS

    override fun resolve(contextFile: VirtualFile?, ref: ResourceReference): ColorPair? = resolve(ref.name)

    fun resolve(name: String): ColorPair? {
        val base = baseColors[name]
        val dark = darkColors[name]
        if (base == null && dark == null) return null
        return ColorPair(base = base, dark = dark)
    }

    companion object {
        private val LOG = Logger.getInstance(SysColorResolver::class.java)
        private val COLOR_REF_REGEX = Regex("""^[$]color:(\d+)$""")

        @Volatile
        private var cachedInstance: SysColorResolver? = null

        fun getInstance(): SysColorResolver {
            cachedInstance?.let { return it }
            synchronized(this) {
                cachedInstance?.let { return it }
                val loaded = loadFromEnvironment()
                cachedInstance = loaded
                return loaded
            }
        }

        fun loadFromEnvironment(): SysColorResolver {
            val resourcesFile = SdkResourceLocator.locate()?.resourcesFile
            if (resourcesFile == null) {
                LOG.warn("resources.txt not found in any candidate DevEco SDK root")
                return SysColorResolver(emptyMap(), emptyMap())
            }
            return parseResourcesFile(resourcesFile).also {
                LOG.info("Loaded sys.color from $resourcesFile: base=${it.baseSize}, dark=${it.darkSize}")
            }
        }

        fun parseResourcesFile(path: Path): SysColorResolver {
            return runCatching {
                Files.newBufferedReader(path, StandardCharsets.UTF_8).use { reader ->
                    parseResourcesReader(reader)
                }
            }.onFailure {
                LOG.warn("Failed to parse sys.color from $path", it)
            }.getOrDefault(SysColorResolver(emptyMap(), emptyMap()))
        }

        internal fun parseResourcesReader(reader: BufferedReader): SysColorResolver {
            val baseIdToRaw = HashMap<String, String>(2048)
            val darkIdToRaw = HashMap<String, String>(1024)
            val baseNameToRaw = HashMap<String, String>(1024)
            val darkNameToRaw = HashMap<String, String>(512)

            ResourceTxtParser.forEachEntry(reader) { entry ->
                val isBase = entry.section == null || entry.section == "base"
                val isDark = entry.section == "dark"
                if (!isBase && !isDark) return@forEachEntry

                val looksLikeColor = entry.rawValue.startsWith("#") || entry.rawValue.startsWith("\$color:")
                if (!looksLikeColor) return@forEachEntry

                if (isBase) {
                    baseIdToRaw[entry.id] = entry.rawValue
                    baseNameToRaw[entry.name] = entry.rawValue
                } else {
                    darkIdToRaw[entry.id] = entry.rawValue
                    darkNameToRaw[entry.name] = entry.rawValue
                }
            }

            val baseResolved = resolveSection(baseNameToRaw, baseIdToRaw, emptyMap())
            val darkResolved = resolveSection(darkNameToRaw, darkIdToRaw, baseIdToRaw)
            return SysColorResolver(baseResolved, darkResolved)
        }

        private fun resolveSection(
            nameToRaw: Map<String, String>,
            primaryIds: Map<String, String>,
            fallbackIds: Map<String, String>,
        ): Map<String, Color> {
            val result = HashMap<String, Color>(nameToRaw.size)
            for ((name, raw) in nameToRaw) {
                resolveRawColor(raw, primaryIds, fallbackIds, HashSet())?.let { result[name] = it }
            }
            return result
        }

        private fun resolveRawColor(
            raw: String,
            primaryIds: Map<String, String>,
            fallbackIds: Map<String, String>,
            visited: MutableSet<String>,
        ): Color? {
            if (raw.startsWith("#")) return ColorParser.parse(raw)
            val refId = COLOR_REF_REGEX.matchEntire(raw)?.groupValues?.get(1) ?: return null
            if (!visited.add(refId)) return null
            val targetRaw = primaryIds[refId] ?: fallbackIds[refId] ?: return null
            return resolveRawColor(targetRaw, primaryIds, fallbackIds, visited)
        }
    }
}
