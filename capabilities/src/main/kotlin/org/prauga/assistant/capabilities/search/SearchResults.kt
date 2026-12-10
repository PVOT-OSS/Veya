// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.assistant.capabilities.search

internal object SearchResults {
    class Group(val name: String, val shown: List<SearchHit>, val more: Int)

    val BEST_FIRST: Comparator<SearchHit> =
        compareByDescending<SearchHit> { it.rank }.thenBy { it.excess }

    /**
     * Groups keep the order of [hits] when their best ranks tie, and each group's hits are best
     * first. Slots are dealt one per group in turn, so a strong group can't crowd out the others.
     */
    fun group(hits: List<SearchHit>, perGroup: Int, total: Int): List<Group> {
        val byGroup = LinkedHashMap<String, MutableList<SearchHit>>()
        for (hit in hits) byGroup.getOrPut(hit.group) { ArrayList() } += hit
        val groups =
            byGroup.values
                .map { list -> list.sortedWith(BEST_FIRST) }
                .sortedByDescending { it[0].rank }
        val counts = IntArray(groups.size)
        var left = total
        var round = 0
        while (left > 0 && round < perGroup) {
            var dealt = false
            for (i in groups.indices) {
                if (left == 0) break
                if (counts[i] < groups[i].size) {
                    counts[i]++
                    left--
                    dealt = true
                }
            }
            if (!dealt) break
            round++
        }
        return groups.indices
            .filter { counts[it] > 0 }
            .map { i ->
                val list = groups[i]
                Group(list[0].group, list.subList(0, counts[i]), list.size - counts[i])
            }
    }
}
