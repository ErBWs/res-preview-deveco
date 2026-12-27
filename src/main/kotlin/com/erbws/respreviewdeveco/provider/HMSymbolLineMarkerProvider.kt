package com.erbws.respreviewdeveco.provider

import com.erbws.respreviewdeveco.matcher.HMSymbolMatcher
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceReferenceMatcher
import com.erbws.respreviewdeveco.renderer.HMSymbolIconRenderer
import com.erbws.respreviewdeveco.resolver.HMSymbolResolver
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.ui.JBColor

class HMSymbolLineMarkerProvider : AbstractResourceLineMarkerProvider() {
    override val matchers: List<ResourceReferenceMatcher> = listOf(HMSymbolMatcher)

    override fun getName(): String = "HMSymbol preview"

    override fun createMarker(
        file: PsiFile,
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
    ): LineMarkerInfo<PsiElement>? {
        val resolved = HMSymbolResolver.getInstance().resolve(file.virtualFile, ref) ?: return null
        val icon = HMSymbolIconRenderer.render(
            cacheKey = ref.displayKey,
            value = resolved,
            isDark = !JBColor.isBright(),
            size = HMSymbolIconRenderer.DEFAULT_GUTTER_SIZE,
        )

        return LineMarkerInfo(
            leaf,
            range,
            icon,
            null,
            null,
            GutterIconRenderer.Alignment.RIGHT,
        ) { ref.displayKey }
    }
}
