package com.ledgerly.android.core.parser.pipeline

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TokenizerAndSanitizerTest {

    @Test
    fun sanitize_replacesIrregularUnicodeAndMultipleWhitespace() {
        val input = "Payment\u00A0received   from\u200B Ramesh   Kumar  "
        val result = TokenizerAndSanitizer.sanitize(input)
        assertThat(result).isEqualTo("Payment received from Ramesh Kumar")
    }

    @Test
    fun parseAmountToPaise_handlesStandardFormatsWithoutFloatingPointInaccuracy() {
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("500")).isEqualTo(50000L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("1,250.50")).isEqualTo(125050L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("3,400.00")).isEqualTo(340000L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("450.00")).isEqualTo(45000L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("75")).isEqualTo(7500L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("1500/-")).isEqualTo(150000L)
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("20.5")).isEqualTo(2050L)
    }

    @Test
    fun parseAmountToPaise_rejectsZeroNegativeOrMalformed() {
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("0")).isNull()
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("0.00")).isNull()
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("-500")).isNull()
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("abc")).isNull()
        assertThat(TokenizerAndSanitizer.parseAmountToPaise("")).isNull()
    }

    @Test
    fun redactSensitiveData_masksOtpCodes() {
        val text = "Your OTP for transaction of INR 1,200.00 is 482910. Do not share."
        val redacted = TokenizerAndSanitizer.redactSensitiveData(text)
        assertThat(redacted).doesNotContain("482910")
        assertThat(redacted).contains("******")
        // Invariant: Monetary amount is NOT destroyed
        assertThat(redacted).contains("1,200.00")
    }

    @Test
    fun redactSensitiveData_masksCardNumbers_preservesLastFourDigits() {
        val text = "Transaction of Rs. 450.00 approved on card 4111-2222-3333-8899 at Store."
        val redacted = TokenizerAndSanitizer.redactSensitiveData(text)
        assertThat(redacted).doesNotContain("4111-2222-3333")
        assertThat(redacted).contains("XXXX-XXXX-XXXX-8899")
        assertThat(redacted).contains("450.00")
    }

    @Test
    fun redactSensitiveData_masksFullAccountNumbers_preservesLastFourDigits() {
        val text = "A/c ending 123456789012 credited with INR 3,400.00 on 22-Nov-26."
        val redacted = TokenizerAndSanitizer.redactSensitiveData(text)
        assertThat(redacted).doesNotContain("123456789012")
        assertThat(redacted).contains("******9012")
        // Invariant: Preserves date and amount
        assertThat(redacted).contains("3,400.00")
        assertThat(redacted).contains("22-Nov-26")
    }

    @Test
    fun redactSensitiveData_preservesReferenceIdsAndTransactionDetails() {
        val text = "Received ₹500 from Suresh via UPI. UTR: 432109876543 on 22/11/26"
        val redacted = TokenizerAndSanitizer.redactSensitiveData(text)
        assertThat(redacted).contains("500")
        assertThat(redacted).contains("Suresh")
        assertThat(redacted).contains("432109876543")
        assertThat(redacted).contains("22/11/26")
    }
}
