package com.gameocr.app.ocr

import com.gameocr.app.data.PaddleDetectionProfile

internal data class OcrTile(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int
        get() = (right - left).coerceAtLeast(1)

    val height: Int
        get() = (bottom - top).coerceAtLeast(1)
}

internal object MangaOcrTiling {
    fun shouldUseTiles(
        width: Int,
        height: Int,
        profile: PaddleDetectionProfile,
        tileSide: Int = DEFAULT_TILE_SIDE,
    ): Boolean {
        if (!profile.enableMangaTiling) return false
        val minimumLongSide = maxOf(
            tileSide,
            profile.maxSideLen * MIN_DOWNSCALE_NUMERATOR / MIN_DOWNSCALE_DENOMINATOR,
        )
        return maxOf(width, height) > minimumLongSide
    }

    fun shouldUseTiles(width: Int, height: Int, tileSide: Int = DEFAULT_TILE_SIDE): Boolean =
        maxOf(width, height) > tileSide

    /** Heavy downsampling of narrow strips produces partial lines that survive box deduplication. */
    fun shouldSkipFullPass(width: Int, height: Int, profile: PaddleDetectionProfile): Boolean {
        val longSide = maxOf(width, height).toLong()
        return shouldUseTiles(width, height, profile) &&
            longSide >= minOf(width, height).toLong() * 3 &&
            longSide >= profile.maxSideLen.toLong() * 3
    }

    fun tilesFor(
        width: Int,
        height: Int,
        tileSide: Int = DEFAULT_TILE_SIDE,
        overlap: Int = DEFAULT_OVERLAP
    ): List<OcrTile> {
        val safeWidth = width.coerceAtLeast(1)
        val safeHeight = height.coerceAtLeast(1)
        val safeTile = tileSide.coerceAtLeast(1)
        val safeOverlap = overlap.coerceIn(0, safeTile - 1)
        val xs = startsFor(safeWidth, safeTile, safeOverlap)
        val ys = startsFor(safeHeight, safeTile, safeOverlap)
        return ys.flatMap { y ->
            xs.map { x ->
                OcrTile(
                    left = x,
                    top = y,
                    right = (x + safeTile).coerceAtMost(safeWidth),
                    bottom = (y + safeTile).coerceAtMost(safeHeight)
                )
            }
        }
    }

    internal fun startsFor(length: Int, tileSide: Int, overlap: Int): List<Int> {
        val safeLength = length.coerceAtLeast(1)
        val safeTile = tileSide.coerceAtLeast(1)
        if (safeLength <= safeTile) return listOf(0)
        val safeOverlap = overlap.coerceIn(0, safeTile - 1)
        val step = (safeTile - safeOverlap).coerceAtLeast(1)
        val starts = mutableListOf<Int>()
        var start = 0
        while (start + safeTile < safeLength) {
            starts += start
            start += step
        }
        val last = safeLength - safeTile
        if (starts.lastOrNull() != last) starts += last
        return starts
    }

    const val DEFAULT_TILE_SIDE = 1800
    const val DEFAULT_OVERLAP = 360

    // Tiling only pays off once the full-page pass would shrink the long side by more than 20%.
    // This also avoids near-total overlap when a page is only slightly larger than one tile.
    private const val MIN_DOWNSCALE_NUMERATOR = 5
    private const val MIN_DOWNSCALE_DENOMINATOR = 4
}
