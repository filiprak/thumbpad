package com.thumbpad.core.crypto

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/*
 * The Noise Protocol Framework (https://noiseprotocol.org/noise.html), revision 34, restricted to
 * what Thumbpad uses: X25519, ChaChaPoly, SHA-256 and the IK pattern, optionally with the psk1
 * modifier for pairing:
 *
 *   Noise_IK_25519_ChaChaPoly_SHA256       (a paired phone connects)
 *     <- s
 *     ...
 *     -> e, es, s, ss
 *     <- e, ee, se
 *
 *   Noise_IKpsk1_25519_ChaChaPoly_SHA256   (pairing; psk = one-time secret from the QR code)
 *     -> e, es, s, ss, psk
 *     <- e, ee, se
 *
 * Verified against the cacophony test vectors (NoiseTest).
 */

private const val HASH_LEN = 32
private const val TAG_LEN = 16

/** ChaCha20-Poly1305 with a 64-bit counter nonce, as Noise's CipherState. */
class CipherState(private val key: ByteArray?) {
    var nonce: Long = 0
        private set

    val hasKey: Boolean get() = key != null

    fun encryptWithAd(ad: ByteArray, plaintext: ByteArray): ByteArray {
        val k = key ?: return plaintext
        return aead(true, k, nonce++, ad, plaintext)
    }

    fun decryptWithAd(ad: ByteArray, ciphertext: ByteArray): ByteArray {
        val k = key ?: return ciphertext
        val out = aead(false, k, nonce, ad, ciphertext)
        nonce++
        return out
    }

    companion object {
        /** One AEAD operation with an explicit nonce (used by transport sessions). */
        fun aead(encrypt: Boolean, key: ByteArray, n: Long, ad: ByteArray, input: ByteArray): ByteArray {
            val nonce = ByteArray(12)
            for (i in 0 until 8) nonce[4 + i] = (n ushr (8 * i)).toByte() // little-endian
            val cipher = ChaCha20Poly1305()
            cipher.init(encrypt, AEADParameters(KeyParameter(key), TAG_LEN * 8, nonce, ad))
            val out = ByteArray(cipher.getOutputSize(input.size))
            try {
                val len = cipher.processBytes(input, 0, input.size, out, 0)
                cipher.doFinal(out, len)
            } catch (e: InvalidCipherTextException) {
                throw CryptoException("Decryption failed")
            }
            return out
        }
    }
}

private fun hmac(key: ByteArray, vararg data: ByteArray): ByteArray {
    val mac = HMac(SHA256Digest())
    mac.init(KeyParameter(key))
    data.forEach { mac.update(it, 0, it.size) }
    return ByteArray(HASH_LEN).also { mac.doFinal(it, 0) }
}

/** Noise HKDF: two or three 32-byte outputs. */
internal fun hkdf(chainingKey: ByteArray, ikm: ByteArray, outputs: Int): List<ByteArray> {
    val tempKey = hmac(chainingKey, ikm)
    val out1 = hmac(tempKey, byteArrayOf(1))
    val out2 = hmac(tempKey, out1, byteArrayOf(2))
    if (outputs == 2) return listOf(out1, out2)
    val out3 = hmac(tempKey, out2, byteArrayOf(3))
    return listOf(out1, out2, out3)
}

private class SymmetricState(protocolName: String) {
    var h: ByteArray
    var ck: ByteArray
    var cipher = CipherState(null)

    init {
        val name = protocolName.toByteArray(Charsets.US_ASCII)
        h = if (name.size <= HASH_LEN) name.copyOf(HASH_LEN) else sha256(name)
        ck = h.copyOf()
    }

    fun mixHash(data: ByteArray) {
        h = sha256(h, data)
    }

    fun mixKey(ikm: ByteArray) {
        val (newCk, tempK) = hkdf(ck, ikm, 2)
        ck = newCk
        cipher = CipherState(tempK)
    }

    fun mixKeyAndHash(ikm: ByteArray) {
        val (newCk, tempH, tempK) = hkdf(ck, ikm, 3)
        ck = newCk
        mixHash(tempH)
        cipher = CipherState(tempK)
    }

    fun encryptAndHash(plaintext: ByteArray): ByteArray =
        cipher.encryptWithAd(h, plaintext).also { mixHash(it) }

    fun decryptAndHash(ciphertext: ByteArray): ByteArray =
        cipher.decryptWithAd(h, ciphertext).also { mixHash(ciphertext) }

    fun split(): Pair<ByteArray, ByteArray> {
        val (k1, k2) = hkdf(ck, ByteArray(0), 2)
        return k1 to k2
    }
}

/** Keys of an established session; `initiator → responder` and the reverse direction. */
class SessionKeys(val sendKey: ByteArray, val receiveKey: ByteArray, val handshakeHash: ByteArray)

