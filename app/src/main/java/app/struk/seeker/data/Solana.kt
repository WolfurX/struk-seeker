package app.struk.seeker.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger

/** Base58 as Solana writes addresses, blockhashes and signatures. */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val FIFTY_EIGHT = BigInteger.valueOf(58)

    fun encode(bytes: ByteArray): String {
        val zeros = bytes.takeWhile { it == 0.toByte() }.size
        var n = BigInteger(1, bytes)
        val out = StringBuilder()
        while (n.signum() > 0) {
            val (q, r) = n.divideAndRemainder(FIFTY_EIGHT)
            out.append(ALPHABET[r.toInt()])
            n = q
        }
        repeat(zeros) { out.append('1') }
        return out.reverse().toString()
    }

    fun decode(text: String): ByteArray {
        var n = BigInteger.ZERO
        for (ch in text) {
            val digit = ALPHABET.indexOf(ch)
            require(digit >= 0) { "not base58" }
            n = n.multiply(FIFTY_EIGHT).add(BigInteger.valueOf(digit.toLong()))
        }
        val zeros = text.takeWhile { it == '1' }.length
        val body = n.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return ByteArray(zeros) + body
    }
}

/**
 * The user's own stamp: the transaction struk's server sends for every result (`anchor.rs`,
 * `memo_message`), with the user's wallet as the fee payer. A legacy transaction, one signer, the
 * SPL Memo program as the only other account, one instruction with no accounts and the memo as data.
 */
object MemoStamp {
    const val MEMO_PROGRAM = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr"
    const val FEE_SOL = "0.000005"

    fun memo(hash: String) = "struk:v1:$hash"

    /** The unsigned message. */
    fun message(payer: ByteArray, blockhash: ByteArray, memo: String): ByteArray {
        require(payer.size == 32 && blockhash.size == 32)
        val data = memo.toByteArray(Charsets.UTF_8)
        // Header: one signer, no read-only signers, one read-only non-signer (the program); two keys.
        return byteArrayOf(1, 0, 1, 2) + payer + Base58.decode(MEMO_PROGRAM) + blockhash +
            // One instruction: the program at index 1, no accounts, the memo as data.
            byteArrayOf(1, 1, 0) + shortLength(data.size) + data
    }

    /** The transaction as a wallet takes it for signing: one empty signature, then the message. */
    fun unsigned(message: ByteArray): ByteArray = byteArrayOf(1) + ByteArray(64) + message

    /** Solana's compact-u16. */
    private fun shortLength(length: Int): ByteArray {
        var rest = length
        val out = ArrayList<Byte>()
        while (true) {
            val low = rest and 0x7f
            rest = rest shr 7
            if (rest == 0) {
                out.add(low.toByte())
                return out.toByteArray()
            }
            out.add((low or 0x80).toByte())
        }
    }
}

/** A blockhash and how long a transaction built on it can still land. */
data class Blockhash(val hash: String, val lastValidBlockHeight: Long, val slot: Long)

/** A transaction as the cluster reports it at `confirmed` or later. */
data class Landed(val signature: String, val slot: Long, val failed: Boolean)

/** The mainnet reads a stamp needs. Each call blocks and throws when the RPC does not answer. */
object StampRpc {
    fun latestBlockhash(): Blockhash {
        val result = SeekerRpc.answer("getLatestBlockhash", JSONArray().put(JSONObject().put("commitment", "confirmed"))).getJSONObject("result")
        val value = result.getJSONObject("value")
        return Blockhash(value.getString("blockhash"), value.getLong("lastValidBlockHeight"), result.getJSONObject("context").getLong("slot"))
    }

    fun blockHeight(): Long = SeekerRpc.answer("getBlockHeight", JSONArray().put(JSONObject().put("commitment", "confirmed"))).getLong("result")

    /** Null while the cluster has not confirmed the signature (or never saw it). */
    fun status(signature: String): Landed? {
        val params = JSONArray().put(JSONArray().put(signature)).put(JSONObject().put("searchTransactionHistory", true))
        val status = SeekerRpc.answer("getSignatureStatuses", params).getJSONObject("result").getJSONArray("value").optJSONObject(0) ?: return null
        if (status.optString("confirmationStatus") == "processed") return null
        return Landed(signature, status.optLong("slot"), failed = !status.isNull("err"))
    }

    /**
     * The wallet's own transaction carrying `memo`, if one of its last ten succeeded with it. The
     * RPC lists each transaction's memo ("[73] struk:v1:..."), so one call answers.
     */
    fun findMemo(address: String, memo: String): Landed? {
        val params = JSONArray().put(address).put(JSONObject().put("limit", 10).put("commitment", "confirmed"))
        val list = SeekerRpc.answer("getSignaturesForAddress", params).getJSONArray("result")
        for (i in 0 until list.length()) {
            val tx = list.getJSONObject(i)
            if (tx.isNull("err") && tx.optString("memo").endsWith(memo)) return Landed(tx.getString("signature"), tx.optLong("slot"), failed = false)
        }
        return null
    }
}
