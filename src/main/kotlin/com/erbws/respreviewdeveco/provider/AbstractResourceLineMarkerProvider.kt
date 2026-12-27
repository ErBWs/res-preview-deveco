package com.erbws.respreviewdeveco.provider

import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceReferenceMatcher
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/**
 * Shared gutter-marker pass for HarmonyOS resource previews.
 * Matches directly against `file.text` and checks `leaf in elementSet` so markers
 * work consistently across DevEco's ExtendTypeScript/Cangjie PSI trees without duplicates.
 */
abstract class AbstractResourceLineMarkerProvider : LineMarkerProviderDescriptor() {
    protected abstract val matchers: List<ResourceReferenceMatcher>

    protected abstract fun createMarker(
        file: PsiFile,
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
    ): LineMarkerInfo<PsiElement>?

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(
        elements: MutableList<out PsiElement>,
        result: MutableCollection<in LineMarkerInfo<*>>,
    ) {
        if (elements.isEmpty()) return
        val file = elements.first().containingFile ?: return
        val ext = file.name.substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() } ?: return
        val activeMatchers = matchers.filter { it.supports(ext) }
        if (activeMatchers.isEmpty()) return

        val fileText = file.text ?: return
        if (activeMatchers.none { fileText.contains(it.quickFilterHint) }) return

        val elementSet = HashSet<PsiElement>(elements)
        val seenRanges = HashSet<TextRange>()

        for (matcher in activeMatchers) {
            if (!fileText.contains(matcher.quickFilterHint)) continue
            for (ref in matcher.findAll(fileText)) {
                val refRange = TextRange(ref.startOffset, ref.endOffset)
                if (!seenRanges.add(refRange)) continue

                val leaf = findLeafElement(file, ref.startOffset) ?: continue
                if (leaf !in elementSet) continue

                createMarker(file, leaf, leaf.textRange, ref)?.let { result.add(it) }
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
}
