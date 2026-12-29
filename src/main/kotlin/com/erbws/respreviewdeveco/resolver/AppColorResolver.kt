package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.utils.ColorParser
import com.erbws.respreviewdeveco.utils.ModuleResourceLocator
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import java.awt.Color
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

    fun resolve(contextFile: VirtualFile, colorName: String, hspModule: String? = null): AppColorResolution? {
        val moduleDir = ModuleResourceLocator.findModuleDir(contextFile) ?: return null

        if (hspModule != null) {
            val targetResources = ModuleResourceLocator.findHspResourcesDir(moduleDir, hspModule) ?: return null
            return resolveInResourcesDir(targetResources, colorName)
        }

        // 1. AppScope takes precedence over module resources on name conflict
        val appScopeResources = ModuleResourceLocator.findProjectRoot(moduleDir)
            ?.findFileByRelativePath("AppScope/resources")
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
        for ((_, depDir) in ModuleResourceLocator.readLocalDependencies(moduleDir)) {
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
            DaemonCodeAnalyzer.getInstance(project).settingsChanged()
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
