package com.ledgerly.android.core.parser.rules

import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult

/**
 * Interface representing a deterministic, explainable grammar parsing rule.
 * Pure Kotlin, zero Android UI/Framework imports.
 */
interface GrammarRule {
    /** Unique rule identifier for audit and explainability */
    val ruleId: String

    /** Human-readable description of the template family */
    val description: String

    /** Evaluation priority (higher priority evaluated first) */
    val priority: Int

    /** Quick pre-match check to determine if the rule is applicable */
    fun canHandle(payload: NotificationPayload): Boolean

    /** Evaluates and parses the payload */
    fun evaluate(payload: NotificationPayload): ParserResult
}
