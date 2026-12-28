package com.wiredog.authenticator.core

/**
 * The one merge engine. `sync` combines two copies of the same list; `add` brings codes in from a backup, a
 * transfer or another app without ever changing or removing one already on the device.
 */
object Merge {
    const val TRASH_DAYS = 30

    /** Combines two copies of one list. The result is the same whichever side is given first. */
    fun sync(a: List<Entry>, b: List<Entry>): List<Entry> {
        val byId = LinkedHashMap<String, Entry>()
        for (entry in a + b) byId[entry.id] = byId[entry.id]?.let { winner(it, entry) } ?: entry
        return byId.values.sortedWith(order)
    }

    /**
     * Higher revision, then later change, then install ID. The last step only matters for records made in the same
     * millisecond, and compares the whole record so both sides still agree.
     */
    internal fun winner(a: Entry, b: Entry): Entry {
        if (a.revision != b.revision) return if (a.revision > b.revision) a else b
        if (a.modified != b.modified) return if (a.modified > b.modified) a else b
        if (a.origin != b.origin) return if (a.origin > b.origin) a else b
        val left = canonicalJson(a.toJson())
        val right = canonicalJson(b.toJson())
        for (i in 0 until minOf(left.size, right.size)) {
            if (left[i] != right[i]) return if ((left[i].toInt() and 0xFF) < (right[i].toInt() and 0xFF)) b else a
        }
        return if (left.size < right.size) b else a
    }

    /** The user's own order: position, then when it was added. */
    val order: Comparator<Entry> = compareBy<Entry> { it.position }.thenBy { it.created }.thenBy { it.id }

    class Move(val id: String, val position: Double)

    /**
     * A drag in a list that shows pinned codes first. `destination` is the place to insert before, counted before
     * the move. A code can't leave its own group, pinned or not, and only the moved code gets a new position.
     */
    fun move(list: List<Entry>, source: Int, destination: Int): Move? {
        val moved = list.getOrNull(source) ?: return null
        val group = list.filter { it.pinned == moved.pinned }
        val start = if (moved.pinned) 0 else list.count { it.pinned }
        val from = source - start
        val to = (destination - start).coerceIn(0, group.size)
        // Dropping a code just before or just after itself changes nothing.
        if (to == from || to == from + 1) return null
        val before = if (to > 0) group[to - 1].position else null
        val after = if (to < group.size) group[to].position else null
        return when {
            before != null && after != null -> Move(moved.id, (before + after) / 2)
            before != null -> Move(moved.id, before + 1)
            after != null -> Move(moved.id, after - 1)
            else -> null
        }
    }

    /** `records` is the whole list after adding. */
    class Addition(val records: List<Entry>, val added: List<Entry>, val alreadyHere: List<Entry>)

    fun add(incoming: List<Entry>, existing: List<Entry>, install: String, now: Long = System.currentTimeMillis()): Addition {
        val records = existing.toMutableList()
        val added = mutableListOf<Entry>()
        val alreadyHere = mutableListOf<Entry>()
        var next = (existing.maxOfOrNull { it.position } ?: 0.0) + 1

        // Looked up by hand, because a restore can bring thousands of records.
        val indexById = HashMap<String, Int>()
        records.forEachIndexed { i, e -> indexById.putIfAbsent(e.id, i) }
        val liveByIdentity = HashMap<String, Int>()
        records.forEachIndexed { i, e -> if (e.isLive) liveByIdentity.putIfAbsent(e.codeIdentity, i) }

        fun append(entry: Entry) {
            records.add(entry)
            indexById.putIfAbsent(entry.id, records.lastIndex)
            if (entry.isLive) liveByIdentity.putIfAbsent(entry.codeIdentity, records.lastIndex)
        }

        for (item in incoming.sortedWith(order)) {
            var entry = item
            if (!entry.isLive) {
                // Trash and deletion records travel with a restore, but never touch an ID that is already here.
                if (entry.id !in indexById) append(entry)
                continue
            }
            val same = liveByIdentity[entry.codeIdentity]
            if (same != null) {
                alreadyHere.add(records[same])
                continue
            }
            val trashedIndex = records.indexOfFirst { !it.purged && it.trashed != null && it.codeIdentity == entry.codeIdentity }
            if (trashedIndex >= 0) {
                records[trashedIndex] = records[trashedIndex].copy(trashed = null).touched(install, now)
                liveByIdentity[entry.codeIdentity] = trashedIndex
                added.add(records[trashedIndex])
                continue
            }
            entry = entry.copy(position = next)
            next += 1
            val i = indexById[entry.id]
            if (i != null) {
                if (records[i].isLive) {
                    // Same ID but different codes: keep both.
                    entry = entry.copy(id = newId())
                    append(entry)
                } else {
                    // Deleted here earlier. Bringing it in again is a new change that outranks the deletion.
                    entry = entry.copy(revision = records[i].revision).touched(install, now)
                    records[i] = entry
                    liveByIdentity[entry.codeIdentity] = i
                }
            } else {
                append(entry)
            }
            added.add(entry)
        }
        return Addition(records, added, alreadyHere)
    }

    /** Deletes for good what has been in Trash for 30 days. */
    fun expireTrash(records: List<Entry>, install: String, now: Long = System.currentTimeMillis()): List<Entry> =
        records.map { entry ->
            val trashed = entry.trashed
            if (entry.purged || trashed == null || daysLeft(trashed, now) > 0) entry else entry.purged(install, now)
        }

    fun daysLeft(trashed: Long, now: Long = System.currentTimeMillis()): Int =
        TRASH_DAYS - (maxOf(0L, now - trashed) / 86_400_000L).coerceAtMost(100_000).toInt()
}
