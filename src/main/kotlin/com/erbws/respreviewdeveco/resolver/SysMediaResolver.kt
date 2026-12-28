package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.SdkResourceLocator
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.vfs.VirtualFile
import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

data class SysMediaResolution(
    val basePath: Path?,
    val darkPath: Path?,
    val fallbackPath: Path?,
) {
    fun pathForTheme(isDark: Boolean): Path? =
        if (isDark) darkPath ?: basePath ?: fallbackPath else basePath ?: darkPath ?: fallbackPath

    val primaryPath: Path
        get() = basePath ?: darkPath ?: fallbackPath!!
}

class SysMediaResolver(
    private val entries: Map<String, SysMediaResolution>,
) : ResourceResolver<SysMediaResolution> {
    val size: Int get() = entries.size

    override fun supports(ref: ResourceReference): Boolean =
        ref.kind == ResourceKind.MEDIA && ref.scope == ResourceScope.SYS

    override fun resolve(contextFile: VirtualFile?, ref: ResourceReference): SysMediaResolution? =
        resolve(ref.name)

    fun resolve(name: String): SysMediaResolution? = entries[name]

    companion object {
        private val LOG = Logger.getInstance(SysMediaResolver::class.java)

        @Volatile
        private var cachedInstance: SysMediaResolver? = null

        fun getInstance(): SysMediaResolver {
            cachedInstance?.let { return it }
            synchronized(this) {
                cachedInstance?.let { return it }
                val loaded = loadFromEnvironment()
                cachedInstance = loaded
                return loaded
            }
        }

        fun loadFromEnvironment(): SysMediaResolver {
            val paths = SdkResourceLocator.locate()
            val resourcesFile = paths?.resourcesFile
            val resourcesRoot = paths?.resourcesRoot
            if (resourcesFile == null || resourcesRoot == null) {
                LOG.warn("SDK resources.txt or resources root not found in any candidate DevEco SDK root")
                return SysMediaResolver(emptyMap())
            }
            return parseResourcesFile(resourcesFile, resourcesRoot).also {
                LOG.info("Loaded sys.media from $resourcesFile: entries=${it.size}")
            }
        }

        fun parseResourcesFile(resourcesFile: Path, resourcesRoot: Path): SysMediaResolver {
            return runCatching {
                Files.newBufferedReader(resourcesFile, StandardCharsets.UTF_8).use { reader ->
                    parseResourcesReader(reader, resourcesRoot, requireFileExists = true)
                }
            }.onFailure {
                LOG.warn("Failed to parse sys.media from $resourcesFile", it)
            }.getOrDefault(SysMediaResolver(emptyMap()))
        }

        internal fun parseResourcesReader(
            reader: BufferedReader,
            resourcesRoot: Path,
            requireFileExists: Boolean = true,
        ): SysMediaResolver {
            val builders = HashMap<String, MutableResolution>()

            ResourceTxtParser.forEachEntry(reader) { entry ->
                if (!entry.rawValue.contains("/media/")) return@forEachEntry
                val relPath = entry.rawValue.removePrefix("entry/")
                val ext = relPath.substringAfterLast('.', "").lowercase()
                if (ext !in AppMediaResolver.SUPPORTED_IMAGE_EXTENSIONS) return@forEachEntry

                val diskPath = resourcesRoot.resolve(relPath)
                if (requireFileExists && !Files.isRegularFile(diskPath)) return@forEachEntry

                val res = builders.getOrPut(entry.name) { MutableResolution() }
                when (entry.section) {
                    null, "base" -> if (res.basePath == null) res.basePath = diskPath
                    "dark" -> if (res.darkPath == null) res.darkPath = diskPath
                    else -> if (res.fallbackPath == null) res.fallbackPath = diskPath
                }
            }

            val resolved = builders.mapValues { (_, b) ->
                SysMediaResolution(
                    basePath = b.basePath,
                    darkPath = b.darkPath,
                    fallbackPath = b.fallbackPath,
                )
            }
            return SysMediaResolver(resolved)
        }

        private class MutableResolution(
            var basePath: Path? = null,
            var darkPath: Path? = null,
            var fallbackPath: Path? = null,
        )
    }
}
