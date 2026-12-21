package com.ledgerly.android.core.sms.header

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SmsHeaderParserTest {

    @Test
    fun parse_acceptsValidLegacyHeadersIncludingFiveAndSixCharCore() {
        val sixChar = SmsHeaderParser.parse("BV-INDBNK") as SmsHeaderParseResult.Valid
        assertThat(sixChar.header.operatorCode).isEqualTo("B")
        assertThat(sixChar.header.serviceAreaCode).isEqualTo("V")
        assertThat(sixChar.header.coreHeader).isEqualTo("INDBNK")
        assertThat(sixChar.header.category).isNull()

        val fiveChar = SmsHeaderParser.parse("AX-AXISB") as SmsHeaderParseResult.Valid
        assertThat(fiveChar.header.coreHeader).isEqualTo("AXISB")
        assertThat(fiveChar.header.category).isNull()
    }

    @Test
    fun parse_acceptsAllFourValidCategorySuffixesAndNormalizesLowercase() {
        val s = SmsHeaderParser.parse(" ax-indbnk-s ") as SmsHeaderParseResult.Valid
        assertThat(s.header.operatorCode).isEqualTo("A")
        assertThat(s.header.serviceAreaCode).isEqualTo("X")
        assertThat(s.header.coreHeader).isEqualTo("INDBNK")
        assertThat(s.header.category).isEqualTo(SmsHeaderCategory.SERVICE)

        val t = SmsHeaderParser.parse("VM-SBYONO-T") as SmsHeaderParseResult.Valid
        assertThat(t.header.category).isEqualTo(SmsHeaderCategory.TRANSACTIONAL)

        val p = SmsHeaderParser.parse("AX-SBIBNK-P") as SmsHeaderParseResult.Valid
        assertThat(p.header.category).isEqualTo(SmsHeaderCategory.PROMOTIONAL)

        val g = SmsHeaderParser.parse("AD-GOVIND-G") as SmsHeaderParseResult.Valid
        assertThat(g.header.category).isEqualTo(SmsHeaderCategory.GOVERNMENT)
    }

    @Test
    fun parse_rejectsInvalidCategoryNumericAndMalformedHeaders() {
        assertThat(SmsHeaderParser.parse(null)).isEqualTo(SmsHeaderParseResult.Empty)
        assertThat(SmsHeaderParser.parse("   ")).isEqualTo(SmsHeaderParseResult.Empty)

        assertThat(SmsHeaderParser.parse("+919876543210")).isEqualTo(SmsHeaderParseResult.NumericOrPersonal)
        assertThat(SmsHeaderParser.parse("9876543210")).isEqualTo(SmsHeaderParseResult.NumericOrPersonal)
        assertThat(SmsHeaderParser.parse("56767")).isEqualTo(SmsHeaderParseResult.NumericOrPersonal)

        assertThat(SmsHeaderParser.parse("AX-INDBNK-X")).isEqualTo(SmsHeaderParseResult.InvalidCategory)

        assertThat(SmsHeaderParser.parse("INDBNK")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("AX--S")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("AX-")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("AX-ABCD-S")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("AX-ABCDEFG-S")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("AD-HDFC-BK-S")).isEqualTo(SmsHeaderParseResult.Malformed)
        assertThat(SmsHeaderParser.parse("12-INDBNK-S")).isEqualTo(SmsHeaderParseResult.Malformed)
    }
}
