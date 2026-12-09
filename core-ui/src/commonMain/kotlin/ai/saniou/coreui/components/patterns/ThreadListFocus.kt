package ai.saniou.coreui.components.patterns

/**
 * The roving row cursor shared by every keyboard-navigable list.
 *
 * It is deliberately a pure data object: pages keep it in their own reducer state
 * (`focusedId`), not in a Compose `focus` side effect, so it survives a
 * recomposition, a page reload and a test assertion without a mounted window.
 *
 * Rules:
 * - no cursor (`null`) + `delta > 0` starts at the first row;
 * - no cursor + `delta < 0` starts at the last row;
 * - moving past an edge **clamps** (the spec's no-wrap rule at line 1749);
 * - a focused id that no longer exists falls back to the edge, never to a ghost.
 */
fun threadFocusMove(
    ids: List<String>,
    focusedId: String?,
    delta: Int,
): String? {
    if (ids.isEmpty() || delta == 0) return null
    if (focusedId == null) return if (delta > 0) ids.first() else ids.last()
    val current = ids.indexOf(focusedId)
    if (current < 0) return if (delta > 0) ids.first() else ids.last()
    val target = (current + delta).coerceIn(0, ids.lastIndex)
    return ids[target]
}

/** First/last row; `null` when the list is empty. */
fun threadFocusEdge(
    ids: List<String>,
    last: Boolean,
): String? = if (ids.isEmpty()) null else if (last) ids.last() else ids.first()

/**
 * Keeps a cursor inside a list that may have changed (a refresh, a filter).
 *
 * The same id stays focused when it is still present; otherwise the nearest
 * surviving position is used so the cursor does not jump to the top after an
 * append, and an empty list clears it.
 */
fun threadFocusReconcile(
    ids: List<String>,
    focusedId: String?,
    previousIndex: Int = 0,
): String? {
    if (ids.isEmpty()) return null
    if (focusedId == null) return null
    if (focusedId in ids) return focusedId
    return ids[previousIndex.coerceIn(0, ids.lastIndex)]
}
