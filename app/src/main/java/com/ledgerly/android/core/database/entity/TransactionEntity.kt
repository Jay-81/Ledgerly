package com.ledgerly.android.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "amount_in_paise")
    val amountInPaise: Long,

    @ColumnInfo(name = "type")
    val type: String, // "CREDIT" or "DEBIT"

    @ColumnInfo(name = "payment_mode")
    val paymentMode: String, // "CASH", "UPI", "BANK"

    @ColumnInfo(name = "party_name")
    val partyName: String,

    @ColumnInfo(name = "note")
    val note: String,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long,

    @ColumnInfo(name = "sync_status")
    val syncStatus: String = "LOCAL_ONLY"
)
