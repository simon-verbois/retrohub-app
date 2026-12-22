package ovh.verbois.retrohub.mods

import ovh.verbois.retrohub.api.ModSelection

/**
 * The order of the mods of a game. The player arranges all the mods in one list, enabled or not; the enabled ones,
 * read from top to bottom, are the load order: when two of them bring the same file, the lower one wins.
 */
object ModOrder {
    /**
     * The list to show: [stored] is what the player arranged, mods it does not know come after, in catalogue order.
     * The places of the [enabled] mods then go to them in the profile's order, so the load order of the profile,
     * possibly set on another device, always shows as it is.
     */
    fun arrange(mods: List<String>, stored: List<String>, enabled: List<String>): List<String> {
        val known = stored.filter { it in mods }.distinct()
        val base = known + mods.filter { it !in known }
        val queue = enabled.filter { it in base }.distinct().iterator()
        return base.map { if (it in enabled && queue.hasNext()) queue.next() else it }
    }

    /** [stored] limited to [mods], with the new ones added at the end. */
    fun normalize(mods: List<String>, stored: List<String>): List<String> {
        val known = stored.filter { it in mods }.distinct()
        return known + mods.filter { it !in known }
    }

    /** [selections] in the order of [order]. */
    fun sort(selections: List<ModSelection>, order: List<String>): List<ModSelection> =
        selections.sortedBy { order.indexOf(it.id).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }

    /** [order] with [id] moved to position [to]. */
    fun move(order: List<String>, id: String, to: Int): List<String> {
        val from = order.indexOf(id)
        if (from < 0) return order
        val result = order.toMutableList()
        result.removeAt(from)
        result.add(to.coerceIn(0, result.size), id)
        return result
    }
}