/**
 * One IK handshake. The initiator (phone) knows the responder's (PC's) static key in advance;
 * the responder learns the initiator's static key from message 1 ([remoteStatic]) and must check
 * that it trusts it before answering.
 *
 * @param psk the one-time pairing secret for IKpsk1, or null for plain IK.
 * @param ephemeral fixed ephemeral key, for test vectors only.
 */
class IkHandshake private constructor(
    private val initiator: Boolean,
    private val s: KeyPair,
    rs: ByteArray?,
    prologue: ByteArray,
    private val psk: ByteArray?,
    private val ephemeral: KeyPair?,
) {
    private val sym = SymmetricState(
        if (psk == null) "Noise_IK_25519_ChaChaPoly_SHA256" else "Noise_IKpsk1_25519_ChaChaPoly_SHA256"
    )
    private var e: KeyPair? = null
    private var re: ByteArray? = null

    /** The peer's static public key (the responder knows it after [readMessage1]). */
    var remoteStatic: ByteArray? = rs
        private set

    init {
        require(psk == null || psk.size == 32) { "psk must be 32 bytes" }
        sym.mixHash(prologue)
        // Pre-message: <- s
        sym.mixHash(if (initiator) rs!! else s.publicKey)
    }

    // -> e, es, s, ss [, psk]
    fun writeMessage1(payload: ByteArray): ByteArray {
        check(initiator)
        val rs = remoteStatic!!
        val e = (ephemeral ?: KeyPair.generate()).also { this.e = it }
        val out = java.io.ByteArrayOutputStream()
        out.write(e.publicKey)
        sym.mixHash(e.publicKey)
        if (psk != null) sym.mixKey(e.publicKey)
        sym.mixKey(e.dh(rs))
        out.write(sym.encryptAndHash(s.publicKey))
        sym.mixKey(s.dh(rs))
        if (psk != null) sym.mixKeyAndHash(psk)
        out.write(sym.encryptAndHash(payload))
        return out.toByteArray()
    }

    fun readMessage1(message: ByteArray): ByteArray {
        check(!initiator)
        if (message.size < 32 + 48 + TAG_LEN) throw CryptoException("Handshake message too short")
        val re = message.copyOfRange(0, 32).also { this.re = it }
        sym.mixHash(re)
        if (psk != null) sym.mixKey(re)
        sym.mixKey(s.dh(re))
        val rs = sym.decryptAndHash(message.copyOfRange(32, 80))
        remoteStatic = rs
        sym.mixKey(s.dh(rs))
        if (psk != null) sym.mixKeyAndHash(psk)
        return sym.decryptAndHash(message.copyOfRange(80, message.size))
    }

    // <- e, ee, se
    fun writeMessage2(payload: ByteArray): Pair<ByteArray, SessionKeys> {
        check(!initiator)
        val e = (ephemeral ?: KeyPair.generate()).also { this.e = it }
        val out = java.io.ByteArrayOutputStream()
        out.write(e.publicKey)
        sym.mixHash(e.publicKey)
        if (psk != null) sym.mixKey(e.publicKey)
        sym.mixKey(e.dh(re!!))
        sym.mixKey(e.dh(remoteStatic!!))
        out.write(sym.encryptAndHash(payload))
        val (k1, k2) = sym.split()
        return out.toByteArray() to SessionKeys(sendKey = k2, receiveKey = k1, handshakeHash = sym.h)
    }

    fun readMessage2(message: ByteArray): Pair<ByteArray, SessionKeys> {
        check(initiator)
        if (message.size < 32 + TAG_LEN) throw CryptoException("Handshake message too short")
        val re = message.copyOfRange(0, 32).also { this.re = it }
        sym.mixHash(re)
        if (psk != null) sym.mixKey(re)
        val e = this.e!!
        sym.mixKey(e.dh(re))
        sym.mixKey(s.dh(re))
        val payload = sym.decryptAndHash(message.copyOfRange(32, message.size))
        val (k1, k2) = sym.split()
        return payload to SessionKeys(sendKey = k1, receiveKey = k2, handshakeHash = sym.h)
    }

    companion object {
        fun initiator(
            s: KeyPair,
            responderStatic: ByteArray,
            prologue: ByteArray,
            psk: ByteArray? = null,
            ephemeral: KeyPair? = null,
        ) = IkHandshake(true, s, responderStatic, prologue, psk, ephemeral)

        fun responder(
            s: KeyPair,
            prologue: ByteArray,
            psk: ByteArray? = null,
            ephemeral: KeyPair? = null,
        ) = IkHandshake(false, s, null, prologue, psk, ephemeral)
    }
}
