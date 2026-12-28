package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceKind
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.utils.ModuleResourceLocator
import com.intellij.openapi.vfs.VirtualFile

data class AppMediaResolution(
    val baseFile: VirtualFile?,
    val darkFile: VirtualFile?,
    val fallbackFile: VirtualFile?,
    val resourcesDir: VirtualFile,
    val lightFile: VirtualFile? = null,
) {
    fun fileForTheme(isDark: Boolean): VirtualFile? =
        if (isDark) darkFile ?: baseFile ?: lightFile ?: fallbackFile
        else lightFile ?: baseFile ?: darkFile ?: fallbackFile

    val primaryFile: VirtualFile
        get() = baseFile ?: darkFile ?: lightFile ?: fallbackFile!!
}

/**
 * Resolves HarmonyOS app/HSP image media resources following the official
 * "资源分类与访问" rules:
 * - For `app.media.name`:
 *   1. `AppScope/resources/{base,dark,light,<qualifier>}/media/<name>.<ext>` (takes precedence on conflict)
 *   2. Current module `src/main/resources/{base,dark,light,<qualifier>}/media/<name>.<ext>`
 *   3. Local `file:` HAR dependencies declared in the current module's `oh-package.json5`
 * - For `[hsp].media.name`:
 *   1. Local `file:` dependency matching `hsp` in the current module's `oh-package.json5`
 *   2. `<projectRoot>/<hsp>/src/main/resources`
 */
object AppMediaResolver : ResourceResolver<AppMediaResolution> {
    val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf("png", "jpg", "jpeg", "gif", "svg", "webp", "bmp")

    private val EXCLUDED_QUALIFIER_DIRS: Set<String> = setOf("base", "dark", "light", "rawfile", "resfile")

    override fun supports(ref: ResourceReference): Boolean =
        ref.kind == ResourceKind.MEDIA && (ref.scope == ResourceScope.APP || ref.scope == ResourceScope.HSP)

    override fun resolve(contextFile: VirtualFile?, ref: ResourceReference): AppMediaResolution? {
        val file = contextFile ?: return null
        return resolve(file, ref.name, ref.hspModule)
    }

    fun resolve(contextFile: VirtualFile, mediaName: String, hspModule: String? = null): AppMediaResolution? {
        val moduleDir = ModuleResourceLocator.findModuleDir(contextFile) ?: return null

        if (hspModule != null) {
            val targetResources = ModuleResourceLocator.findHspResourcesDir(moduleDir, hspModule) ?: return null
            return resolveInResourcesDir(targetResources, mediaName)
        }

        // 1. AppScope takes precedence over module resources on name conflict
        val appScopeResources = ModuleResourceLocator.findProjectRoot(moduleDir)
            ?.findFileByRelativePath("AppScope/resources")
        val ownResources = moduleDir.findFileByRelativePath("src/main/resources")

        val appScopeRes = appScopeResources?.let { resolveInResourcesDir(it, mediaName) }
        val ownRes = ownResources?.let { resolveInResourcesDir(it, mediaName) }

        if (appScopeRes != null && ownRes != null) {
            return AppMediaResolution(
                baseFile = appScopeRes.baseFile ?: ownRes.baseFile,
                darkFile = appScopeRes.darkFile ?: ownRes.darkFile,
                fallbackFile = appScopeRes.fallbackFile ?: ownRes.fallbackFile,
                resourcesDir = appScopeRes.resourcesDir,
                lightFile = appScopeRes.lightFile ?: ownRes.lightFile,
            )
        }
        if (appScopeRes != null) return appScopeRes
        if (ownRes != null) return ownRes

        // 2. Local HAR dependencies declared in the current module's oh-package.json5
        for ((_, depDir) in ModuleResourceLocator.readLocalDependencies(moduleDir)) {
            val depResources = depDir.findFileByRelativePath("src/main/resources") ?: continue
            resolveInResourcesDir(depResources, mediaName)?.let { return it }
        }

        return null
    }

    private fun resolveInResourcesDir(resourcesDir: VirtualFile, mediaName: String): AppMediaResolution? {
        val baseFile = resourcesDir.findFileByRelativePath("base/media")?.let { findMediaFile(it, mediaName) }
        var darkFile = resourcesDir.findFileByRelativePath("dark/media")?.let { findMediaFile(it, mediaName) }
        var lightFile = resourcesDir.findFileByRelativePath("light/media")?.let { findMediaFile(it, mediaName) }
        var fallbackFile: VirtualFile? = null

        val children = resourcesDir.children
        if (children != null) {
            for (dir in children) {
                if (!dir.isDirectory || dir.name in EXCLUDED_QUALIFIER_DIRS) continue
                val mediaDir = dir.findChild("media") ?: continue
                if (!mediaDir.isDirectory) continue
                val candidate = findMediaFile(mediaDir, mediaName) ?: continue
                val tokens = dir.name.split('-')
                when {
                    "dark" in tokens && darkFile == null -> darkFile = candidate
                    "light" in tokens && lightFile == null -> lightFile = candidate
                    fallbackFile == null -> fallbackFile = candidate
                }
            }
        }

        if (baseFile == null && darkFile == null && lightFile == null && fallbackFile == null) return null

        return AppMediaResolution(
            baseFile = baseFile,
            darkFile = darkFile,
            fallbackFile = if (baseFile == null && darkFile == null && lightFile == null) fallbackFile else null,
            resourcesDir = resourcesDir,
            lightFile = lightFile,
        )
    }

    private fun findMediaFile(mediaDir: VirtualFile, mediaName: String): VirtualFile? {
        val children = mediaDir.children ?: return null
        return children.firstOrNull { child ->
            !child.isDirectory &&
                child.nameWithoutExtension == mediaName &&
                child.extension?.lowercase() in SUPPORTED_IMAGE_EXTENSIONS
        }
    }
}
