package com.erbws.respreviewdeveco.matcher

object ColorMatcher : ResourceCallerMatcher(
    kind = ResourceKind.COLOR,
    allowedScopes = setOf(ResourceScope.SYS, ResourceScope.APP, ResourceScope.HSP),
)
