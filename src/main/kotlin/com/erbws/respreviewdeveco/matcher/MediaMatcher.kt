package com.erbws.respreviewdeveco.matcher

object MediaMatcher : ResourceCallerMatcher(
    kind = ResourceKind.MEDIA,
    allowedScopes = setOf(ResourceScope.SYS, ResourceScope.APP, ResourceScope.HSP),
)
