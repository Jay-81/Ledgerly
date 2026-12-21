package com.ledgerly.android.core.parser.sms

import com.ledgerly.android.core.parser.sms.indbnk.IndianBankSmsGrammarSet

/**
 * Registry of bank-specific SMS grammars.
 *
 * Production policy:
 * Only banks with verified, observed message formats are registered here.
 * Synthetic test fixtures for other banks must never be registered in production.
 */
class BankSmsGrammarRegistry(
    private val grammarsByBankId: Map<String, BankSmsGrammar> = mapOf(
        "INDIAN_BANK" to IndianBankSmsGrammarSet()
    )
) {

    fun parse(
        normalizedBody: String,
        context: BankSmsContext
    ): BankSmsParseResult {
        val grammar = grammarsByBankId[context.bankId] ?: return BankSmsParseResult.Unrecognized
        return grammar.parse(normalizedBody, context)
    }

    fun hasGrammarForBank(bankId: String): Boolean = grammarsByBankId.containsKey(bankId)
}
