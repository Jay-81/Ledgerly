package com.ledgerly.android.core.sms

import android.content.Intent
import android.provider.Telephony

/**
 * Platform-independent representation of an extracted SMS message.
 */
data class ExtractedSms(
    val originatingAddress: String?,
    val body: String,
    val timestampMillis: Long
)

/**
 * Single PDU part extracted from an incoming SMS broadcast.
 */
data class SmsPduPart(
    val originatingAddress: String?,
    val messageBody: String?,
    val timestampMillis: Long
)

/**
 * Extracts and concatenates incoming SMS PDU parts from [Telephony.Sms.Intents.SMS_RECEIVED_ACTION].
 *
 * Uses [Telephony.Sms.Intents.getMessagesFromIntent] (API 19+) to handle both `3gpp` and `3gpp2`
 * PDU formats and multi-part SMS reassembly without requiring `READ_SMS`.
 */
class SmsPduExtractor(
    private val pduReader: (Intent) -> List<SmsPduPart> = defaultPduReader(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun extract(intent: Intent?): ExtractedSms? {
        if (intent == null || intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            return null
        }

        val parts = try {
            pduReader(intent)
        } catch (_: Exception) {
            return null
        }

        if (parts.isEmpty()) {
            return null
        }

        val originatingAddress = parts
            .firstNotNullOfOrNull { part -> part.originatingAddress?.takeIf { it.isNotBlank() } }

        val fullBody = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
        if (fullBody.isBlank()) {
            return null
        }

        val timestamp = parts.firstOrNull()?.timestampMillis?.takeIf { it > 0L } ?: clock()

        return ExtractedSms(
            originatingAddress = originatingAddress,
            body = fullBody,
            timestampMillis = timestamp
        )
    }

    companion object {
        fun defaultPduReader(): (Intent) -> List<SmsPduPart> = { intent ->
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            messages?.map { sms ->
                SmsPduPart(
                    originatingAddress = sms.originatingAddress,
                    messageBody = sms.messageBody,
                    timestampMillis = sms.timestampMillis
                )
            } ?: emptyList()
        }
    }
}
