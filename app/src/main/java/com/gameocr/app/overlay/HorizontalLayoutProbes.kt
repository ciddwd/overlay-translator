package com.gameocr.app.overlay

internal data class HorizontalLayoutProbe(
    val height: Int,
    val lineCount: Int,
    val linesFitWidth: Boolean? = null,
)

internal data class HorizontalLayoutFitLimits(val height: Int, val maxLines: Int) {
    fun needsWidthCheck(probe: HorizontalLayoutProbe): Boolean =
        probe.height <= height && probe.lineCount <= maxLines
}

/** Keep only measurements. Holding StaticLayout instances would retain their native text data. */
internal class HorizontalLayoutProbes<Key>(capacity: Int = 256) {
    private val entries = object : LinkedHashMap<Key, HorizontalLayoutProbe>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, HorizontalLayoutProbe>?): Boolean =
            size > capacity
    }

    fun get(key: Key, limits: HorizontalLayoutFitLimits?): HorizontalLayoutProbe? =
        entries[key]?.takeIf {
            it.linesFitWidth != null || limits?.needsWidthCheck(it) != true
        }

    fun put(key: Key, probe: HorizontalLayoutProbe) {
        entries[key] = probe
    }
}

/** An interior line feed starts another paragraph in an untruncated StaticLayout. */
internal fun canProbeSingleLine(value: CharSequence, stableSpans: Boolean): Boolean {
    val lineFeed = value.indexOf('\n')
    return !stableSpans || lineFeed < 0 || lineFeed == value.lastIndex
}
