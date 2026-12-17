package com.thumbpad.core.crypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters

/** A Curve25519 key pair; [privateKey] and [publicKey] are 32 raw bytes each. */
class KeyPair(val privateKey: ByteArray) {
    init {
        require(privateKey.size == KEY_LEN) { "X25519 private key must be 32 bytes" }
    }

    val publicKey: ByteArray = X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded

    /** X25519 shared secret; throws on a low-order peer key (all-zero result). */
    fun dh(peerPublic: ByteArray): ByteArray {
        require(peerPublic.size == KEY_LEN) { "X25519 public key must be 32 bytes" }
        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(privateKey, 0))
        val out = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(X25519PublicKeyParameters(peerPublic, 0), out, 0)
        if (out.all { it == 0.toByte() }) throw CryptoException("Invalid peer key")
        return out
    }

    companion object {
        const val KEY_LEN = 32
        fun generate(): KeyPair = KeyPair(randomBytes(KEY_LEN))
    }
}

class CryptoException(message: String) : Exception(message)
