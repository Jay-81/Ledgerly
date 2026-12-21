package com.ledgerly.android.core.backup

import com.ledgerly.android.domain.model.AppThemeMode
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.TransactionType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

class BackupSerializationException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

@Singleton
class BackupSerializer @Inject constructor() {

    fun serialize(payload: BackupPayload): ByteArray {
        val root = JSONObject().apply {
            put("formatVersion", payload.formatVersion)
            put("schemaVersion", payload.schemaVersion)
            put("exportedAtEpochMs", payload.exportedAtEpochMs)
            put("appVersionName", payload.appVersionName)
            put("preferences", JSONObject().apply {
                put("selectedLanguage", payload.preferences.selectedLanguage)
                put("onboardingCompleted", payload.preferences.onboardingCompleted)
                put("bankSmsCaptureEnabled", payload.preferences.bankSmsCaptureEnabled)
                put("themeMode", payload.preferences.themeMode)
            })
            put("transactions", JSONArray().apply {
                payload.transactions.forEach { tx ->
                    put(JSONObject().apply {
                        put("id", tx.id)
                        put("amountInPaise", tx.amountInPaise)
                        put("type", tx.type)
                        put("paymentMode", tx.paymentMode)
                        put("partyName", tx.partyName)
                        put("note", tx.note)
                        put("timestamp", tx.timestamp)
                        put("syncStatus", tx.syncStatus)
                    })
                }
            })
            put("notificationInbox", JSONArray().apply {
                payload.notificationInbox.forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("postTimestamp", item.postTimestamp)
                        putNullableString("sourcePackage", item.sourcePackage)
                        putNullableString("direction", item.direction)
                        putNullableLong("amountInPaise", item.amountInPaise)
                        put("currency", item.currency)
                        putNullableString("partyName", item.partyName)
                        putNullableString("paymentMode", item.paymentMode)
                        putNullableString("dedupToken", item.dedupToken)
                        put("status", item.status)
                        put("parseResultType", item.parseResultType)
                        put("reviewStatus", item.reviewStatus)
                        putNullableLong("associatedTransactionId", item.associatedTransactionId)
                        putNullableString("ruleIdentifier", item.ruleIdentifier)
                        putNullableString("settlementEvidence", item.settlementEvidence)
                        put("explanation", item.explanation)
                        put("createdAt", item.createdAt)
                    })
                }
            })
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    fun deserialize(bytes: ByteArray): BackupPayload {
        try {
            val root = JSONObject(String(bytes, Charsets.UTF_8))

            val formatVersion = root.getInt("formatVersion")
            if (formatVersion <= 0 || formatVersion > BackupFormat.CURRENT_FORMAT_VERSION) {
                throw BackupSerializationException("Unsupported backup format version: $formatVersion")
            }

            val schemaVersion = root.getInt("schemaVersion")
            if (schemaVersion <= 0 || schemaVersion > BackupFormat.SUPPORTED_DB_SCHEMA_VERSION) {
                throw BackupSerializationException("Incompatible database schema version: $schemaVersion")
            }

            val exportedAtEpochMs = root.getLong("exportedAtEpochMs")
            val appVersionName = root.optString("appVersionName", "")

            val prefsObj = root.getJSONObject("preferences")
            val preferences = BackupPreferences(
                selectedLanguage = prefsObj.getString("selectedLanguage"),
                onboardingCompleted = prefsObj.getBoolean("onboardingCompleted"),
                bankSmsCaptureEnabled = prefsObj.optBoolean("bankSmsCaptureEnabled", false),
                themeMode = AppThemeMode.fromStored(prefsObj.optString("themeMode", AppThemeMode.SYSTEM.name)).name
            )

            val txArray = root.getJSONArray("transactions")
            val transactions = buildList(txArray.length()) {
                for (i in 0 until txArray.length()) {
                    val obj = txArray.getJSONObject(i)
                    val id = obj.getLong("id")
                    val amount = obj.getLong("amountInPaise")
                    val type = obj.getString("type")
                    val paymentMode = obj.getString("paymentMode")
                    val timestamp = obj.getLong("timestamp")

                    if (amount <= 0L) {
                        throw BackupSerializationException("Invalid transaction amount at index $i")
                    }
                    if (timestamp < 0L) {
                        throw BackupSerializationException("Invalid transaction timestamp at index $i")
                    }
                    if (TransactionType.entries.none { it.name == type }) {
                        throw BackupSerializationException("Invalid transaction type '$type' at index $i")
                    }
                    if (PaymentMode.entries.none { it.name == paymentMode }) {
                        throw BackupSerializationException("Invalid payment mode '$paymentMode' at index $i")
                    }

                    add(
                        BackupTransaction(
                            id = id,
                            amountInPaise = amount,
                            type = type,
                            paymentMode = paymentMode,
                            partyName = obj.optString("partyName", ""),
                            note = obj.optString("note", ""),
                            timestamp = timestamp,
                            syncStatus = obj.optString("syncStatus", "LOCAL_ONLY")
                        )
                    )
                }
            }

            val inboxArray = root.optJSONArray("notificationInbox") ?: JSONArray()
            val inboxItems = buildList(inboxArray.length()) {
                for (i in 0 until inboxArray.length()) {
                    val obj = inboxArray.getJSONObject(i)
                    add(
                        BackupNotificationInboxItem(
                            id = obj.getLong("id"),
                            postTimestamp = obj.getLong("postTimestamp"),
                            sourcePackage = obj.optNullableString("sourcePackage"),
                            direction = obj.optNullableString("direction"),
                            amountInPaise = obj.optNullableLong("amountInPaise"),
                            currency = obj.optString("currency", "INR"),
                            partyName = obj.optNullableString("partyName"),
                            paymentMode = obj.optNullableString("paymentMode"),
                            dedupToken = obj.optNullableString("dedupToken"),
                            status = obj.getString("status"),
                            parseResultType = obj.getString("parseResultType"),
                            reviewStatus = obj.getString("reviewStatus"),
                            associatedTransactionId = obj.optNullableLong("associatedTransactionId"),
                            ruleIdentifier = obj.optNullableString("ruleIdentifier"),
                            settlementEvidence = obj.optNullableString("settlementEvidence"),
                            explanation = obj.optString("explanation", ""),
                            createdAt = obj.optLong("createdAt", obj.getLong("postTimestamp"))
                        )
                    )
                }
            }

            return BackupPayload(
                formatVersion = formatVersion,
                schemaVersion = schemaVersion,
                exportedAtEpochMs = exportedAtEpochMs,
                appVersionName = appVersionName,
                preferences = preferences,
                transactions = transactions,
                notificationInbox = inboxItems
            )
        } catch (e: BackupSerializationException) {
            throw e
        } catch (e: JSONException) {
            throw BackupSerializationException("Corrupted or invalid backup payload.", e)
        }
    }

    private fun JSONObject.putNullableString(key: String, value: String?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putNullableLong(key: String, value: Long?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        return if (!has(key) || isNull(key)) null else getString(key)
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        return if (!has(key) || isNull(key)) null else getLong(key)
    }
}
