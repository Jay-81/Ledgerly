package com.ledgerly.android.core.sms

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.sms.header.SmsHeaderCategory
import org.junit.Test

class BankSmsSenderAllowlistTest {

    private val allowlist = DefaultBankSmsSenderAllowlist()

    @Test
    fun resolve_acceptsIndianBankServiceTransactionalAndLegacyHeaders() {
        val service = allowlist.resolve("BV-INDBNK-S")
        val transactional = allowlist.resolve("AX-INDBNK-T")
        val legacy = allowlist.resolve(" bv-indbnk ")

        assertThat(service?.bankCode).isEqualTo("INDIAN_BANK")
        assertThat(service?.sourceId).isEqualTo("sms:bank:indian_bank")
        assertThat(service?.category).isEqualTo(SmsHeaderCategory.SERVICE)

        assertThat(transactional?.bankCode).isEqualTo("INDIAN_BANK")
        assertThat(transactional?.category).isEqualTo(SmsHeaderCategory.TRANSACTIONAL)

        assertThat(legacy?.bankCode).isEqualTo("INDIAN_BANK")
        assertThat(legacy?.category).isNull()
    }

    @Test
    fun resolve_rejectsPromotionalAndGovernmentCategories() {
        assertThat(allowlist.resolve("AX-INDBNK-P")).isNull()
        assertThat(allowlist.resolve("VM-INDBNK-G")).isNull()
    }

    @Test
    fun resolve_rejectsHistoricalOrReferenceOnlyBanksWithoutProductionGrammar() {
        assertThat(allowlist.resolve("AX-HDFCBK-S")).isNull()
        assertThat(allowlist.resolve("VM-SBIINB-T")).isNull()
        assertThat(allowlist.resolve("AD-ICICIB-S")).isNull()
        assertThat(allowlist.resolve("JD-AXISBK-S")).isNull()
    }

    @Test
    fun resolve_rejectsUnknownSendersAndPersonalNumbers() {
        assertThat(allowlist.resolve("VM-UNKNWN-S")).isNull()
        assertThat(allowlist.resolve("+919876543210")).isNull()
        assertThat(allowlist.resolve("9876543210")).isNull()
        assertThat(allowlist.resolve("56767")).isNull()
    }

    @Test
    fun resolve_rejectsMalformedAndSpoofedHeaders() {
        assertThat(allowlist.resolve(null)).isNull()
        assertThat(allowlist.resolve("")).isNull()
        assertThat(allowlist.resolve("   ")).isNull()
        assertThat(allowlist.resolve("INDBNK")).isNull()
        assertThat(allowlist.resolve("Indian Bank")).isNull()
        assertThat(allowlist.resolve("AD-IND-BNK-S")).isNull()
        assertThat(allowlist.resolve("12-INDBNK-S")).isNull()
        assertThat(allowlist.resolve("AX-INDBNKK-S")).isNull()
    }

    @Test
    fun getDisplayLabelForSource_mapsVirtualSourceIdToLabel() {
        assertThat(allowlist.getDisplayLabelForSource("sms:bank:indian_bank")).isEqualTo("Indian Bank SMS")
        assertThat(allowlist.getDisplayLabelForSource("com.phonepe.app")).isNull()
    }
}
