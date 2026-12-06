package com.prince.jarvis.ai

import kotlinx.coroutines.flow.Flow

enum class AiEngine { GEMINI, CLAUDE }

data class ChatTurn(val role: String, val text: String)

data class AiConfig(
    val engine: AiEngine,
    val apiKey: String,
    val model: String
)

interface AiProvider {
    fun streamReply(config: AiConfig, history: List<ChatTurn>, userText: String): Flow<String>
}
