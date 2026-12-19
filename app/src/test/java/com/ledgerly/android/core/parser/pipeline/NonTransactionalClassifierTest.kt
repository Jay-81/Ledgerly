package com.ledgerly.android.core.parser.pipeline

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.parser.model.NonTransactionalCategory
import com.ledgerly.android.core.parser.model.NotificationPayload
import org.junit.Test

class NonTransactionalClassifierTest {

    @Test
    fun classify_identifiesOtpAndRedactsCode() {
        val payload = NotificationPayload(
            title = "Bank OTP Alert",
            text = "482910 is your OTP for transaction of INR 1,200.00 at Amazon. Do not share.",
            postTimestamp = 1732280000000L
        )

        val result = NonTransactionalClassifier.classify(payload)
        assertThat(result).isNotNull()
        assertThat(result?.category).isEqualTo(NonTransactionalCategory.OTP_OR_SECURITY_ALERT)
        assertThat(result?.diagnosticInfo?.sanitizedExcerpt).doesNotContain("482910")
        assertThat(result?.diagnosticInfo?.sanitizedExcerpt).contains("******")
    }

    @Test
    fun classify_identifiesBalanceEnquiry() {
        val payload = NotificationPayload(
            title = "ICICI Bank",
            text = "Avail Bal in A/c 1234 is INR 8,432.10. Thank you for banking with us.",
            postTimestamp = 1732280000000L
        )

        val result = NonTransactionalClassifier.classify(payload)
        assertThat(result).isNotNull()
        assertThat(result?.category).isEqualTo(NonTransactionalCategory.BALANCE_ENQUIRY)
    }

    @Test
    fun classify_doesNotClassifyTransactionSmsWithBalanceAsNonTransactional() {
        val payload = NotificationPayload(
            title = "HDFCBK",
            text = "Your A/C ending with 4589 is credited with INR 3,400.00 on 22-Nov-26 by UPI. Bal: INR 15,200.00",
            postTimestamp = 1732280000000L
        )

        val result = NonTransactionalClassifier.classify(payload)
        assertThat(result).isNull() // Must be null so transaction rules can parse it
    }

    @Test
    fun classify_identifiesPromotionalOffer() {
        val payload = NotificationPayload(
            title = "Paytm Offers",
            text = "Flat ₹50 cashback on electric bill payment of Rs. 500 or more! Recharge now.",
            postTimestamp = 1732280000000L
        )

        val result = NonTransactionalClassifier.classify(payload)
        assertThat(result).isNotNull()
        assertThat(result?.category).isEqualTo(NonTransactionalCategory.PROMOTIONAL_OFFER)
    }

    @Test
    fun classify_identifiesBillReminder() {
        val payload = NotificationPayload(
            title = "Credit Card Alert",
            text = "Bill generated for card ending 9876. Payment due date is 25-Nov. Total due Rs 4,500.",
            postTimestamp = 1732280000000L
        )

        val result = NonTransactionalClassifier.classify(payload)
        assertThat(result).isNotNull()
        assertThat(result?.category).isEqualTo(NonTransactionalCategory.BILL_REMINDER)
    }
}
