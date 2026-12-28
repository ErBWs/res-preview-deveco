package com.erbws.respreviewdeveco.utils

import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import java.nio.file.Paths

/**
 * Shared HarmonyOS module, AppScope, HAR, and HSP resource directory lookup helpers.
 */
object ModuleResourceLocator {
    private val FILE_DEP_REGEX = Regex(
        """"([^"]+)"\s*:\s*"file:([^"]+)""""
    )

    fun findModuleDir(file: VirtualFile): VirtualFile? {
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

    fun findProjectRoot(moduleDir: VirtualFile): VirtualFile? {
        var dir: VirtualFile? = moduleDir.parent
        while (dir != null) {
            if (dir.findChild("AppScope") != null || dir.findChild("build-profile.json5") != null) {
                return dir
            }
            dir = dir.parent
        }
        return null
    }

    fun readLocalDependencies(moduleDir: VirtualFile): List<Pair<String, VirtualFile>> {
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

    fun findHspResourcesDir(currentModuleDir: VirtualFile, hspModule: String): VirtualFile? {
        for ((depName, depDir) in readLocalDependencies(currentModuleDir)) {
            if (depName == hspModule || depDir.name == hspModule) {
                depDir.findFileByRelativePath("src/main/resources")?.let { return it }
            }
        }
        val projectRoot = findProjectRoot(currentModuleDir) ?: return null
        return projectRoot.findFileByRelativePath("$hspModule/src/main/resources")
            ?.takeIf { it.isDirectory }
    }
}
