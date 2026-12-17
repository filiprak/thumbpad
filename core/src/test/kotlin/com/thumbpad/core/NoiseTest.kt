package com.thumbpad.core

import com.thumbpad.core.crypto.CipherState
import com.thumbpad.core.crypto.CryptoException
import com.thumbpad.core.crypto.IkHandshake
import com.thumbpad.core.crypto.KeyPair
import com.thumbpad.core.crypto.hexToBytes
import com.thumbpad.core.crypto.toHex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Test vectors from cacophony (github.com/haskell-cryptography/cacophony, vectors/cacophony.txt). */
class NoiseTest {
    private val prologue = "4a6f686e2047616c74".hexToBytes()
    private val initStatic = KeyPair("e61ef9919cde45dd5f82166404bd08e38bceb5dfdfded0a34c8df7ed542214d1".hexToBytes())
    private val initEphemeral = KeyPair("893e28b9dc6ca8d611ab664754b8ceb7bac5117349a4439a6b0569da977c464a".hexToBytes())
    private val respStatic = KeyPair("4a3acbfdb163dec651dfa3194dece676d437029c62a408b4c5ea9114246e4893".hexToBytes())
    private val respEphemeral = KeyPair("bbdb4cdbd309f1a1f2e1456967fe288cadd6f712d65dc7b7793d5e63da6b375b".hexToBytes())
    private val payloads = listOf(
        "4c756477696720766f6e204d69736573", "4d757272617920526f746862617264", "462e20412e20486179656b",
        "4361726c204d656e676572", "4a65616e2d426170746973746520536179", "457567656e2042f6686d20766f6e2042617765726b",
    ).map { it.hexToBytes() }

    @Test
    fun `IK matches test vectors`() = check(
        psk = null,
        handshakeHash = "0b0f68fb0c27e03ce9b97565995ed4838cc0581b762ef72b062f6a546419fad7",
        ciphertexts = listOf(
            "ca35def5ae56cec33dc2036731ab14896bc4c75dbb07a61f879f8e3afa4c7944718da798efbcd91528520204f904b9bd6c7413dccdc214d951e15253e39987f18146e8cd0873654207148333479d4d16c289f0294b29960a72f48e0b7bba2e89083169825e59642148d492020664ccf7",
            "95ebc60d2b1fa672c1f46a8aa265ef51bfe38e7ccb39ec5be34069f1448088435361e70b2ed446e6c9ec387d1d6b3b840f194e373979d241b203c4acafccf5",
            "050e9f3c8fac16b68dbce8f8c4bfbf6617c897f9ada4aa29aa19c8",
            "344233a6cabb7141d80f3da2fedc311d9646bbb0f505afe403a667",
            "62cdeeb172ad7ade7aa7d9e069da5790f12331bfa00177787a1d0810c67dc3b2b4",
            "029bead1b40992327044d409d9a1f3ad8f36c3c452775d557e18bbeb2e8dfcead32d514024",
        ),
    )

    @Test
    fun `IKpsk1 matches test vectors`() = check(
        psk = "54686973206973206d7920417573747269616e20706572737065637469766521".hexToBytes(),
        handshakeHash = "3ad252ed6f724c52da3450383b7d8b806c183e1ef157bbe0465ad24997ec4717",
        ciphertexts = listOf(
            "ca35def5ae56cec33dc2036731ab14896bc4c75dbb07a61f879f8e3afa4c7944ac58a6c31948ce200911c5b27b67f1c4d1bed490532dd94ed17164fcc5784d3730fc302b70cc0f19beedaeb56bd974c0e57d747d11534c746eb2a32ac3fde3e4cdf6c3a4705762a6c6ca664b3bc89490",
            "95ebc60d2b1fa672c1f46a8aa265ef51bfe38e7ccb39ec5be34069f144808843846a944a0652fb390d213d0700d5ae8fef7aad0ecc79a9216d15de5d7f3ee4",
            "5d872673f64813a47a00369b15c8da92691605ad71ba019de8e718",
            "2045266a750b6af2547f7eb1391058196b742d0aac4b3a1bcc1913",
            "9ec47ed0e7628c7d7a4eed631b963740ac2fd754eadaa9232e99054af4f7b29174",
            "310e359407350594cfb96eb4596e35677d4a71ceb42aa8cbba097bb9e7150b0d1bd749c4aa",
        ),
    )

    @Test(expected = CryptoException::class)
    fun `wrong psk is rejected by the responder`() {
        val i = IkHandshake.initiator(initStatic, respStatic.publicKey, prologue, ByteArray(32) { 1 })
        val r = IkHandshake.responder(respStatic, prologue, ByteArray(32) { 2 })
        r.readMessage1(i.writeMessage1(byteArrayOf()))
    }

    @Test(expected = CryptoException::class)
    fun `initiator expecting another PC rejects the response`() {
        val impostor = KeyPair.generate()
        val i = IkHandshake.initiator(initStatic, respStatic.publicKey, prologue)
        val msg1 = i.writeMessage1(byteArrayOf())
        // The impostor can't even read message 1 (it's encrypted to the real PC's key)
        IkHandshake.responder(impostor, prologue).readMessage1(msg1)
    }

    private fun check(psk: ByteArray?, handshakeHash: String, ciphertexts: List<String>) {
        val init = IkHandshake.initiator(initStatic, respStatic.publicKey, prologue, psk, initEphemeral)
        val resp = IkHandshake.responder(respStatic, prologue, psk, respEphemeral)

        val m1 = init.writeMessage1(payloads[0])
        assertEquals(ciphertexts[0], m1.toHex())
        assertArrayEquals(payloads[0], resp.readMessage1(m1))
        assertArrayEquals(initStatic.publicKey, resp.remoteStatic)

        val (m2, respKeys) = resp.writeMessage2(payloads[1])
        assertEquals(ciphertexts[1], m2.toHex())
        val (p2, initKeys) = init.readMessage2(m2)
        assertArrayEquals(payloads[1], p2)
        assertEquals(handshakeHash, initKeys.handshakeHash.toHex())
        assertEquals(handshakeHash, respKeys.handshakeHash.toHex())

        // Transport: initiator → responder with nonce 0, 1; responder → initiator likewise
        for (i in 2 until 6) {
            val fromInitiator = i % 2 == 0
            val key = if (fromInitiator) initKeys.sendKey else respKeys.sendKey
            val ct = CipherState.aead(true, key, ((i - 2) / 2).toLong(), byteArrayOf(), payloads[i])
            assertEquals(ciphertexts[i], ct.toHex())
        }
    }
}
