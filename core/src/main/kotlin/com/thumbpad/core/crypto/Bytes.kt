package com.thumbpad.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

internal val secureRandom = SecureRandom()

fun randomBytes(n: Int): ByteArray = ByteArray(n).also { secureRandom.nextBytes(it) }

fun ByteArray.toBase64Url(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

fun String.fromBase64Url(): ByteArray = Base64.getUrlDecoder().decode(this)

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

fun sha256(vararg parts: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").apply { parts.forEach { update(it) } }.digest()

/** Constant-time comparison. */
fun ByteArray.contentEqualsConstantTime(other: ByteArray): Boolean = MessageDigest.isEqual(this, other)

/**
 * Short, stable id of a public key: the first 8 bytes of its SHA-256, hex. Used to match an mDNS
 * advertisement with a paired PC and shown to users as a fingerprint. Not a secret and never
 * trusted on its own: the handshake proves the key.
 */
fun keyId(publicKey: ByteArray): String = sha256(publicKey).copyOf(8).toHex()
