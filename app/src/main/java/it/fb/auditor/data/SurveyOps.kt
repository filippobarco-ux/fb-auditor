// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import java.util.Locale
import java.util.UUID

/**
 * A block is what the review list and the report show as one unit:
 * a single item, or a group of photos sharing one caption.
 */
data class Block(val key: String, val items: List<Item>, val group: Group?) {
    val caption: String get() = group?.caption ?: items.first().caption
    val order: Int get() = items.minOf { it.order }
    val inReport: Boolean get() = items.any { it.inReport }
    val firstTimeMs: Long get() = items.minOf { it.timeMs }
    val roomId: String? get() = items.first().room
    val isVideo: Boolean get() = items.first().type == ItemType.VIDEO
    val isNote: Boolean get() = items.first().type == ItemType.NOTE
    val imported: Boolean get() = items.any { it.imported }
    val flag: String? get() = items.first().flag
    val hasLevel: Boolean get() = items.any { it.level != null }

    /** Spirit level values of the block, in photo order ("+1,8°" or "+0,2° · −1,1° · –"); null if none was saved. */
    fun levelText(locale: Locale = Locale.getDefault()): String? {
        if (!hasLevel) return null
        return items.sortedBy { it.number }.joinToString(" · ") { it.level?.text(locale) ?: "–" }
    }

    /** "[+1,8°]" for the label in the report, "" if no level was saved. */
    fun levelTag(locale: Locale = Locale.getDefault()): String = levelText(locale)?.let { " [$it]" } ?: ""

    /** "F07" or "F07–F09" (or "F03, F07, F09" when not consecutive). */
    fun label(): String {
        if (items.size == 1) return items.first().label()
        val nums = items.map { it.number }.sorted()
        val consecutive = nums.zipWithNext().all { (a, b) -> b == a + 1 }
        val prefix = when (items.first().type) { ItemType.VIDEO -> "V"; ItemType.NOTE -> "N"; else -> "F" }
        return if (consecutive) String.format(Locale.US, "%s%02d–%s%02d", prefix, nums.first(), prefix, nums.last())
        else nums.joinToString(", ") { String.format(Locale.US, "%s%02d", prefix, it) }
    }
}

/** A file copied into the survey by the importer. */
data class Imported(val type: String, val number: Int, val relPath: String)

object SurveyOps {

    /** Removes the saved spirit level values of a block. */
    fun clearLevel(s: Survey, b: Block): Survey {
        val ids = b.items.map { it.id }.toSet()
        return s.copy(
            items = s.items.map { if (it.id in ids) it.copy(level = null) else it },
            updatedMs = System.currentTimeMillis()
        )
    }

    fun blocks(s: Survey): List<Block> {
        val byGroup = s.items.filter { it.group != null }.groupBy { it.group!! }
        val groupBlocks = s.groups.mapNotNull { g ->
            val members = byGroup[g.id]?.sortedBy { it.order }
            if (members.isNullOrEmpty()) null else Block("g:" + g.id, members, g)
        }
        val known = s.groups.map { it.id }.toSet()
        val singles = s.items.filter { it.group == null || it.group !in known }.map { Block("i:" + it.id, listOf(it), null) }
        val rank = s.rooms.associate { it.id to it.order }
        // rooms in their order (photos without a room first), then the order inside each room
        return (groupBlocks + singles).sortedWith(compareBy<Block>({ rank[it.roomId] ?: -1 }, { it.order }))
    }

    fun roomName(s: Survey, id: String?): String? = s.rooms.firstOrNull { it.id == id }?.name

    /** Rooms in display order. */
    fun rooms(s: Survey): List<Room> = s.rooms.sortedBy { it.order }

    /** Creates a room and makes it the current one: the next photos go there. */
    fun addRoom(s: Survey, name: String): Survey {
        val r = Room(UUID.randomUUID().toString(), name.trim(), (s.rooms.maxOfOrNull { it.order } ?: 0) + 1)
        return s.copy(rooms = s.rooms + r, currentRoom = r.id, updatedMs = now())
    }

