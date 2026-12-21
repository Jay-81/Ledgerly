package com.ledgerly.android.core.sms.registry

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BankSenderRegistryTest {

    @Test
    fun indbnk_hasSeparateHistoricalAndObservedSampleEvidenceAndIsEnabled() {
        val entry = BankSenderRegistry.findByCoreHeader("INDBNK")
        assertThat(entry).isNotNull()
        assertThat(entry!!.bankId).isEqualTo("INDIAN_BANK")
        assertThat(entry.enabledForExtraction).isTrue()
        assertThat(entry.currentRegistrationStatus).isEqualTo(VerificationStatus.UNVERIFIED)
        assertThat(entry.evidenceRecords.map { it.status }).containsExactly(
            VerificationStatus.HISTORICALLY_REGISTERED,
            VerificationStatus.OBSERVED_IN_USER_SAMPLE
        )
    }

    @Test
    fun otherBanks_arePresentAsReferenceOnlyWithExtractionDisabled() {
        val referenceHeaders = listOf(
            "INBUPI", "HDFCBK", "ICICIB", "AXISB", "AXISBK",
            "FEDBNK", "IOBANK", "CUBANK", "TMBANK", "SBIUPI", "SBYONO"
        )
        for (header in referenceHeaders) {
            val entry = BankSenderRegistry.findByCoreHeader(header)
            assertThat(entry).isNotNull()
            assertThat(entry!!.enabledForExtraction).isFalse()
        }
    }

    @Test
    fun bankPublishedBookletEntries_areMarkedBankPublishedAndTraiUnverified() {
        for (header in listOf("SBIUPI", "SBIBNK", "SBYONO")) {
            val entry = BankSenderRegistry.findByCoreHeader(header)!!
            assertThat(entry.currentRegistrationStatus).isEqualTo(VerificationStatus.UNVERIFIED)
            assertThat(entry.evidenceRecords.map { it.status })
                .containsExactly(VerificationStatus.BANK_PUBLISHED_DOCUMENTATION)
            assertThat(entry.enabledForExtraction).isFalse()
        }

        for (header in listOf("AXISBK", "AXISMR")) {
            val entry = BankSenderRegistry.findByCoreHeader(header)!!
            assertThat(entry.currentRegistrationStatus).isEqualTo(VerificationStatus.UNVERIFIED)
            assertThat(entry.evidenceRecords.map { it.status }).containsExactly(
                VerificationStatus.HISTORICALLY_REGISTERED,
                VerificationStatus.BANK_PUBLISHED_DOCUMENTATION
            )
            assertThat(entry.enabledForExtraction).isFalse()
        }
    }

    @Test
    fun unknownHeader_returnsNull() {
        assertThat(BankSenderRegistry.findByCoreHeader("UNKNWN")).isNull()
    }
}
