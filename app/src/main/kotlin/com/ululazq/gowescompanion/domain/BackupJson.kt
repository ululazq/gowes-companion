package com.ululazq.gowescompanion.domain

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Isi sel hanya null, Long, Double, atau String, sama seperti yang disimpan SQLite. */
class BackupTable(val columns: List<String>, val rows: List<List<Any?>>)

class Backup(val schema: Int, val createdAt: Long, val settings: Map<String, Any>, val tables: Map<String, BackupTable>) {
    fun count(table: String): Int = tables[table]?.rows?.size ?: 0
}

object BackupJson {
    private const val APP = "gowes-companion"
    private const val KIND = "cadangan"

    fun write(backup: Backup): String = JSONObject()
        .put("app", APP)
        .put("jenis", KIND)
        .put("skema", backup.schema)
        .put("dibuat", backup.createdAt)
        .put("pengaturan", JSONObject().apply { backup.settings.forEach { (name, value) -> put(name, typed(value)) } })
        .put("tabel", JSONObject().apply { backup.tables.forEach { (name, table) -> put(name, write(table)) } })
        .toString()

    /** Null berarti bukan file cadangan app ini, atau isinya terpotong. */
    fun read(text: String): Backup? = try {
        val root = JSONObject(text)
        if (root.optString("app") != APP || root.optString("jenis") != KIND) null
        else Backup(
            schema = root.getInt("skema"),
            createdAt = root.getLong("dibuat"),
            settings = root.getJSONObject("pengaturan").let { all -> all.keys().asSequence().associateWith { untyped(all.getJSONObject(it)) } },
            tables = root.getJSONObject("tabel").let { all -> all.keys().asSequence().associateWith { readTable(all.getJSONObject(it)) } },
        )
    } catch (_: JSONException) {
        null
    }

    private fun write(table: BackupTable) = JSONObject()
        .put("kolom", JSONArray(table.columns))
        .put("baris", JSONArray().apply { table.rows.forEach { row -> put(JSONArray().apply { row.forEach { put(it ?: JSONObject.NULL) } }) } })

    private fun readTable(json: JSONObject): BackupTable {
        val columns = json.getJSONArray("kolom")
        val rows = json.getJSONArray("baris")
        return BackupTable(
            columns = List(columns.length(), columns::getString),
            rows = List(rows.length()) { i ->
                val row = rows.getJSONArray(i)
                if (row.length() != columns.length()) throw JSONException("Jumlah kolom tidak sama")
                List(row.length()) { cell(row.get(it)) }
            },
        )
    }

    private fun cell(value: Any): Any? = when (value) {
        JSONObject.NULL -> null
        is String -> value
        is Int, is Long -> (value as Number).toLong()
        is Number -> value.toDouble()
        else -> throw JSONException("Isi sel tidak dikenal")
    }

    /** JSON tidak membedakan 19 dan 19.0, padahal DataStore menyimpan keduanya sebagai tipe berbeda. */
    private fun typed(value: Any): JSONObject {
        val type = when (value) {
            is Boolean -> "boolean"
            is Int -> "int"
            is Long -> "long"
            is Double -> "double"
            is String -> "string"
            else -> throw IllegalArgumentException("Tipe pengaturan tidak dikenal")
        }
        return JSONObject().put("tipe", type).put("isi", value)
    }

    private fun untyped(json: JSONObject): Any = when (json.getString("tipe")) {
        "boolean" -> json.getBoolean("isi")
        "int" -> json.getInt("isi")
        "long" -> json.getLong("isi")
        "double" -> json.getDouble("isi")
        "string" -> json.getString("isi")
        else -> throw JSONException("Tipe pengaturan tidak dikenal")
    }
}
