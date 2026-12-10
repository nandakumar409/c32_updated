package com.classroom32.app.core.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase encryption for exported study data. It uses only standard algorithms from the platform:
 * PBKDF2-HMAC-SHA256 to derive the key and AES-256-GCM to encrypt and authenticate.
 * File layout: "C32E1" (5 bytes), salt (16), iv (12), then ciphertext with the GCM tag.
 */
object ExportCrypto {
    private val magic = "C32E1".toByteArray(Charsets.US_ASCII)
    private const val SALT = 16
    private const val IV = 12
    private const val ITERATIONS = 120_000

    private fun key(pass: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plain: ByteArray, pass: CharArray): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(SALT).also { rnd.nextBytes(it) }
        val iv = ByteArray(IV).also { rnd.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
        return magic + salt + iv + cipher.doFinal(plain)
    }

    /** Returns null for a wrong passphrase, a damaged file or a file that is not an export. */
    fun decrypt(data: ByteArray, pass: CharArray): ByteArray? {
        if (data.size < magic.size + SALT + IV + 16) return null
        if (!data.copyOfRange(0, magic.size).contentEquals(magic)) return null
        val salt = data.copyOfRange(magic.size, magic.size + SALT)
        val iv = data.copyOfRange(magic.size + SALT, magic.size + SALT + IV)
        val ct = data.copyOfRange(magic.size + SALT + IV, data.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        } catch (e: GeneralSecurityException) {
            null
        }
    }
}
