package app.struk.seeker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.currentCoroutineContext

/** Why a check or a fetch did not give a receipt. The screen turns each into one plain line. */
sealed interface Refusal {
    data class RateCaller(val minutes: Int) : Refusal
    data object DailyCap : Refusal
    data object NoToken : Refusal
    data object TooLong : Refusal
    data object NoText : Refusal
    data object OnlyTelegram : Refusal
    data object TelegramMissing : Refusal
    data object TelegramEdited : Refusal
    data class Server(val status: Int) : Refusal
    data object Offline : Refusal
    data object Timeout : Refusal
    data object ReceiptMissing : Refusal
    data object ReceiptOffline : Refusal

    /** A reason the app has no line of its own for, in the server's words. */
    data class Other(val reason: String) : Refusal
}

class Refused(val refusal: Refusal) : Exception()

/** struk's public server. No key ships in the app; the server holds the data keys. */
object StrukApi {
    const val ORIGIN = "https://struk-3ui.pages.dev"

    /** The result behind "See an example", the same one the site's form links to. */
    const val EXAMPLE_ID = "61363fe46d87"

    fun receiptUrl(id: String) = "$ORIGIN/r/$id.html"

    /** The 12-character id in a receipt link or path: `/r/<id>`, `/r/<id>.html`, `/r/<id>.json`. */
    fun receiptId(path: String?): String? =
        path?.let { Regex("^/r/([0-9a-f]{12})(\\.html|\\.json)?/?$").find(it) }?.groupValues?.get(1)

    /**
     * `POST /check` with the box's text. The server answers 303 to the receipt (new or already on the ledger); anything
     * else is its web page with one reason line. Returns the receipt id.
     */
    suspend fun check(text: String): String = withContext(Dispatchers.IO) {
        // One box, as on the site: a t.me link alone in the text counts as the link.
        val form = "text=${enc(text)}".toByteArray()
        val conn = open("$ORIGIN/check")
        try {
            conn.requestMethod = "POST"
            conn.instanceFollowRedirects = false
            conn.doOutput = true
            conn.readTimeout = 60_000
            conn.setRequestProperty("content-type", "application/x-www-form-urlencoded")
            conn.setFixedLengthStreamingMode(form.size)
            conn.outputStream.use { it.write(form) }
            val status = conn.responseCode
            if (status == 303 || status == 302) {
                val id = receiptId(conn.getHeaderField("location")?.let { runCatching { URL(URL(ORIGIN), it).path }.getOrNull() })
                return@withContext id ?: throw Refused(Refusal.Server(status))
            }
            val page = (conn.errorStream ?: conn.inputStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            throw Refused(refusal(status, alertLine(page)))
        } catch (e: SocketTimeoutException) {
            throw Refused(Refusal.Timeout)
        } catch (e: IOException) {
            throw Refused(Refusal.Offline)
        } finally {
            conn.disconnect()
        }
    }

    /** `GET /r/<id>.json` */
    suspend fun receipt(id: String): Entry = withContext(Dispatchers.IO) {
        val conn = open("$ORIGIN/r/$id.json")
        try {
            conn.readTimeout = 20_000
            when (val status = conn.responseCode) {
                200 -> parseEntry(conn.inputStream.bufferedReader().use { it.readText() })
                404 -> throw Refused(Refusal.ReceiptMissing)
                else -> throw Refused(Refusal.Server(status))
            }
        } catch (e: IOException) {
            throw Refused(Refusal.ReceiptOffline)
        } catch (e: org.json.JSONException) {
            throw Refused(Refusal.Server(200))
        } finally {
            conn.disconnect()
        }
    }

    /** A blocking socket does not hear a cancelled coroutine, so cancelling closes it. */
    private suspend fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.setRequestProperty("accept", "application/json, text/html")
        currentCoroutineContext()[Job]?.invokeOnCompletion { cause -> if (cause != null) conn.disconnect() }
        return conn
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** The reason line of the server's page: `<p class="alert" role="alert">Could not check this pitch: …</p>`. */
    fun alertLine(page: String): String? =
        Regex("<p class=\"alert\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL).find(page)?.groupValues?.get(1)
            ?.let(::unescape)?.replaceFirst(Regex("^\\s*Could not check this \\w+:"), "")?.trim()?.takeIf { it.isNotEmpty() }

    /** Maps the server's status and reason (wording in struk's `main.rs`, `limits.rs`, `feed.rs`) to a refusal. */
    fun refusal(status: Int, reason: String?): Refusal {
        val r = reason.orEmpty()
        return when {
            status == 429 && "in 10 minutes" in r -> Refusal.RateCaller(Regex("try again in (\\d+) min").find(r)?.groupValues?.get(1)?.toIntOrNull() ?: 10)
            status == 429 -> Refusal.DailyCap
            "Solana token address" in r -> Refusal.NoToken
            "longer than 6,000" in r -> Refusal.TooLong
            "paste a t.me link" in r || "paste the pitch text" in r -> Refusal.NoText
            "only Telegram post links" in r -> Refusal.OnlyTelegram
            "Telegram shows no text message" in r -> Refusal.TelegramMissing
            "edited after it was posted" in r -> Refusal.TelegramEdited
            status == 422 && r.isNotEmpty() -> Refusal.Other(r.replace("Coingecko", "CoinGecko").trimEnd('.'))
            else -> Refusal.Server(status)
        }
    }
}
