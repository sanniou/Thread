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

/**
 * Waits for the real image loader to land before a capture.
 *
 * The product's Sketch loader is asynchronous and `waitForIdle` only drains the composition,
 * so a shot taken right after `setContent` shows the placeholder — the blank `surfaceSunken`
 * tiles the board read as "blank lavender covers". Every screenshot that photographs real
 * picture bytes (a cover, an avatar, a banner) waits here first.
 */
internal fun settleImages(millis: Long = 1500) {
    Thread.sleep(millis)
}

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
 * Drops leading rows that are entirely one flat [argb] colour.
 *
 * Every panel is captured from its own window, so a shell capture starts with that window's
 * 12dp canvas inset. Stacked, those insets read as a flat band between two plates — the
 * "8px seam" the board flagged on `design-home-library.png`. Only rows whose every pixel is
 * exactly [argb] are dropped, so a panel that starts with real content (a card, a hairline)
 * keeps its own top padding.
 */
internal fun BufferedImage.trimLeadingColor(argb: Int, tolerance: Int = 10): BufferedImage {
    if (width == 0 || height == 0) return this
    var firstPainted = 0
    while (firstPainted < height && isFlatRow(firstPainted, argb, tolerance)) firstPainted += 1
    if (firstPainted == 0 || firstPainted >= height) return this
    return getSubimage(0, firstPainted, width, height - firstPainted)
}

/**
 * True when every pixel of row [y] is within [tolerance] per channel of [argb].
 *
 * Exact equality is too strict: the window's 12dp inset sits under the plate's drop shadow,
 * so the canvas there reads one or two steps darker than `colors.canvas`. A tolerance still
 * refuses to eat real content — a white plate row is 23 steps away from the canvas.
 */
internal fun BufferedImage.isFlatRow(y: Int, argb: Int, tolerance: Int): Boolean {
    val targetR = (argb shr 16) and 0xFF
    val targetG = (argb shr 8) and 0xFF
    val targetB = argb and 0xFF
    for (x in 0 until width) {
        val pixel = getRGB(x, y)
        if (pixel ushr 24 == 0) return false
        if (kotlin.math.abs(((pixel shr 16) and 0xFF) - targetR) > tolerance) return false
        if (kotlin.math.abs(((pixel shr 8) and 0xFF) - targetG) > tolerance) return false
        if (kotlin.math.abs((pixel and 0xFF) - targetB) > tolerance) return false
    }
    return true
}

/**
 * Drops trailing rows that are entirely the panel's own background colour.
 *
 * A captured page paints its canvas, so unlike a transparent root it has no alpha to trim —
 * but a 780dp window around 350dp of settings content is 430 rows of flat canvas, which is
 * exactly the "dead gutter" the board complained about. Only rows identical to the top-left
 * corner colour are dropped, so real content (a row, a hairline) always survives.
 *
 * [keepRows] leaves that many background rows under the last painted one: a panel whose
 * content ends with a footer needs the page's own bottom padding to survive the trim, or the
 * footer lands on the board's very last pixel row.
 */
internal fun BufferedImage.trimTrailingBackground(
    keepRows: Int = 0,
    tolerance: Int = 10,
): BufferedImage {
    if (width == 0 || height == 0) return this
    val background = getRGB(0, 0)
    var lastPainted = height - 1
    while (lastPainted > 0 && isFlatRow(lastPainted, background, tolerance)) lastPainted -= 1
    if (lastPainted == height - 1) return this
    val bottom = minOf(height - 1, lastPainted + keepRows.coerceAtLeast(0))
    return getSubimage(0, 0, width, bottom + 1)
}

/**
 * Drops the dead space a window leaves under its page's last section.
 *
 * A window taller than its page leaves the page's own `surfaceRaised` white below the last
 * section, and that white matches neither the canvas nor any content. Scanning up from the
 * bottom does not find it — the plate's own bottom border and drop shadow are edges, so the
 * first row tested is never "dead". So this scans down for the last row that really paints
 * something and keeps [keepRows] under it.
 */
internal fun BufferedImage.trimTrailingFlatBand(minRun: Int = 24, keepRows: Int = 32): BufferedImage {
    if (width == 0 || height == 0) return this
    var lastInk = -1
    for (y in 0 until height) if (!isDeadRow(y)) lastInk = y
    if (lastInk < 0) return this
    if (height - 1 - lastInk < minRun) return this
    val keep = minOf(height, lastInk + 1 + keepRows.coerceAtLeast(0))
    if (keep >= height) return this
    return getSubimage(0, 0, width, keep)
}

