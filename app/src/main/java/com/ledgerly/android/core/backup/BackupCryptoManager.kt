package com.ledgerly.android.core.backup

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

sealed class BackupCryptoException(message: String, cause: Throwable? = null) :
    Exception(message, cause) {
    class EmptyPassword : BackupCryptoException("Backup password cannot be empty.")
    class InvalidFormat(reason: String) : BackupCryptoException(reason)
    class UnsupportedVersion(version: Int) :
        BackupCryptoException("Unsupported backup format version: $version")
    class AuthenticationFailed(cause: Throwable? = null) :
        BackupCryptoException("Invalid password or corrupted backup data.", cause)
}

@Singleton
class BackupCryptoManager @Inject constructor() {

    private val secureRandom = SecureRandom()

    /**
     * Encrypts [plaintext] using AES-256-GCM with a key derived via PBKDF2-HMAC-SHA256.
     * Clears [password] and all intermediate key material in a finally block.
     */
    fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        iterations: Int = BackupFormat.DEFAULT_PBKDF2_ITERATIONS
    ): ByteArray {
        if (password.isEmpty()) {
            throw BackupCryptoException.EmptyPassword()
        }

        val salt = ByteArray(BackupFormat.SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(BackupFormat.IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }

        val header = buildHeader(
            formatVersion = BackupFormat.CURRENT_FORMAT_VERSION,
            kdfId = BackupFormat.KDF_PBKDF2_HMAC_SHA256,
            iterations = iterations,
            salt = salt,
            iv = iv
        )

        var derivedKeyBytes: ByteArray? = null
        try {
            derivedKeyBytes = deriveKeyBytes(password, salt, iterations)
            val secretKey = SecretKeySpec(derivedKeyBytes, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                secretKey,
                GCMParameterSpec(BackupFormat.GCM_TAG_BITS, iv)
            )
            cipher.updateAAD(header)
            val ciphertext = cipher.doFinal(plaintext)

            return ByteArray(header.size + ciphertext.size).apply {
                System.arraycopy(header, 0, this, 0, header.size)
                System.arraycopy(ciphertext, 0, this, header.size, ciphertext.size)
            }
        } catch (e: BackupCryptoException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw BackupCryptoException.InvalidFormat("Encryption failed: ${e.message}")
        } finally {
            Arrays.fill(password, '\u0000')
            derivedKeyBytes?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    /**
     * Validates the `.ledgerly` envelope, verifies AAD + GCM tag, and decrypts [encryptedData].
     * Clears [password] and all intermediate key material in a finally block.
     */
    fun decrypt(
        encryptedData: ByteArray,
        password: CharArray
    ): ByteArray {
        if (password.isEmpty()) {
            Arrays.fill(password, '\u0000')
            throw BackupCryptoException.EmptyPassword()
        }

        var derivedKeyBytes: ByteArray? = null
        try {
            if (encryptedData.size > BackupFormat.MAX_BACKUP_FILE_BYTES) {
                throw BackupCryptoException.InvalidFormat("Backup file exceeds maximum supported size.")
            }
            if (encryptedData.size < BackupFormat.MINIMUM_HEADER_BYTES + (BackupFormat.GCM_TAG_BITS / 8)) {
                throw BackupCryptoException.InvalidFormat("File is too small to be a valid .ledgerly backup.")
            }

            val buffer = ByteBuffer.wrap(encryptedData).order(ByteOrder.BIG_ENDIAN)

            val magic = ByteArray(BackupFormat.MAGIC_BYTES.size)
            buffer.get(magic)
            if (!magic.contentEquals(BackupFormat.MAGIC_BYTES)) {
                throw BackupCryptoException.InvalidFormat("Unrecognized file header. Expected .ledgerly backup.")
            }

            val formatVersion = buffer.short.toInt() and 0xFFFF
            if (formatVersion <= 0 || formatVersion > BackupFormat.CURRENT_FORMAT_VERSION) {
                throw BackupCryptoException.UnsupportedVersion(formatVersion)
            }

            val kdfId = buffer.get()
            if (kdfId != BackupFormat.KDF_PBKDF2_HMAC_SHA256) {
                throw BackupCryptoException.InvalidFormat("Unsupported key derivation algorithm.")
            }

            val iterations = buffer.int
            if (iterations < BackupFormat.MIN_PBKDF2_ITERATIONS || iterations > BackupFormat.MAX_PBKDF2_ITERATIONS) {
                throw BackupCryptoException.InvalidFormat("Invalid key derivation parameters.")
            }

            val saltLength = buffer.get().toInt() and 0xFF
            if (saltLength != BackupFormat.SALT_LENGTH_BYTES || buffer.remaining() < saltLength + 1) {
                throw BackupCryptoException.InvalidFormat("Invalid salt length.")
            }
            val salt = ByteArray(saltLength)
            buffer.get(salt)

            val ivLength = buffer.get().toInt() and 0xFF
            if (ivLength != BackupFormat.IV_LENGTH_BYTES || buffer.remaining() <= ivLength + (BackupFormat.GCM_TAG_BITS / 8)) {
                throw BackupCryptoException.InvalidFormat("Invalid IV length.")
            }
            val iv = ByteArray(ivLength)
            buffer.get(iv)

            val headerLength = buffer.position()
            val header = encryptedData.copyOfRange(0, headerLength)
            val ciphertext = encryptedData.copyOfRange(headerLength, encryptedData.size)

            derivedKeyBytes = deriveKeyBytes(password, salt, iterations)
            val secretKey = SecretKeySpec(derivedKeyBytes, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey,
                GCMParameterSpec(BackupFormat.GCM_TAG_BITS, iv)
            )
            cipher.updateAAD(header)
            return cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            throw BackupCryptoException.AuthenticationFailed(e)
        } catch (e: BackupCryptoException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw BackupCryptoException.AuthenticationFailed(e)
        } finally {
            Arrays.fill(password, '\u0000')
            derivedKeyBytes?.let { Arrays.fill(it, 0.toByte()) }
        }
    }

    private fun deriveKeyBytes(
        password: CharArray,
        salt: ByteArray,
        iterations: Int
    ): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keySpec = PBEKeySpec(password, salt, iterations, BackupFormat.KEY_LENGTH_BITS)
        try {
            return factory.generateSecret(keySpec).encoded
        } finally {
            keySpec.clearPassword()
        }
    }

    private fun buildHeader(
        formatVersion: Int,
        kdfId: Byte,
        iterations: Int,
        salt: ByteArray,
        iv: ByteArray
    ): ByteArray {
        val out = ByteArrayOutputStream(BackupFormat.MINIMUM_HEADER_BYTES)
        out.write(BackupFormat.MAGIC_BYTES)
        out.write(
            ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort(formatVersion.toShort()).array()
        )
        out.write(kdfId.toInt())
        out.write(
            ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(iterations).array()
        )
        out.write(salt.size)
        out.write(salt)
        out.write(iv.size)
        out.write(iv)
        return out.toByteArray()
    }
}
