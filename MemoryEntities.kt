package com.prince.jarvis.memory

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Ciphertext only: message content is encrypted before it reaches Room. */
@Entity(tableName = "messages", indices = [Index("conversationId"), Index("createdAt")])
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val encryptedText: String,
    val createdAt: Long
)

@Entity(tableName = "conversations", indices = [Index("updatedAt")])
data class ConversationEntity(
    @PrimaryKey val id: String,
    val encryptedTitle: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "memory_facts", indices = [Index("updatedAt")])
data class MemoryFactEntity(
    @PrimaryKey val id: String,
    val encryptedFact: String,
    val createdAt: Long,
    val updatedAt: Long
)
