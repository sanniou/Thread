package ai.saniou.thread.ui.pilot

import java.awt.Color
import java.awt.image.BufferedImage

/**
 * Board hygiene shared by the stitched screenshots.
 *
 * A captured composable is not always exactly as large as what it painted: a `Box` root
 * that fills the test window leaves unpainted slack below the content, and the captured
 * bitmap carries it as fully transparent rows. Stitching two such bitmaps puts a
 * see-through gutter between the panels — which is what `design-avatars-home-toast.png`
 * shipped. Trimming to the painted box, and stitching onto an opaque canvas, is the fix;
 * both live here so every multi-panel board behaves the same way.
 */

/** ARGB of the first pixel that is not fully transparent, or `null` when nothing is painted. */
internal fun BufferedImage.firstOpaqueArgb(): Int? {
    for (y in 0 until height) {
        for (x in 0 until width) {
            val argb = getRGB(x, y)
            if (argb ushr 24 != 0) return argb
        }
    }
    return null
}

/**
 * Flattens this bitmap onto an opaque [argb] fill.
 *
 * Trimming can only drop transparent *border* rows, so an unpainted band between two
 * painted blocks survives the crop. Flattening makes every such band the panel's own
 * background instead of a hole the stitch would show through.
 */
internal fun BufferedImage.paintedOn(argb: Int): BufferedImage {
    val opaque = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = opaque.createGraphics()
    try {
        graphics.color = Color(argb, true)
        graphics.fillRect(0, 0, width, height)
        graphics.drawImage(this, 0, 0, null)
    } finally {
        graphics.dispose()
    }
    return opaque
}

/** Crops fully transparent border rows and columns; returns `this` when nothing is painted. */
internal fun BufferedImage.trimTransparent(): BufferedImage {
    val alpha = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val graphics = alpha.createGraphics()
    try {
        graphics.drawImage(this, 0, 0, null)
    } finally {
        graphics.dispose()
    }
    var top = height
    var bottom = -1
    var left = width
    var right = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (alpha.getRGB(x, y) ushr 24 == 0) continue
            if (y < top) top = y
            if (y > bottom) bottom = y
            if (x < left) left = x
            if (x > right) right = x
        }
    }
    if (bottom < top || right < left) return this
    return getSubimage(left, top, right - left + 1, bottom - top + 1)
}

/**
 * Drops trailing rows that are entirely the panel's own background colour.
 *
 * A captured page paints its canvas, so unlike a transparent root it has no alpha to trim —
 * but a 780dp window around 350dp of settings content is 430 rows of flat canvas, which is
 * exactly the "dead gutter" the board complained about. Only rows identical to the top-left
 * corner colour are dropped, so real content (a row, a hairline) always survives.
 */
internal fun BufferedImage.trimTrailingBackground(): BufferedImage {
    if (width == 0 || height == 0) return this
    val background = getRGB(0, 0)
    var lastPainted = height - 1
    while (lastPainted > 0) {
        var uniform = true
        for (x in 0 until width) {
            if (getRGB(x, lastPainted) != background) {
                uniform = false
                break
            }
        }
        if (!uniform) break
        lastPainted -= 1
    }
    if (lastPainted == height - 1) return this
    return getSubimage(0, 0, width, lastPainted + 1)
}

/**
 * Stacks [panels] top to bottom on an opaque canvas, trimming each first.
 *
 * The result is `TYPE_INT_RGB` on purpose: a board is a document, not an overlay, and an
 * alpha channel is exactly how transparent gutters survived into a report.
 *
 * [gutterColor] is the band beside a panel narrower than the widest one (a 600dp sheet
 * beside a 1280dp page). It must never be sampled from a transparent corner: the default
 * scans for the first painted pixel of the first panel, because a rounded/inset root can
 * leave `(0, 0)` unpainted.
 */
internal fun stitchPanels(
    vararg panels: BufferedImage,
    gutterColor: Int? = null,
): BufferedImage {
    require(panels.isNotEmpty()) { "a board needs at least one panel" }
    val trimmed = panels.map { it.trimTransparent().trimTrailingBackground() }
    val gutter = gutterColor
        ?: trimmed.firstNotNullOfOrNull { it.firstOpaqueArgb() }
        ?: 0xFFFFFFFF.toInt()
    // Each panel is flattened on its own first painted colour, so a band the crop could not
    // remove becomes that panel's background rather than a see-through hole.
    val flattened = trimmed.map { it.paintedOn(it.firstOpaqueArgb() ?: gutter) }
    val combined = BufferedImage(
        flattened.maxOf { it.width },
        flattened.sumOf { it.height },
        BufferedImage.TYPE_INT_RGB,
    )
    val graphics = combined.createGraphics()
    try {
        graphics.color = Color(gutter, true)
        graphics.fillRect(0, 0, combined.width, combined.height)
        var y = 0
        flattened.forEach { panel ->
            graphics.drawImage(panel, 0, y, null)
            y += panel.height
        }
    } finally {
        graphics.dispose()
    }
    return combined
}

/** Share of pixels that are fully transparent or pure black — the two gutter defects. */
internal fun BufferedImage.defectShare(): Double {
    var defects = 0L
    for (y in 0 until height) {
        for (x in 0 until width) {
            val argb = getRGB(x, y)
            val alpha = argb ushr 24
            if (alpha == 0 || (alpha == 255 && argb and 0xFFFFFF == 0)) defects += 1
        }
    }
    return defects.toDouble() / (width.toLong() * height.toLong())
}

/**
 * Fails when a board still carries transparent or pure-black regions above [maxShare].
 * A stitched board is a document: one flat gutter colour everywhere, never a hole.
 */
internal fun BufferedImage.assertNoDefectBands(label: String, maxShare: Double = 0.02): Double {
    val share = defectShare()
    println("$label: transparent/black pixels = ${"%.3f".format(share * 100)}% (max ${maxShare * 100}%)")
    require(share <= maxShare) {
        "$label carries ${"%.3f".format(share * 100)}% transparent/black pixels, above ${maxShare * 100}%"
    }
    return share
}
