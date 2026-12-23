package tachiyomi.domain.custominfo.service

import kotlin.math.roundToLong

/**
 * Finds which episodes or chapters of two sources are the same, by their number.
 */
object ItemMatcher {

    data class Item(
        val id: Long,
        val name: String,
        val number: Double,
    )

    /**
     * @param entryTitle the title of the entry that [items] belong to.
     * @param items the episodes or chapters to look for.
     * @param others the episodes or chapters to look in.
     * @return the ids in [items] with the ids of their match in [others].
     */
    fun match(entryTitle: String, items: List<Item>, others: List<Item>): Map<Long, Long> {
        val othersByNumber = mutableMapOf<Long, Long>()
        others.forEach { if (it.number >= 0) othersByNumber.putIfAbsent(it.number.toKey(), it.id) }

        val isSingle = items.size == 1
        val matches = items.mapNotNull { item ->
            val number = getNumber(entryTitle, item, isSingle) ?: return@mapNotNull null
            othersByNumber[number.toKey()]?.let { item.id to it }
        }.toMap()

        // Movies often aren't numbered in the same way
        if (matches.isEmpty() &&
            isSingle &&
            others.size == 1 &&
            !hasOtherNumber(entryTitle, items.first(), others.first())
        ) {
            return mapOf(items.first().id to others.first().id)
        }
        return matches
    }

    /**
     * Torrent extensions number the files of every torrent from 1, so the number has to be read from the names.
     *
     * @param isSingle whether it's the only episode or chapter of the entry.
     */
    fun getNumber(entryTitle: String, item: Item, isSingle: Boolean): Double? {
        val isRelease = ReleaseName.isRelease(item.name)
        if (isRelease) {
            ReleaseName.parseEpisodeNumber(item.name)?.let { return it }
        }
        if (isSingle && ReleaseName.isRelease(entryTitle)) {
            return ReleaseName.parseEpisodeNumber(entryTitle)
        }
        return item.number.takeIf { it >= 0 && !isRelease }
    }

    private fun hasOtherNumber(entryTitle: String, item: Item, other: Item): Boolean {
        val number = getNumber(entryTitle, item, true) ?: return false
        return other.number >= 0 && number.toKey() != other.number.toKey()
    }

    // Sources use floats, so 10.1 can be 10.100000381
    private fun Double.toKey(): Long = (this * 1000).roundToLong()
}
