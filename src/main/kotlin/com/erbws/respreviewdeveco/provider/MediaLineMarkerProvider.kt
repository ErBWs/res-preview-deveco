package com.erbws.respreviewdeveco.provider

import com.erbws.respreviewdeveco.matcher.MediaMatcher
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceReferenceMatcher
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.renderer.MediaIconRenderer
import com.erbws.respreviewdeveco.renderer.MediaImageLoader
import com.erbws.respreviewdeveco.renderer.MediaTooltipPreviewCache
import com.erbws.respreviewdeveco.resolver.AppMediaResolver
import com.erbws.respreviewdeveco.resolver.SysMediaResolver
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.ui.JBColor
import java.nio.file.Files

class MediaLineMarkerProvider : AbstractResourceLineMarkerProvider() {
    override val matchers: List<ResourceReferenceMatcher> = listOf(MediaMatcher)

    override fun getName(): String = "HarmonyOS media preview"

    override fun createMarker(
        file: PsiFile,
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
    ): LineMarkerInfo<PsiElement>? {
        val isDark = !JBColor.isBright()
        return when (ref.scope) {
            ResourceScope.SYS -> createSysMarker(leaf, range, ref, isDark)
            ResourceScope.APP, ResourceScope.HSP -> createAppMarker(file, leaf, range, ref, isDark)
        }
    }

    private fun createSysMarker(
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
        isDark: Boolean,
    ): LineMarkerInfo<PsiElement>? {
        val resolution = SysMediaResolver.getInstance().resolve(ref.name) ?: return null
        val activePath = resolution.pathForTheme(isDark) ?: return null
        val icon = MediaIconRenderer.renderPath(
            cacheKey = ref.displayKey,
            path = activePath,
            isDark = isDark,
            size = MediaIconRenderer.DEFAULT_GUTTER_SIZE,
            showBackground = false,
        ) ?: return null

        return LineMarkerInfo(
            leaf,
            range,
            icon,
            {
                val darkNow = !JBColor.isBright()
                val targetPath = SysMediaResolver.getInstance().resolve(ref.name)?.pathForTheme(darkNow)
                    ?: return@LineMarkerInfo null
                val stamp = runCatching { Files.getLastModifiedTime(targetPath).toMillis() }.getOrDefault(0L)
                val cacheIdentity = "${targetPath.toAbsolutePath()}:$stamp"
                MediaTooltipPreviewCache.getOrCreatePreviewHtml(
                    cacheIdentity = cacheIdentity,
                    isDark = darkNow,
                ) { targetMaxPx ->
                    MediaImageLoader.load(targetPath, targetMaxPx, isDark = darkNow)
                }
            },
            { _, _ ->
                val darkNow = !JBColor.isBright()
                val targetPath = SysMediaResolver.getInstance().resolve(ref.name)?.pathForTheme(darkNow)
                    ?: return@LineMarkerInfo
                LocalFileSystem.getInstance().findFileByNioFile(targetPath)?.let { vFile ->
                    FileEditorManager.getInstance(leaf.project).openEditor(OpenFileDescriptor(leaf.project, vFile), true)
                }
            },
            GutterIconRenderer.Alignment.RIGHT,
        ) { ref.displayKey }
    }

    private fun createAppMarker(
        file: PsiFile,
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
        isDark: Boolean,
    ): LineMarkerInfo<PsiElement>? {
        val resolution = AppMediaResolver.resolve(file.virtualFile, ref) ?: return null
        val activeFile = resolution.fileForTheme(isDark) ?: return null
        val icon = MediaIconRenderer.renderFile(
            cacheKey = ref.displayKey,
            file = activeFile,
            isDark = isDark,
            size = MediaIconRenderer.DEFAULT_GUTTER_SIZE,
            showBackground = false,
        ) ?: return null

        return LineMarkerInfo(
            leaf,
            range,
            icon,
            {
                val darkNow = !JBColor.isBright()
                val targetFile = AppMediaResolver.resolve(file.virtualFile, ref)?.fileForTheme(darkNow)
                    ?: return@LineMarkerInfo null
                val cacheIdentity = "${targetFile.path}:${targetFile.modificationStamp}"
                MediaTooltipPreviewCache.getOrCreatePreviewHtml(
                    cacheIdentity = cacheIdentity,
                    isDark = darkNow,
                ) { targetMaxPx ->
                    MediaImageLoader.load(targetFile, targetMaxPx, isDark = darkNow)
                }
            },
            { _, _ ->
                val darkNow = !JBColor.isBright()
                val targetFile = AppMediaResolver.resolve(file.virtualFile, ref)?.fileForTheme(darkNow)
                    ?: return@LineMarkerInfo
                FileEditorManager.getInstance(leaf.project).openEditor(OpenFileDescriptor(leaf.project, targetFile), true)
            },
            GutterIconRenderer.Alignment.RIGHT,
        ) { ref.displayKey }
    }
}
