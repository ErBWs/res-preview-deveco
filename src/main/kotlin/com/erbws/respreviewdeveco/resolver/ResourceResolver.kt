package com.erbws.respreviewdeveco.resolver

import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.intellij.openapi.vfs.VirtualFile
import java.io.BufferedReader

/**
 * Resolves a matched [ResourceReference] into its concrete preview value [T].
 */
interface ResourceResolver<T : Any> {
    fun supports(ref: ResourceReference): Boolean

    fun resolve(contextFile: VirtualFile?, ref: ResourceReference): T?
}

/**
 * Shared parser for HarmonyOS SDK `openharmony/previewer/common/resources/entry/resources.txt`.
 * Tracks `keyconfig:` section headers so callers can selectively consume `base`, `dark`, etc.
 */
object ResourceTxtParser {
    private val RESOURCE_LINE_REGEX = Regex(
        """^\s*id:(\d+),\s*'([^']+)'\s+'([A-Za-z0-9_]+)'\s*$"""
    )

    data class Entry(
        val section: String?,
        val id: String,
        val rawValue: String,
        val name: String,
    )

    fun forEachEntry(reader: BufferedReader, consumer: (Entry) -> Unit) {
        var currentSection: String? = null
        var expectSectionName = false
        reader.forEachLine { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("keyconfig:")) {
                expectSectionName = true
                return@forEachLine
            }
            if (expectSectionName) {
                currentSection = trimmed
                expectSectionName = false
                return@forEachLine
            }
            val match = RESOURCE_LINE_REGEX.matchEntire(line) ?: return@forEachLine
            consumer(
                Entry(
                    section = currentSection,
                    id = match.groupValues[1],
                    rawValue = match.groupValues[2],
                    name = match.groupValues[3],
                )
            )
        }
    }
}
