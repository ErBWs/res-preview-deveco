package com.erbws.respreviewdeveco.renderer

import javax.swing.Icon

data class IconCacheKey(
    val resourceKey: String,
    val isDark: Boolean,
    val size: Int,
)

object IconPreviewCache {
    private const val MAX_ENTRIES = 1024

    private val cache: MutableMap<IconCacheKey, Icon> = object : LinkedHashMap<IconCacheKey, Icon>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<IconCacheKey, Icon>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Synchronized
    fun get(key: IconCacheKey): Icon? = cache[key]

    @Synchronized
    fun put(key: IconCacheKey, icon: Icon) {
        cache[key] = icon
    }

    @Synchronized
    fun getOrPut(key: IconCacheKey, creator: () -> Icon): Icon {
        return cache.getOrPut(key, creator)
    }

    @Synchronized
    fun invalidate(resourceKey: String) {
        cache.keys.removeIf { it.resourceKey == resourceKey }
    }

    @Synchronized
    fun clear() {
        cache.clear()
    }

    @Synchronized
    fun size(): Int = cache.size
}
