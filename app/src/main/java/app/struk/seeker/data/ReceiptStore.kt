package app.struk.seeker.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Receipts on the phone: each one is the server's JSON in a file, and `checks.json` lists the ones
 * this user checked, with when. A receipt opened from a link is kept but not listed.
 */
class ReceiptStore(context: Context) {
    private val dir = File(context.filesDir, "receipts").apply { mkdirs() }
    private val checks = File(dir, "checks.json")

    @Synchronized
    fun save(entry: Entry) {
        File(dir, "${entry.id}.json").writeText(entry.raw)
    }

    @Synchronized
    fun load(id: String): Entry? {
        if (!ID.matches(id)) return null
        val file = File(dir, "$id.json")
        return if (file.exists()) runCatching { parseEntry(file.readText()) }.getOrNull() else null
    }

    /** Lists `entry` under "Your receipts", newest first; a repeat check moves it to the top. */
    @Synchronized
    fun markChecked(entry: Entry, atMs: Long) {
        save(entry)
        val kept = readChecks().filter { it.first != entry.id }
        val out = JSONArray()
        (listOf(entry.id to atMs) + kept).forEach { (id, at) -> out.put(JSONObject().put("id", id).put("at", at)) }
        checks.writeText(out.toString())
    }

    @Synchronized
    fun checked(): List<Summary> = readChecks().mapNotNull { (id, at) -> load(id)?.summary(at) }

    private fun readChecks(): List<Pair<String, Long>> {
        if (!checks.exists()) return emptyList()
        val list = runCatching { JSONArray(checks.readText()) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { it.optString("id") to it.optLong("at") } }
    }

    companion object {
        /** Receipts are addressed by their full 12-character id. */
        val ID = Regex("[0-9a-f]{12}")
    }
}
