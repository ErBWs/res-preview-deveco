package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.utils.ColorParser
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Color
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap

data class AppColorResolution(
    val colors: ColorPair,
    val resourcesDir: VirtualFile,
    val baseFile: VirtualFile?,
    val darkFile: VirtualFile?,
)

/**
 * Resolves HarmonyOS app/HSP color resources strictly following the official
 * "资源分类与访问" rules:
 * - For `app.color.name`:
 *   1. `AppScope/resources/{base,dark}/element/color.json` (takes precedence on conflict)
 *   2. Current module `src/main/resources/{base,dark}/element/color.json`
 *   3. Local `file:` HAR dependencies declared in the current module's `oh-package.json5`
 * - For `[hsp].color.name`:
 *   1. Local `file:` dependency matching `hsp` in the current module's `oh-package.json5`
 *   2. `<projectRoot>/<hsp>/src/main/resources`
 */
object AppColorResolver : ResourceResolver<AppColorResolution> {
    private const val BASE_REL_PATH = "base/element/color.json"
    private const val DARK_REL_PATH = "dark/element/color.json"

    override fun supports(ref: ResourceReference): Boolean =
        ref.kind == ResourceKind.COLOR && (ref.scope == ResourceScope.APP || ref.scope == ResourceScope.HSP)

    override fun resolve(contextFile: VirtualFile?, ref: ResourceReference): AppColorResolution? {
        val file = contextFile ?: return null
        return resolve(file, ref.name, ref.hspModule)
    }

    private data class CachedMap(
        val modificationStamp: Long,
        val colors: Map<String, Color>,
    )

    private val fileCache = ConcurrentHashMap<String, CachedMap>()

    private val ENTRY_NAME_FIRST = Regex(
        """\{\s*"name"\s*:\s*"([^"]+)"\s*,\s*"value"\s*:\s*"([^"]+)"\s*\}"""
    )
    private val ENTRY_VALUE_FIRST = Regex(
        """\{\s*"value"\s*:\s*"([^"]+)"\s*,\s*"name"\s*:\s*"([^"]+)"\s*\}"""
    )
    private val FILE_DEP_REGEX = Regex(
        """"([^"]+)"\s*:\s*"file:([^"]+)""""
    )

    fun resolve(contextFile: VirtualFile, colorName: String, hspModule: String? = null): AppColorResolution? {
        val moduleDir = findModuleDir(contextFile) ?: return null

        if (hspModule != null) {
            val targetResources = findHspResourcesDir(moduleDir, hspModule) ?: return null
            return resolveInResourcesDir(targetResources, colorName)
        }

        // 1. AppScope takes precedence over module resources on name conflict
        val appScopeResources = findProjectRoot(moduleDir)?.findFileByRelativePath("AppScope/resources")
        val ownResources = moduleDir.findFileByRelativePath("src/main/resources")

        val appScopeRes = appScopeResources?.let { resolveInResourcesDir(it, colorName) }
        val ownRes = ownResources?.let { resolveInResourcesDir(it, colorName) }

        if (appScopeRes != null && ownRes != null) {
            val merged = ColorPair(
                base = appScopeRes.colors.base ?: ownRes.colors.base,
                dark = appScopeRes.colors.dark ?: ownRes.colors.dark,
            )
            return AppColorResolution(
                colors = merged,
                resourcesDir = appScopeRes.resourcesDir,
                baseFile = appScopeRes.baseFile ?: ownRes.baseFile,
                darkFile = appScopeRes.darkFile ?: ownRes.darkFile,
            )
        }
        if (appScopeRes != null) return appScopeRes
        if (ownRes != null) return ownRes

        // 2. Local HAR dependencies declared in the current module's oh-package.json5
        for ((_, depDir) in readLocalDependencies(moduleDir)) {
            val depResources = depDir.findFileByRelativePath("src/main/resources") ?: continue
            resolveInResourcesDir(depResources, colorName)?.let { return it }
        }

        return null
    }

    fun updateColor(
        project: Project,
        resourcesDir: VirtualFile,
        isDark: Boolean,
        colorName: String,
        newColor: Color,
    ) {
        val hex = ColorParser.formatArgbHex(newColor)
        val dirName = if (isDark) "dark" else "base"

        WriteCommandAction.runWriteCommandAction(project, "Update Color '$colorName'", null, {
            val elementDir = VfsUtil.createDirectoryIfMissing(resourcesDir, "$dirName/element")
            val colorFile = elementDir.findChild("color.json") ?: elementDir.createChildData(this, "color.json")
            val existing = if (colorFile.length > 0) VfsUtil.loadText(colorFile) else ""
            val updated = upsertColorEntry(existing, colorName, hex)
            VfsUtil.saveText(colorFile, updated)
            fileCache.remove(colorFile.path)
            DaemonCodeAnalyzer.getInstance(project).restart()
        })
    }