/** The mirror of [trimTrailingFlatBand]: drops a long dead run at the top of the panel. */
internal fun BufferedImage.trimLeadingFlatBand(minRun: Int = 1, keepRows: Int = 0): BufferedImage {
    if (width == 0 || height == 0) return this
    var bandEnd = 0
    while (bandEnd < height && isDeadRow(bandEnd)) bandEnd += 1
    if (bandEnd < minRun) return this
    if (bandEnd >= height) return this
    val top = (bandEnd - keepRows.coerceAtLeast(0)).coerceAtLeast(0)
    if (top == 0) return this
    return getSubimage(0, top, width, height - top)
}

/**
 * True when row [y] is a flat band: no *edges* anywhere across the panel.
 *
 * "Dead" is measured in horizontal transitions, not in one repeated colour, because a dead
 * row is still crossed by the plate's border, the pane hairline and the drop shadow — so
 * exact uniformity never holds and a majority-colour test is defeated by the white plate.
 * A row of text, a card edge, a thumbnail or a rail icon produces dozens of transitions; a
 * band of empty plate produces at most a handful (its two borders, the hairline, the rail's
 * own edges). [maxEdges] sits well between the two.
 */
private fun BufferedImage.isDeadRow(y: Int, maxEdges: Int = 12): Boolean {
    if (width < 2) return false
    var edges = 0
    var previous = getRGB(0, y)
    for (x in 1 until width) {
        val pixel = getRGB(x, y)
        val dr = kotlin.math.abs(((pixel shr 16) and 0xFF) - ((previous shr 16) and 0xFF))
        val dg = kotlin.math.abs(((pixel shr 8) and 0xFF) - ((previous shr 8) and 0xFF))
        val db = kotlin.math.abs((pixel and 0xFF) - (previous and 0xFF))
        if (dr > 8 || dg > 8 || db > 8) {
            edges += 1
            if (edges > maxEdges) return false
        }
        previous = pixel
    }
    return true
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
 *
 * [bottomInset] is flat gutter colour under the last panel, so a board whose last panel ends
 * in a footer note does not print that note on its final pixel row.
 *
 * [panelGap] is a deliberate gutter *between* panels. Two window captures trimmed of their
 * own insets would otherwise butt plate against plate and read as one window; a fixed gap in
 * the board's canvas colour says "two windows" on purpose instead of leaving the accidental
 * shadow-tinted band the board flagged.
 */
internal fun stitchPanels(
    vararg panels: BufferedImage,
    gutterColor: Int? = null,
    bottomInset: Int = 0,
    panelGap: Int = 0,
): BufferedImage {
    require(panels.isNotEmpty()) { "a board needs at least one panel" }
    // Every panel is cut back to what it really paints: the window's canvas inset and the
    // page's own flat fill under its last section are dead space, and stacking two of them
    // is what produced the flat band the board read as a seam. Only the first panel keeps
    // its top inset, and only the last keeps breathing room under its footer.
    val cropped = panels.mapIndexed { index, panel ->
        val head = if (index == 0) panel else panel.trimLeadingFlatBand()
        // Every panel keeps a little air under its last row — cutting flush shaves the
        // descenders off the last line of text. The last panel keeps more, because a footer
        // note is the bottom of the document.
        head.trimTrailingFlatBand(keepRows = if (index == panels.lastIndex) 40 else 32)
    }
    val gutter = gutterColor
        ?: cropped.firstNotNullOfOrNull { it.firstOpaqueArgb() }
        ?: 0xFFFFFFFF.toInt()
    // Panels after the first lose the flat gutter band their own window inset adds, so two
    // plates meet without a canvas strip between them. The first panel keeps its padding.
    val trimmed = cropped.mapIndexed { index, panel ->
        if (index == 0) panel else panel.trimLeadingColor(gutter)
    }
    // Each panel is flattened on its own first painted colour, so a band the crop could not
    // remove becomes that panel's background rather than a see-through hole.
    val flattened = trimmed.map { it.paintedOn(it.firstOpaqueArgb() ?: gutter) }
    val gap = panelGap.coerceAtLeast(0)
    val combined = BufferedImage(
        flattened.maxOf { it.width },
        flattened.sumOf { it.height } + gap * (flattened.size - 1) + bottomInset.coerceAtLeast(0),
        BufferedImage.TYPE_INT_RGB,
    )
    val graphics = combined.createGraphics()
    try {
        graphics.color = Color(gutter, true)
        graphics.fillRect(0, 0, combined.width, combined.height)
        var y = 0
        flattened.forEachIndexed { index, panel ->
            graphics.drawImage(panel, 0, y, null)
            y += panel.height
            if (index != flattened.lastIndex) y += gap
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
