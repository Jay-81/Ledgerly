package com.ledgerly.android.core.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCryptoManagerTest {

    private val cryptoManager = BackupCryptoManager()

    @Test
    fun encryptAndDecrypt_roundTripSuccess_andClearsPasswords() {
        val plaintext = """{"hello":"ledgerly","amount":15000}""".toByteArray(Charsets.UTF_8)
        val encPassword = "merchant-secret-99".toCharArray()
        val decPassword = "merchant-secret-99".toCharArray()

        val encrypted = cryptoManager.encrypt(plaintext, encPassword, iterations = 10_000)
        // Password array must be zeroed after encryption
        assertThat(encPassword.all { it == '\u0000' }).isTrue()
        assertThat(encrypted.copyOfRange(0, BackupFormat.MAGIC_BYTES.size))
            .isEqualTo(BackupFormat.MAGIC_BYTES)

        val decrypted = cryptoManager.decrypt(encrypted, decPassword)
        assertThat(decPassword.all { it == '\u0000' }).isTrue()
        assertThat(decrypted).isEqualTo(plaintext)
    }

    @Test
    fun decrypt_withWrongPassword_throwsAuthenticationFailed() {
        val encrypted = cryptoManager.encrypt(
            "sensitive-data".toByteArray(),
            "correct-password".toCharArray(),
            iterations = 10_000
        )

        val wrongPassword = "wrong-password".toCharArray()
        assertThrows(BackupCryptoException.AuthenticationFailed::class.java) {
            cryptoManager.decrypt(encrypted, wrongPassword)
        }
        assertThat(wrongPassword.all { it == '\u0000' }).isTrue()
    }

    @Test
    fun decrypt_withTamperedHeaderAad_throwsAuthenticationFailed() {
        val encrypted = cryptoManager.encrypt(
            "sensitive-data".toByteArray(),
            "secret-123".toCharArray(),
            iterations = 10_000
        )

        // Flip a bit in the salt (inside authenticated header)
        val tampered = encrypted.copyOf()
        tampered[20] = (tampered[20].toInt() xor 0x01).toByte()

        assertThrows(BackupCryptoException.AuthenticationFailed::class.java) {
            cryptoManager.decrypt(tampered, "secret-123".toCharArray())
        }
    }

    @Test
    fun decrypt_withTamperedCiphertext_throwsAuthenticationFailed() {
        val encrypted = cryptoManager.encrypt(
            "sensitive-data".toByteArray(),
            "secret-123".toCharArray(),
            iterations = 10_000
        )

        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()

        assertThrows(BackupCryptoException.AuthenticationFailed::class.java) {
            cryptoManager.decrypt(tampered, "secret-123".toCharArray())
        }
    }

    @Test
    fun decrypt_withBadMagicOrTruncatedFile_throwsInvalidFormat() {
        assertThrows(BackupCryptoException.InvalidFormat::class.java) {
            cryptoManager.decrypt("NOT_LEDGERLY_FILE_0000000000000000000000000000000000000000".toByteArray(), "pass12".toCharArray())
        }
        assertThrows(BackupCryptoException.InvalidFormat::class.java) {
            cryptoManager.decrypt(byteArrayOf(1, 2, 3), "pass12".toCharArray())
        }
    }

    @Test
    fun decrypt_withUnsupportedFutureFormatVersion_throwsUnsupportedVersion() {
        val encrypted = cryptoManager.encrypt(
            "data".toByteArray(),
            "secret-123".toCharArray(),
            iterations = 10_000
        )
        val futureVersion = encrypted.copyOf()
        futureVersion[8] = 0x00
        futureVersion[9] = 0x02 // version 2

        assertThrows(BackupCryptoException.UnsupportedVersion::class.java) {
            cryptoManager.decrypt(futureVersion, "secret-123".toCharArray())
        }
    }
}
