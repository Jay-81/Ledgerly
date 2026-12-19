package com.ledgerly.android.core.parser.dedup

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates a keyed, non-reversible comparison token for duplicate detection
 * without persisting raw transaction reference IDs.
 */
interface DedupTokenProvider {
    fun computeToken(rawReferenceId: String?): String?
}

/**
 * HMAC-SHA256 token generator backed by a per-installation 256-bit random secret key
 * stored in app-private storage (MODE_PRIVATE).
 *
 * Security properties:
 * - Not an ordinary unsalted hash: requires the local device secret key to compute or verify.
 * - Non-reversible: original UTR/RRN cannot be recovered from `dedup_token`.
 */
@Singleton
class HmacDedupTokenProvider @Inject constructor(
    @ApplicationContext context: Context
) : DedupTokenProvider {

    private val secretKeyBytes: ByteArray by lazy {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingHex = prefs.getString(KEY_HMAC_SECRET, null)
        if (!existingHex.isNullOrBlank() && existingHex.length == 64) {
            hexToBytes(existingHex)
        } else {
            val newKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            prefs.edit().putString(KEY_HMAC_SECRET, bytesToHex(newKey)).apply()
            newKey
        }
    }

    override fun computeToken(rawReferenceId: String?): String? {
        val normalized = rawReferenceId?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretKeyBytes, "HmacSHA256"))
        val digest = mac.doFinal(normalized.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }

    companion object {
        private const val PREFS_NAME = "ledgerly_dedup_key_prefs"
        private const val KEY_HMAC_SECRET = "hmac_sha256_secret"
    }
}

/**
 * Deterministic in-memory [DedupTokenProvider] for unit tests without Android Context.
 */
class TestDedupTokenProvider(
    private val key: ByteArray = ByteArray(32) { (it + 1).toByte() }
) : DedupTokenProvider {
    override fun computeToken(rawReferenceId: String?): String? {
        val normalized = rawReferenceId?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
