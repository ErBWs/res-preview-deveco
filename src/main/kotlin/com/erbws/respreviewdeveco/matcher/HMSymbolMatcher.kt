package com.erbws.respreviewdeveco.matcher

object HMSymbolMatcher : ResourceReferenceMatcher {
    override val supportedExtensions: Set<String> = setOf("ets", "cj")

    // @r(sys.symbol.xxx), $r("sys.symbol.xxx"), $r('sys.symbol.xxx')
    private val CALL_REGEX = Regex("""[@$]r\(\s*['"]?sys\.symbol\.([A-Za-z0-9_]+)['"]?\s*\)""")

    override fun findAll(text: String): List<ResourceReference> {
        if (!text.contains("sys.symbol.")) return emptyList()
        return CALL_REGEX.findAll(text).map { match ->
            ResourceReference(
                kind = ResourceKind.HM_SYMBOL,
                name = match.groupValues[1],
                startOffset = match.range.first,
                endOffset = match.range.last + 1,
            )
        }.toList()
    }
}