    private fun resolveInResourcesDir(resourcesDir: VirtualFile, colorName: String): AppColorResolution? {
        val baseFile = resourcesDir.findFileByRelativePath(BASE_REL_PATH)
        val darkFile = resourcesDir.findFileByRelativePath(DARK_REL_PATH)

        val baseColor = baseFile?.let { readColors(it)[colorName] }
        val darkColor = darkFile?.let { readColors(it)[colorName] }
        if (baseColor == null && darkColor == null) return null

        return AppColorResolution(
            colors = ColorPair(base = baseColor, dark = darkColor),
            resourcesDir = resourcesDir,
            baseFile = baseFile,
            darkFile = darkFile,
        )
    }

    private fun findHspResourcesDir(currentModuleDir: VirtualFile, hspModule: String): VirtualFile? {
        for ((depName, depDir) in readLocalDependencies(currentModuleDir)) {
            if (depName == hspModule || depDir.name == hspModule) {
                depDir.findFileByRelativePath("src/main/resources")?.let { return it }
            }
        }
        val projectRoot = findProjectRoot(currentModuleDir) ?: return null
        return projectRoot.findFileByRelativePath("$hspModule/src/main/resources")
            ?.takeIf { it.isDirectory }
    }

    private fun readLocalDependencies(moduleDir: VirtualFile): List<Pair<String, VirtualFile>> {
        val ohPkg = moduleDir.findChild("oh-package.json5") ?: return emptyList()
        val text = runCatching { VfsUtil.loadText(ohPkg) }.getOrNull() ?: return emptyList()
        val basePath = runCatching { Paths.get(moduleDir.path) }.getOrNull() ?: return emptyList()
        val lfs = LocalFileSystem.getInstance()
        return FILE_DEP_REGEX.findAll(text).mapNotNull { match ->
            val depName = match.groupValues[1]
            val relPath = match.groupValues[2].trim()
            val resolved = runCatching { basePath.resolve(relPath).normalize() }.getOrNull() ?: return@mapNotNull null
            val vFile = lfs.findFileByNioFile(resolved) ?: return@mapNotNull null
            if (vFile.isDirectory) depName to vFile else null
        }.toList()
    }

    private fun findModuleDir(file: VirtualFile): VirtualFile? {
        var dir: VirtualFile? = if (file.isDirectory) file else file.parent
        while (dir != null) {
            if (dir.findChild("oh-package.json5") != null &&
                dir.findFileByRelativePath("src/main/resources") != null
            ) {
                return dir
            }
            dir = dir.parent
        }
        return null
    }

    private fun findProjectRoot(moduleDir: VirtualFile): VirtualFile? {
        var dir: VirtualFile? = moduleDir.parent
        while (dir != null) {
            if (dir.findChild("AppScope") != null || dir.findChild("build-profile.json5") != null) {
                return dir
            }
            dir = dir.parent
        }
        return null
    }

    private fun readColors(file: VirtualFile): Map<String, Color> {
        val stamp = file.modificationStamp
        fileCache[file.path]?.let { cached ->
            if (cached.modificationStamp == stamp) return cached.colors
        }
        val text = runCatching { VfsUtil.loadText(file) }.getOrNull() ?: return emptyMap()
        val parsed = parseColorJson(text)
        fileCache[file.path] = CachedMap(stamp, parsed)
        return parsed
    }

    internal fun parseColorJson(text: String): Map<String, Color> {
        val result = HashMap<String, Color>()
        ENTRY_NAME_FIRST.findAll(text).forEach { match ->
            ColorParser.parse(match.groupValues[2])?.let { result[match.groupValues[1]] = it }
        }
        ENTRY_VALUE_FIRST.findAll(text).forEach { match ->
            ColorParser.parse(match.groupValues[1])?.let { result[match.groupValues[2]] = it }
        }
        return result
    }

    internal fun upsertColorEntry(json: String, name: String, hexValue: String): String {
        val escapedName = Regex.escape(name)
        val replaceNameFirst = Regex(
            """("name"\s*:\s*"$escapedName"\s*,\s*"value"\s*:\s*")([^"]+)(")"""
        )
        replaceNameFirst.find(json)?.let { m ->
            return json.replaceRange(m.range, "${m.groupValues[1]}$hexValue${m.groupValues[3]}")
        }

        val replaceValueFirst = Regex(
            """("value"\s*:\s*")([^"]+)("\s*,\s*"name"\s*:\s*"$escapedName")"""
        )
        replaceValueFirst.find(json)?.let { m ->
            return json.replaceRange(m.range, "${m.groupValues[1]}$hexValue${m.groupValues[3]}")
        }

        val newEntry = """
            |    {
            |      "name": "$name",
            |      "value": "$hexValue"
            |    }
        """.trimMargin()

        if (json.isBlank()) {
            return "{\n  \"color\": [\n$newEntry\n  ]\n}\n"
        }

        val arrayCloseIndex = json.lastIndexOf(']')
        if (arrayCloseIndex >= 0) {
            val before = json.substring(0, arrayCloseIndex).trimEnd()
            val after = json.substring(arrayCloseIndex)
            val needsComma = !before.endsWith("[") && !before.endsWith(",")
            val sep = if (needsComma) ",\n" else "\n"
            return "$before$sep$newEntry\n  $after"
        }

        return "{\n  \"color\": [\n$newEntry\n  ]\n}\n"
    }
}
