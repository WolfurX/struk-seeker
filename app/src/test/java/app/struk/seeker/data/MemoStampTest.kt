package app.struk.seeker.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MemoStampTest {
    /** The message of struk's own mainnet anchor for result 2b7c3f437b71 (signature 3Z7EhKun...), fetched with getTransaction. */
    private val onChain = "0100010254da8b736561d6ac0f20a2768e92898ac74e12abfeb96fede2ef1def90bdeb1b054a535a992921064d24e87160da387c7c35b5ddbc92bb81e41fa8404105448d150707e36cc3d25f2f2bd54ed9e88bf3c3e87a2c1236eba56d8298aa504345fa01010049737472756b3a76313a32623763336634333762373166313530386533613737373536346234633062343735336533373766613166643762636230653634333639323962336664306335"

    private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun rebuildsTheServersAnchorMessageByteForByte() {
        val message = MemoStamp.message(
            payer = Base58.decode("6iEXfUYoumim6yKHZpuDMvyeZWbsH6gWTaEjonDwQwpe"),
            blockhash = Base58.decode("2R5nE3jNBBz2h7fcYrEBVGY4HhWNVkm8vA4uYR8yCNTB"),
            memo = MemoStamp.memo("2b7c3f437b71f1508e3a777564b4c0b4753e377fa1fd7bcb0e6436929b3fd0c5"),
        )
        assertArrayEquals(onChain.unhex(), message)
    }

    @Test
    fun unsignedTransactionLeavesOneEmptySignature() {
        val tx = MemoStamp.unsigned(byteArrayOf(9, 9))
        assertEquals(1 + 64 + 2, tx.size)
        assertEquals(1, tx[0].toInt())
        assertArrayEquals(ByteArray(64), tx.copyOfRange(1, 65))
    }

    @Test
    fun base58KeepsLeadingZeros() {
        assertArrayEquals(ByteArray(32), Base58.decode("1".repeat(32)))
        assertEquals("1".repeat(32), Base58.encode(ByteArray(32)))
        assertEquals("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr", Base58.encode(Base58.decode("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr")))
    }
}
