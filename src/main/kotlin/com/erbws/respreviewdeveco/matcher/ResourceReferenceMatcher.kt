package com.erbws.respreviewdeveco.matcher

enum class ResourceKind {
    HM_SYMBOL,
    CUSTOM_SYMBOL,
    MEDIA,
    RAWFILE,
    COLOR,
}

data class ResourceReference(
    val kind: ResourceKind,
    val name: String,
    val startOffset: Int,
    val endOffset: Int,
)

interface ResourceReferenceMatcher {
    val supportedExtensions: Set<String>

    fun supports(extension: String): Boolean = extension.lowercase() in supportedExtensions

    fun findAll(text: String): List<ResourceReference>
}