    fun setCurrentRoom(s: Survey, id: String?): Survey = s.copy(currentRoom = id, updatedMs = now())

    fun renameRoom(s: Survey, id: String, name: String): Survey =
        s.copy(rooms = s.rooms.map { if (it.id == id) it.copy(name = name.trim()) else it }, updatedMs = now())

    fun moveRoom(s: Survey, id: String, delta: Int): Survey {
        val list = rooms(s).toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return s
        list.add(j, list.removeAt(i))
        return s.copy(rooms = list.mapIndexed { k, r -> r.copy(order = k + 1) }, updatedMs = now())
    }

    /** Deletes a room; its photos stay in the survey, without a room. */
    fun deleteRoom(s: Survey, id: String): Survey = normalize(
        s.copy(
            rooms = s.rooms.filter { it.id != id },
            currentRoom = if (s.currentRoom == id) null else s.currentRoom,
            items = s.items.map { if (it.room == id) it.copy(room = null) else it }
        )
    )

    /** Moves a photo or a whole group to another room (at the end of that room). */
    fun setBlockRoom(s: Survey, block: Block, roomId: String?): Survey {
        val ids = block.items.map { it.id }.toSet()
        var next = (s.items.maxOfOrNull { it.order } ?: 0)
        val moved = s.items.map { if (it.id in ids) it.copy(room = roomId, order = ++next) else it }
        return normalize(s.copy(items = moved))
    }

    /** Rewrites item orders so that blocks follow the given sequence and group members are contiguous. */
    fun applyOrder(s: Survey, sequence: List<Block>): Survey {
        val newOrder = HashMap<String, Int>()
        var n = 0
        for (b in sequence) for (it in b.items.sortedBy { it.order }) newOrder[it.id] = ++n
        return s.copy(items = s.items.map { it.copy(order = newOrder[it.id] ?: it.order) }, updatedMs = now())
    }

    fun normalize(s: Survey): Survey = applyOrder(s, blocks(s))

    /** Moves a block up/down inside its room. */
    fun move(s: Survey, key: String, delta: Int): Survey {
        val all = blocks(s)
        val b = all.firstOrNull { it.key == key } ?: return s
        val same = all.filter { it.roomId == b.roomId }.toMutableList()
        val i = same.indexOf(b)
        val j = i + delta
        if (i < 0 || j < 0 || j >= same.size) return s
        same.add(j, same.removeAt(i))
        val it2 = same.iterator()
        return applyOrder(s, all.map { if (it.roomId == b.roomId) it2.next() else it })
    }

    /** Groups the selected blocks into one group, placed where the first selected block was. */
    fun group(s: Survey, keys: Set<String>): Survey {
        val all = blocks(s)
        val selected = all.filter { it.key in keys && it.items.all { i -> i.type == ItemType.PHOTO } }
        val members = selected.flatMap { it.items }
        if (members.size < 2) return s
        val caption = selected.firstOrNull { it.caption.isNotBlank() }?.caption.orEmpty()
        val g = Group(UUID.randomUUID().toString(), caption)
        val oldGroups = selected.mapNotNull { it.group?.id }.toSet()
        val memberIds = members.map { it.id }.toSet()
        val room = selected.first().roomId
        val s2 = s.copy(
            groups = s.groups.filter { it.id !in oldGroups } + g,
            items = s.items.map { if (it.id in memberIds) it.copy(group = g.id, room = room) else it }
        )
        // keep position of the first selected block
        val selKeys = selected.map { it.key }.toSet()
        val firstIndex = all.indexOfFirst { it.key in selKeys }
        val rest = all.filter { it.key !in selKeys }.toMutableList()
        val newBlock = Block("g:" + g.id, members.sortedBy { it.order }.map { it.copy(group = g.id, room = room) }, g)
        rest.add(firstIndex.coerceAtMost(rest.size), newBlock)
        return applyOrder(s2, rest)
    }

