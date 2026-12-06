package com.prince.jarvis.memory

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

 data class MemoryMessage(val id: String, val conversationId: String, val role: String, val text: String, val createdAt: Long)
 data class MemoryConversation(val id: String, val title: String, val createdAt: Long, val updatedAt: Long)
 data class MemoryFact(val id: String, val fact: String, val createdAt: Long, val updatedAt: Long)

class MemoryRepository(private val dao: JarvisDao, private val crypto: MemoryCrypto = MemoryCrypto()) {
    suspend fun saveConversation(id: String = UUID.randomUUID().toString(), title: String): String {
        val now = System.currentTimeMillis()
        dao.putConversation(ConversationEntity(id, crypto.encrypt(title), now, now))
        return id
    }

    suspend fun saveMessage(conversationId: String, role: String, text: String) {
        require(role in setOf("user", "assistant", "system"))
        val now = System.currentTimeMillis()
        dao.putMessage(MessageEntity(UUID.randomUUID().toString(), conversationId, role, crypto.encrypt(text), now))
    }

    suspend fun saveFact(fact: String, id: String = UUID.randomUUID().toString()) {
        val now = System.currentTimeMillis()
        dao.putFact(MemoryFactEntity(id, crypto.encrypt(fact), now, now))
    }

    fun conversations(): Flow<List<MemoryConversation>> = dao.observeConversations().map { rows ->
        rows.map { MemoryConversation(it.id, crypto.decrypt(it.encryptedTitle), it.createdAt, it.updatedAt) }
    }

    fun messages(conversationId: String): Flow<List<MemoryMessage>> = dao.observeMessages(conversationId).map { rows ->
        rows.map { MemoryMessage(it.id, it.conversationId, it.role, crypto.decrypt(it.encryptedText), it.createdAt) }
    }

    fun facts(): Flow<List<MemoryFact>> = dao.observeFacts().map { rows ->
        rows.map { MemoryFact(it.id, crypto.decrypt(it.encryptedFact), it.createdAt, it.updatedAt) }
    }

    suspend fun deleteConversation(id: String) { dao.deleteMessages(id); dao.deleteConversation(id) }
    suspend fun deleteFact(id: String) = dao.deleteFact(id)
    suspend fun eraseAllMemory() { dao.clearMessages(); dao.clearConversations(); dao.clearFacts() }
}
