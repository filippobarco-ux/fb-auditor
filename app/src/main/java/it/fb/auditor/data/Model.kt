// FB Auditor (FBAu) - Free Basic Auditor
// Copyright (C) 2026 Filippo Barco
// SPDX-License-Identifier: GPL-3.0-or-later
package it.fb.auditor.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ISO-8601 date/time with offset, e.g. 2026-12-16T10:42:13+01:00 */
object Iso {
    private const val PATTERN = "yyyy-MM-dd'T'HH:mm:ssXXX"
    fun format(ms: Long): String = SimpleDateFormat(PATTERN, Locale.US).format(Date(ms))
    fun parse(s: String?): Long? = try {
        if (s.isNullOrEmpty()) null else SimpleDateFormat(PATTERN, Locale.US).parse(s)?.time
    } catch (e: Exception) {
        null
    }
}

/** File names: aa-mm-gg_hh-mm-ss_F01.jpg / aa-mm-gg_hh-mm-ss_V01.mp4 */
object FileNames {
    private fun stamp(ts: Long) = SimpleDateFormat("yy-MM-dd_HH-mm-ss", Locale.US).format(Date(ts))
    fun photo(ts: Long, n: Int) = stamp(ts) + String.format(Locale.US, "_F%02d.jpg", n)
    fun video(ts: Long, n: Int) = stamp(ts) + String.format(Locale.US, "_V%02d.mp4", n)
    val PHOTO_REGEX = Regex("""^\d{2}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2}_F(\d+)\.jpg$""")
}

private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)
private fun nul(v: Any?): Any = v ?: JSONObject.NULL

data class GeoPoint(val lat: Double, val lon: Double, val accuracyM: Float, val timeMs: Long) {
    fun toJson(): JSONObject = JSONObject()
        .put("lat", lat)
        .put("lon", lon)
        .put("acc_m", accuracyM.toDouble())
        .put("ora", Iso.format(timeMs))

    companion object {
        fun fromJson(o: JSONObject?): GeoPoint? = o?.let {
            GeoPoint(
                it.getDouble("lat"),
                it.getDouble("lon"),
                it.optDouble("acc_m", 0.0).toFloat(),
                Iso.parse(it.str("ora")) ?: 0L
            )
        }
    }
}

data class Room(val id: String, val name: String, val order: Int) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("nome", name).put("ordine", order)

    companion object {
        fun fromJson(o: JSONObject) = Room(o.getString("id"), o.optString("nome"), o.optInt("ordine"))
    }
}

data class Group(val id: String, val caption: String = "") {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("didascalia", caption)

    companion object {
        fun fromJson(o: JSONObject) = Group(o.getString("id"), o.optString("didascalia"))
    }
}

data class Item(
    val id: String,
    val type: String,               // "foto" | "video"
    val number: Int,                // never reused, never renumbered
    val file: String,               // relative to the survey folder, e.g. media/26-12-16_10-42-13_F01.jpg
    val annotated: String? = null,  // annotated copy (_ann), from M2
    val room: String? = null,
    val group: String? = null,
    val caption: String = "",
    val videoName: String? = null,
    val timeMs: Long,
    val gps: GeoPoint? = null,
    val order: Int,
    val inReport: Boolean = true
) {
    fun label(): String = String.format(Locale.US, if (type == "video") "V%02d" else "F%02d", number)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("tipo", type)
        .put("numero", number)
        .put("file", file)
        .put("annotata", nul(annotated))
        .put("ambiente", nul(room))
        .put("gruppo", nul(group))
        .put("didascalia", caption)
        .put("nome_video", nul(videoName))
        .put("ora", Iso.format(timeMs))
        .put("gps", nul(gps?.toJson()))
        .put("ordine", order)
        .put("nel_report", inReport)

    companion object {
        fun fromJson(o: JSONObject) = Item(
            id = o.getString("id"),
            type = o.optString("tipo", "foto"),
            number = o.optInt("numero"),
            file = o.getString("file"),
            annotated = o.str("annotata"),
            room = o.str("ambiente"),
            group = o.str("gruppo"),
            caption = o.str("didascalia") ?: "",
            videoName = o.str("nome_video"),
            timeMs = Iso.parse(o.str("ora")) ?: 0L,
            gps = GeoPoint.fromJson(o.optJSONObject("gps")),
            order = o.optInt("ordine"),
            inReport = o.optBoolean("nel_report", true)
        )
    }
}

data class Survey(
    val schema: Int = 1,
    val id: String,
    val title: String,
    val client: String? = null,
    val site: String? = null,
    val technician: String? = null,
    val startMs: Long,
    val position: GeoPoint? = null,
    val positionStatus: String? = null,   // "gps" | "ultima_nota" | "non_disponibile"
    val lastShareMs: Long? = null,
    val rooms: List<Room> = emptyList(),
    val currentRoom: String? = null,
    val groups: List<Group> = emptyList(),
    val items: List<Item> = emptyList(),
    val nextPhoto: Int = 1,
    val nextVideo: Int = 1,
    val updatedMs: Long
) {
    fun photoCount() = items.count { it.type == "foto" }

    fun toJson(): JSONObject = JSONObject()
        .put("schema", schema)
        .put("id", id)
        .put("titolo", title)
        .put("cliente", nul(client))
        .put("sito", nul(site))
        .put("tecnico", nul(technician))
        .put("inizio", Iso.format(startMs))
        .put("posizione", nul(position?.toJson()))
        .put("stato_posizione", nul(positionStatus))
        .put("ultima_condivisione", nul(lastShareMs?.let { Iso.format(it) }))
        .put("ambienti", JSONArray(rooms.map { it.toJson() }))
        .put("ambiente_corrente", nul(currentRoom))
        .put("gruppi", JSONArray(groups.map { it.toJson() }))
        .put("elementi", JSONArray(items.map { it.toJson() }))
        .put("prossima_foto", nextPhoto)
        .put("prossimo_video", nextVideo)
        .put("aggiornato", Iso.format(updatedMs))

    companion object {
        fun fromJson(o: JSONObject): Survey {
            val roomsA = o.optJSONArray("ambienti") ?: JSONArray()
            val itemsA = o.optJSONArray("elementi") ?: JSONArray()
            val groupsA = o.optJSONArray("gruppi") ?: JSONArray()
            val start = Iso.parse(o.str("inizio")) ?: 0L
            return Survey(
                schema = o.optInt("schema", 1),
                id = o.getString("id"),
                title = o.optString("titolo"),
                client = o.str("cliente"),
                site = o.str("sito"),
                technician = o.str("tecnico"),
                startMs = start,
                position = GeoPoint.fromJson(o.optJSONObject("posizione")),
                positionStatus = o.str("stato_posizione"),
                lastShareMs = Iso.parse(o.str("ultima_condivisione")),
                rooms = (0 until roomsA.length()).map { Room.fromJson(roomsA.getJSONObject(it)) },
                currentRoom = o.str("ambiente_corrente"),
                groups = (0 until groupsA.length()).map { Group.fromJson(groupsA.getJSONObject(it)) },
                items = (0 until itemsA.length()).map { Item.fromJson(itemsA.getJSONObject(it)) },
                nextPhoto = o.optInt("prossima_foto", 1),
                nextVideo = o.optInt("prossimo_video", 1),
                updatedMs = Iso.parse(o.str("aggiornato")) ?: start
            )
        }
    }
}
