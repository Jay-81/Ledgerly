package com.ledgerly.android.core.backup

object BackupFormat {
    const val FILE_EXTENSION = "ledgerly"
    val MAGIC_BYTES: ByteArray = "LEDGERLY".toByteArray(Charsets.US_ASCII)
    const val CURRENT_FORMAT_VERSION: Int = 1
    const val SUPPORTED_DB_SCHEMA_VERSION: Int = 3

    const val KDF_PBKDF2_HMAC_SHA256: Byte = 0x01
    const val DEFAULT_PBKDF2_ITERATIONS: Int = 210_000
    const val MIN_PBKDF2_ITERATIONS: Int = 10_000
    const val MAX_PBKDF2_ITERATIONS: Int = 2_000_000

    const val SALT_LENGTH_BYTES: Int = 16
    const val IV_LENGTH_BYTES: Int = 12
    const val GCM_TAG_BITS: Int = 128
    const val KEY_LENGTH_BITS: Int = 256

    // Fixed header length: 8 (magic) + 2 (version) + 1 (kdf) + 4 (iters) + 1 (saltLen) + 16 (salt) + 1 (ivLen) + 12 (iv)
    const val MINIMUM_HEADER_BYTES: Int = 45
    const val MAX_BACKUP_FILE_BYTES: Int = 32 * 1024 * 1024 // 32 MB
    const val MIN_PASSWORD_LENGTH: Int = 6
}
