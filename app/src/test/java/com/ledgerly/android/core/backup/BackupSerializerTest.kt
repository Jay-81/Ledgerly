package com.ledgerly.android.core.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupSerializerTest {

    private val serializer = BackupSerializer()

    @Test
    fun serializeAndDeserialize_preservesMultilingualAndLargeNotes() {
        val largeNote = "व्यापार नोट ".repeat(400) + " தமிழ் తెలుగు ಕನ್ನಡ മലയാളം ₹12,345.50"
        val payload = BackupPayload(
            formatVersion = 1,
            schemaVersion = 3,
            exportedAtEpochMs = 1_797_853_499_938L,
            appVersionName = "1.0.0",
            preferences = BackupPreferences(
                selectedLanguage = "hi",
                onboardingCompleted = true,
                bankSmsCaptureEnabled = true,
                themeMode = "DARK"
            ),
            transactions = listOf(
                BackupTransaction(
                    id = 42L,
                    amountInPaise = 123_450L,
                    type = "CREDIT",
                    paymentMode = "UPI",
                    partyName = "रामू स्टोर",
                    note = largeNote,
                    timestamp = 1_797_800_000_000L,
                    syncStatus = "LOCAL_ONLY"
                )
            ),
            notificationInbox = listOf(
                BackupNotificationInboxItem(
                    id = 7L,
                    postTimestamp = 1_797_800_000_000L,
                    sourcePackage = "sms:bank:indian_bank",
                    direction = "CREDIT",
                    amountInPaise = 123_450L,
                    currency = "INR",
                    partyName = "रामू स्टोर",
                    paymentMode = "UPI",
                    dedupToken = "hmac-abc",
                    status = "SUCCESS",
                    parseResultType = "SUCCESS",
                    reviewStatus = "CONFIRMED",
                    associatedTransactionId = 42L,
                    ruleIdentifier = "INDBNK_CREDIT_V1",
                    settlementEvidence = "EXPLICIT_SETTLED",
                    explanation = "Settled credit",
                    createdAt = 1_797_800_001_000L
                )
            )
        )

        val bytes = serializer.serialize(payload)
        val decoded = serializer.deserialize(bytes)

        assertThat(decoded).isEqualTo(payload)
    }

    @Test
    fun deserialize_rejectsIncompatibleSchemaVersionAndMalformedJson() {
        val badSchema = """{"formatVersion":1,"schemaVersion":99,"exportedAtEpochMs":1,"preferences":{"selectedLanguage":"en","onboardingCompleted":true},"transactions":[]}"""
        assertThrows(BackupSerializationException::class.java) {
            serializer.deserialize(badSchema.toByteArray())
        }

        assertThrows(BackupSerializationException::class.java) {
            serializer.deserialize("{not valid json".toByteArray())
        }
    }
}
