package com.example.notesapp.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val voiceUri: String? = null,
    val imageUri: String? = null,
    val checklistJson: String? = null
)

data class ChecklistItem(
    val text: String,
    var isChecked: Boolean = false
)
