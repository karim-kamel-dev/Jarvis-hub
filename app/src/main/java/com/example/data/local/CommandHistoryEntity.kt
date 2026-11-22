package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "command_history")
data class CommandHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val command: String,
    val workingDir: String,
    val source: String,
    val status: String,
    val outputExcerpt: String,
    val timestampMs: Long = System.currentTimeMillis()
)
