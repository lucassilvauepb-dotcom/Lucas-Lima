package com.cinelume.iptv.ui.tv

/** Geometry shared by the TV detail rails; widths are in dp. */
internal data class TvDetailsRailMetrics(val columns: Int, val itemWidth: Float)

internal fun tvDetailsRailMetrics(
    viewportWidth: Float,
    preferredItemWidth: Float,
    maxColumns: Int,
    edgePadding: Float,
    gap: Float
): TvDetailsRailMetrics {
    require(viewportWidth.isFinite() && viewportWidth > 0f)
    require(preferredItemWidth > 0f && maxColumns >= 1 && edgePadding >= 0f && gap >= 0f)
    val usable = (viewportWidth - edgePadding * 2).coerceAtLeast(1f)
    val columns = ((usable + gap) / (preferredItemWidth + gap)).toInt().coerceIn(1, maxColumns)
    val itemWidth = ((usable - gap * (columns - 1)) / columns).coerceAtLeast(1f)
    return TvDetailsRailMetrics(columns, itemWidth)
}