    /** Dissolves a group: every photo gets back its own caption. */
    fun ungroup(s: Survey, groupId: String): Survey {
        val s2 = s.copy(
            groups = s.groups.filter { it.id != groupId },
            items = s.items.map { if (it.group == groupId) it.copy(group = null) else it }
        )
        return normalize(s2)
    }

    fun setCaption(s: Survey, block: Block, text: String): Survey {
        val g = block.group
        return if (g != null) {
            s.copy(groups = s.groups.map { if (it.id == g.id) it.copy(caption = text) else it }, updatedMs = now())
        } else {
            val id = block.items.first().id
            s.copy(items = s.items.map { if (it.id == id) it.copy(caption = text) else it }, updatedMs = now())
        }
    }

    fun setInReport(s: Survey, block: Block, value: Boolean): Survey {
        val ids = block.items.map { it.id }.toSet()
        return s.copy(items = s.items.map { if (it.id in ids) it.copy(inReport = value) else it }, updatedMs = now())
    }

    /** Removes an item from the survey (files are deleted by the caller). A group left with one photo is dissolved. */
    fun removeItem(s: Survey, itemId: String): Survey {
        val item = s.items.firstOrNull { it.id == itemId } ?: return s
        var s2 = s.copy(items = s.items.filter { it.id != itemId })
        val gid = item.group
        if (gid != null) {
            val left = s2.items.count { it.group == gid }
            if (left < 2) s2 = s2.copy(
                groups = s2.groups.filter { it.id != gid },
                items = s2.items.map { if (it.group == gid) it.copy(group = null) else it }
            )
        }
        return normalize(s2)
    }

    /** Segnalazione of a block (all its photos); null = none. */
    fun setFlag(s: Survey, block: Block, flag: String?): Survey {
        val ids = block.items.map { it.id }.toSet()
        return s.copy(items = s.items.map { if (it.id in ids) it.copy(flag = flag) else it }, updatedMs = now())
    }

    /** New free note (N01, N02…) at the end of the given room. */
    fun addNote(s: Survey, roomId: String?, text: String = ""): Pair<Survey, Item> {
        val t = now()
        val item = Item(
            id = UUID.randomUUID().toString(),
            type = ItemType.NOTE,
            number = s.nextNote,
            file = "",
            room = roomId,
            caption = text,
            timeMs = t,
            order = (s.items.maxOfOrNull { it.order } ?: 0) + 1
        )
        return normalize(s.copy(items = s.items + item, nextNote = s.nextNote + 1, updatedMs = t)) to item
    }

    /** Adds imported files (already copied into media/) at the end of the given room. */
    fun addImported(s: Survey, files: List<Imported>, roomId: String?): Survey {
        var order = s.items.maxOfOrNull { it.order } ?: 0
        val t = now()
        val added = files.map {
            Item(
                id = UUID.randomUUID().toString(), type = it.type, number = it.number, file = it.relPath,
                room = roomId, timeMs = t, order = ++order, imported = true
            )
        }
        return normalize(
            s.copy(
                items = s.items + added,
                nextPhoto = maxOf(s.nextPhoto, (added.filter { it.type == ItemType.PHOTO }.maxOfOrNull { it.number } ?: 0) + 1),
                nextVideo = maxOf(s.nextVideo, (added.filter { it.type == ItemType.VIDEO }.maxOfOrNull { it.number } ?: 0) + 1),
                updatedMs = t
            )
        )
    }

    fun setAnnotated(s: Survey, itemId: String, relPath: String?): Survey =
        s.copy(items = s.items.map { if (it.id == itemId) it.copy(annotated = relPath) else it }, updatedMs = now())

    fun markShared(s: Survey): Survey {
        val t = now()
        return s.copy(lastShareMs = t, updatedMs = t)
    }

    /** true if the survey changed after the last share/export of report or originals. */
    fun notShared(s: Survey): Boolean = s.lastShareMs == null || s.lastShareMs < s.updatedMs

    private fun now() = System.currentTimeMillis()
}
