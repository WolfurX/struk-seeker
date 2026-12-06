package app.struk.seeker.data

import org.json.JSONArray
import org.json.JSONObject

/** A receipt as the server files it: `GET /r/<id>.json`. Only what the app shows is read. */
data class Entry(
    val id: String,
    val hash: String,
    val receipt: Receipt,
    val anchor: Anchor?,
    val followups: List<Followup>,
    /** Finding kind to the note of the correction that withdrew it. */
    val corrections: Map<String, String>,
    /** The JSON as served, kept so the file on disk is the server's own. */
    val raw: String,
)

data class Receipt(
    val token: Token,
    val post: Post,
    val checkedTs: Long,
    val atPostFdv: Double?,
    val findings: List<Finding>,
    val solana: SolanaRead?,
    val sameSymbolCount: Int,
    val sameSymbol: List<Namesake>,
    val sources: List<Source>,
    val textSha256: String,
)

/** Another Solana token trading under the same symbol. */
data class Namesake(val fdvUsd: Double?, val firstPoolAt: String, val mint: String)

/** One CoinGecko API call behind the result. */
data class Source(val path: String, val fetchedTs: Long)

data class Token(val symbol: String, val name: String, val mint: String, val supply: Double?)

data class Post(val source: String, val author: String, val url: String, val postedTs: Long)

data class Finding(
    val kind: String,
    val quote: String,
    val claimed: Double?,
    val low: Double?,
    val high: Double?,
    val basis: String,
    val lagS: Long?,
    val verdict: Verdict,
) {
    val isFlag get() = kind.endsWith("_revoked")
}

enum class Verdict { Matches, Off, FarOff, Unverifiable }

data class SolanaRead(
    val mintAuthority: String?,
    val freezeAuthority: String?,
    val supply: Double?,
    val program: String,
    val slot: Long,
)

data class Followup(val afterS: Long, val fdvUsd: Double?, val changePct: Double?, val lastTradeTs: Long?, val checkedTs: Long)

data class Anchor(val cluster: String, val signature: String, val slot: Long)

/** The times a receipt is followed up, in seconds after the post (the server's FOLLOW_AFTER_S). */
val FOLLOW_AFTER_S = listOf(3_600L, 86_400L, 604_800L)

/** A row of "Your receipts". */
data class Summary(val id: String, val symbol: String, val name: String, val worst: Verdict?, val checkedAtMs: Long)

fun Entry.symbolShown() = "$" + receipt.token.symbol.trimStart('$').ifEmpty { "?" }

/** The verdict a list row carries: the worst one still standing. */
fun Entry.worstVerdict(): Verdict? = receipt.findings
    .filter { it.kind !in corrections }
    .map { it.verdict }
    .minByOrNull { listOf(Verdict.FarOff, Verdict.Off, Verdict.Unverifiable, Verdict.Matches).indexOf(it) }

fun Entry.summary(checkedAtMs: Long) = Summary(id, symbolShown(), receipt.token.name, worstVerdict(), checkedAtMs)

/**
 * A same-symbol token is worth a line only when it looks like the original being copied: over ten
 * times larger and trading more than 30 days before the post (the site's `copied_namesake`).
 */
fun Entry.copiedNamesake(): Namesake? {
    val ours = receipt.atPostFdv ?: return null
    val n = receipt.sameSymbol.firstOrNull() ?: return null
    val fdv = n.fdvUsd ?: return null
    val first = runCatching { java.time.Instant.parse(n.firstPoolAt).epochSecond }.getOrNull() ?: return null
    return n.takeIf { fdv > 10.0 * ours && receipt.post.postedTs - first > 30 * 86_400 }
}

/** True while the server may still add to this receipt: no fingerprint yet, or a follow-up come due. */
fun Entry.mayHaveGrown(nowS: Long): Boolean {
    if (anchor == null) return true
    if (receipt.atPostFdv == null) return false
    return FOLLOW_AFTER_S.any { after -> nowS >= receipt.post.postedTs + after && followups.none { it.afterS == after } }
}

fun parseEntry(raw: String): Entry {
    val o = JSONObject(raw)
    val r = o.getJSONObject("receipt")
    val hash = o.optString("hash")
    val token = r.optJSONObject("token") ?: JSONObject()
    val post = r.optJSONObject("post") ?: JSONObject()
    return Entry(
        id = hash.take(12),
        hash = hash,
        receipt = Receipt(
            token = Token(token.str("symbol"), token.str("name"), token.str("mint"), token.num("supply")),
            post = Post(post.str("source"), post.str("author"), post.str("url"), post.optLong("posted_ts")),
            checkedTs = r.optLong("checked_ts"),
            atPostFdv = r.optJSONObject("at_post")?.num("fdv_usd"),
            findings = r.optJSONArray("findings").objects().map { f ->
                val observed = f.optJSONObject("observed")
                Finding(
                    kind = f.str("kind"),
                    quote = unescape(f.str("quote")),
                    claimed = f.num("claimed"),
                    low = observed?.num("low"),
                    high = observed?.num("high"),
                    basis = f.str("basis"),
                    lagS = if (f.isNull("lag_s")) null else f.optLong("lag_s"),
                    verdict = when (f.str("verdict")) {
                        "matches" -> Verdict.Matches
                        "off" -> Verdict.Off
                        "far_off" -> Verdict.FarOff
                        else -> Verdict.Unverifiable
                    },
                )
            },
            solana = r.optJSONObject("solana")?.let { s ->
                SolanaRead(
                    mintAuthority = s.str("mint_authority").ifEmpty { null },
                    freezeAuthority = s.str("freeze_authority").ifEmpty { null },
                    supply = s.num("supply"),
                    program = s.str("program"),
                    slot = s.optLong("slot"),
                )
            },
            sameSymbolCount = r.optJSONObject("same_symbol")?.optInt("count") ?: 0,
            sameSymbol = r.optJSONObject("same_symbol")?.optJSONArray("largest").objects().map { Namesake(it.num("fdv_usd"), it.str("first_pool_at"), it.str("mint")) },
            sources = r.optJSONArray("sources").objects().map { Source(it.str("path"), it.optLong("fetched_ts")) },
            textSha256 = r.str("text_sha256"),
        ),
        anchor = o.optJSONObject("anchor")?.takeIf { it.str("signature").isNotEmpty() }?.let {
            Anchor(it.str("cluster").ifEmpty { "mainnet-beta" }, it.str("signature"), it.optLong("slot"))
        },
        followups = o.optJSONArray("followups").objects().map {
            Followup(it.optLong("after_s"), it.num("fdv_usd"), it.num("change_pct"), if (it.isNull("last_trade_ts")) null else it.optLong("last_trade_ts"), it.optLong("checked_ts"))
        },
        corrections = o.optJSONArray("corrections").objects().associate { it.str("kind") to it.str("note") },
        raw = raw,
    )
}

private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)

private fun JSONObject.num(key: String): Double? = if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Some sources hand over text with HTML entities already in it (the server's `feed::unescape`). */
fun unescape(s: String): String = s
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&amp;", "&")
