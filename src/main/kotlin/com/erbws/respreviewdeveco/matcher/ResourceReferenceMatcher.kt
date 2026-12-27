package com.erbws.respreviewdeveco.matcher

enum class ResourceScope(val prefix: String) {
    SYS("sys"),
    APP("app"),
    HSP("hsp"),
}

enum class ResourceKind(val typeName: String) {
    HM_SYMBOL("symbol"),
    MEDIA("media"),
    RAWFILE("rawfile"),
    COLOR("color"),
}

data class ResourceReference(
    val kind: ResourceKind,
    val scope: ResourceScope,
    val name: String,
    val startOffset: Int,
    val endOffset: Int,
    val hspModule: String? = null,
) {
    val displayKey: String
        get() = when {
            kind == ResourceKind.RAWFILE && scope == ResourceScope.HSP ->
                "rawfile:[${hspModule.orEmpty()}].$name"
            kind == ResourceKind.RAWFILE -> "rawfile:$name"
            scope == ResourceScope.SYS -> "sys.${kind.typeName}.$name"
            scope == ResourceScope.APP -> "app.${kind.typeName}.$name"
            else -> "[${hspModule.orEmpty()}].${kind.typeName}.$name"
        }
}

interface ResourceReferenceMatcher {
    val supportedExtensions: Set<String>
    val quickFilterHint: String

    fun supports(extension: String): Boolean = extension.lowercase() in supportedExtensions

    fun findAll(text: String): List<ResourceReference>
}

/**
 * Shared matcher for HarmonyOS `$r(...)` / `@r(...)` resource references.
 * Supports `sys.<type>.<name>`, `app.<type>.<name>`, and cross-HSP `[module].<type>.<name>`.
 */
abstract class ResourceCallerMatcher(
    val kind: ResourceKind,
    val allowedScopes: Set<ResourceScope>,
    override val supportedExtensions: Set<String> = DEFAULT_EXTENSIONS,
) : ResourceReferenceMatcher {
    override val quickFilterHint: String = ".${kind.typeName}."

    private val callRegex: Regex = Regex(
        """[@$]r\(\s*['"]?(?:(sys|app)|\[([A-Za-z0-9_-]+)])\.${kind.typeName}\.([A-Za-z0-9_]+)['"]?\s*\)"""
    )

    override fun findAll(text: String): List<ResourceReference> {
        if (!text.contains(quickFilterHint)) return emptyList()
        return callRegex.findAll(text).mapNotNull { match ->
            val sysOrApp = match.groupValues[1]
            val hspModule = match.groupValues[2].takeIf { it.isNotEmpty() }
            val name = match.groupValues[3]
            val scope = when {
                hspModule != null -> ResourceScope.HSP
                sysOrApp == "sys" -> ResourceScope.SYS
                else -> ResourceScope.APP
            }
            if (scope !in allowedScopes) return@mapNotNull null

            ResourceReference(
                kind = kind,
                scope = scope,
                name = name,
                startOffset = match.range.first,
                endOffset = match.range.last + 1,
                hspModule = hspModule,
            )
        }.toList()
    }

    companion object {
        val DEFAULT_EXTENSIONS: Set<String> = setOf("ets", "cj")
    }
}
