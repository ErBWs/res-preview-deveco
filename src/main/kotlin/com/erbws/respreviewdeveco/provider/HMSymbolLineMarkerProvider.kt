package com.erbws.respreviewdeveco.provider

import com.erbws.respreviewdeveco.matcher.ResourceReferenceMatcher
import com.erbws.respreviewdeveco.matcher.HMSymbolMatcher
import com.erbws.respreviewdeveco.renderer.HMSymbolIcon
import com.erbws.respreviewdeveco.renderer.IconCacheKey
import com.erbws.respreviewdeveco.renderer.IconPreviewCache
import com.erbws.respreviewdeveco.resolver.HMSymbolRegistry
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.ui.JBColor

class HMSymbolLineMarkerProvider : LineMarkerProviderDescriptor() {
    private val matchers: List<ResourceReferenceMatcher> = listOf(
        HMSymbolMatcher,
    )

    override fun getName(): String = "HMSymbol preview"

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(
        elements: MutableList<out PsiElement>,
        result: MutableCollection<in LineMarkerInfo<*>>,
    ) {
        if (elements.isEmpty()) return
        val file = elements.first().containingFile ?: return
        val ext = fileExtension(file) ?: return
        val activeMatchers = matchers.filter { it.supports(ext) }
        if (activeMatchers.isEmpty()) return

        val fileText = file.text ?: return
        if (!fileText.contains("sys.symbol.")) return

        val elementSet = HashSet<PsiElement>(elements)
        val seenRanges = HashSet<TextRange>()

        for (matcher in activeMatchers) {
            for (ref in matcher.findAll(fileText)) {
                val refRange = TextRange(ref.startOffset, ref.endOffset)
                if (!seenRanges.add(refRange)) continue

                val leaf = findLeafElement(file, ref.startOffset) ?: continue
                if (leaf !in elementSet) continue
                createMarker(leaf, leaf.textRange, ref.name)?.let { result.add(it) }
            }
        }
    }

    private fun findLeafElement(file: PsiFile, offset: Int): PsiElement? {
        var element = file.findElementAt(offset) ?: return null
        while (element.firstChild != null) {
            element = element.firstChild
        }
        return element
    }

    private fun fileExtension(file: PsiFile): String? {
        val fileName = file.name
        return fileName.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() }
    }

    private fun createMarker(
        element: PsiElement,
        range: TextRange,
        symbolName: String,
    ): LineMarkerInfo<PsiElement>? {
        val registry = HMSymbolRegistry.getInstance()
        val font = registry.font ?: return null
        val codePoint = registry.resolveCodePoint(symbolName) ?: return null
        if (!registry.canDisplay(codePoint)) return null

        val isDark = !JBColor.isBright()
        val cacheKey = IconCacheKey(
            resourceKey = "sys.symbol.$symbolName",
            isDark = isDark,
            size = GUTTER_ICON_SIZE,
        )
        val gutterIcon = IconPreviewCache.getOrPut(cacheKey) {
            HMSymbolIcon(font, codePoint, size = GUTTER_ICON_SIZE)
        }

        return LineMarkerInfo(
            element,
            range,
            gutterIcon,
            null,
            null,
            GutterIconRenderer.Alignment.RIGHT,
        ) { "sys.symbol.$symbolName" }
    }

    companion object {
        private const val GUTTER_ICON_SIZE = 16
    }
}
