package app.struk.seeker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL

/** What the Wallet screen reads about a Seeker owner, straight from Solana mainnet. */
data class SeekerFacts(val sgtHeld: Boolean, val skr: BigDecimal, val slot: Long)

/**
 * Seeker Genesis Token and SKR, by plain JSON-RPC against mainnet.
 *
 * SGT follows Solana Mobile's own check (`@solana-mobile/skr-genesis-token`): a token account with a
 * balance, whose mint is owned by Token-2022 and carries a `TokenGroupMember` extension for the SGT
 * group and a `MetadataPointer` to the same address. Names and metadata are not trusted.
 */
object SeekerRpc {
    const val ENDPOINT = "https://api.mainnet-beta.solana.com"
    const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val SGT_GROUP = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
    const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"

    suspend fun facts(owner: String): SeekerFacts = withContext(Dispatchers.IO) {
        val skrAccounts = call("getTokenAccountsByOwner", JSONArray().put(owner).put(JSONObject().put("mint", SKR_MINT)).put(parsed()))
        val skr = skrAccounts.values().fold(BigDecimal.ZERO) { sum, account ->
            sum + (account.tokenInfo()?.optJSONObject("tokenAmount")?.optString("uiAmountString")?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
        }
        val held = call("getTokenAccountsByOwner", JSONArray().put(owner).put(JSONObject().put("programId", TOKEN_2022)).put(parsed()))
        // Zero-balance accounts are what a wallet keeps after its SGT moved out.
        val mints = held.values().mapNotNull { account ->
            val info = account.tokenInfo() ?: return@mapNotNull null
            val amount = info.optJSONObject("tokenAmount") ?: return@mapNotNull null
            info.optString("mint").takeIf { amount.optString("amount") == "1" && amount.optInt("decimals") == 0 }
        }.distinct()
        val sgt = mints.chunked(100).any { batch ->
            call("getMultipleAccounts", JSONArray().put(JSONArray(batch)).put(parsed())).values().any(::isSgtMint)
        }
        SeekerFacts(sgt, skr, held.optJSONObject("context")?.optLong("slot") ?: 0L)
    }

    private fun isSgtMint(account: JSONObject): Boolean {
        if (account.optString("owner") != TOKEN_2022) return false
        val extensions = account.optJSONObject("data")?.optJSONObject("parsed")?.optJSONObject("info")?.optJSONArray("extensions") ?: return false
        val states = (0 until extensions.length()).mapNotNull { extensions.optJSONObject(it) }.associate { it.optString("extension") to it.optJSONObject("state") }
        return states["tokenGroupMember"]?.optString("group") == SGT_GROUP && states["metadataPointer"]?.optString("metadataAddress") == SGT_GROUP
    }

    private fun parsed() = JSONObject().put("encoding", "jsonParsed").put("commitment", "confirmed")

    private fun JSONObject.values(): List<JSONObject> =
        optJSONArray("value")?.let { v -> (0 until v.length()).mapNotNull { v.optJSONObject(it) } }.orEmpty()

    private fun JSONObject.tokenInfo(): JSONObject? =
        optJSONObject("account")?.optJSONObject("data")?.optJSONObject("parsed")?.optJSONObject("info")

    /** One JSON-RPC call; returns its `result` object. Anything else throws, and the screen offers "Read again". */
    private fun call(method: String, params: JSONArray): JSONObject =
        checkNotNull(answer(method, params).optJSONObject("result")) { "rpc result is not an object" }

    /** One JSON-RPC call; returns the whole answer once it carries a `result`. */
    internal fun answer(method: String, params: JSONArray): JSONObject {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString().toByteArray()
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.outputStream.use { it.write(body) }
            check(conn.responseCode == 200) { "rpc status ${conn.responseCode}" }
            val answer = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            check(answer.has("result")) { "rpc error ${answer.opt("error")}" }
            return answer
        } finally {
            conn.disconnect()
        }
    }
}
