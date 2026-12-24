package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "diagnostics")
data class DiagnosticEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val make: String,
    val model: String,
    val year: String,
    val obdCode: String,
    val symptoms: String,
    val overallUrgency: String,
    val systemSummary: String,
    val languageCode: String,
    val reportJson: String
)
