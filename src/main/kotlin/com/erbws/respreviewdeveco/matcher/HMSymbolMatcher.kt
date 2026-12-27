package com.erbws.respreviewdeveco.matcher

object HMSymbolMatcher : ResourceCallerMatcher(
    kind = ResourceKind.HM_SYMBOL,
    allowedScopes = setOf(ResourceScope.SYS),
)
