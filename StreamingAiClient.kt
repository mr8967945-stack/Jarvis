package com.prince.jarvis.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/** Streaming SSE client for Gemini and Claude. API keys are supplied at runtime, never compiled in. */
class StreamingAiClient : AiProvider {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    override fun streamReply(config: AiConfig, history: List<ChatTurn>, userText: String): Flow<String> = flow {
        require(config.apiKey.isNotBlank()) {
            "Add your ${config.engine.name.lowercase()} API key in Settings."
        }
        when (config.engine) {
            AiEngine.GEMINI -> streamGemini(config, history, userText) { emit(it) }
            AiEngine.CLAUDE -> streamClaude(config, history, userText) { emit(it) }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun streamGemini(
        config: AiConfig,
        history: List<ChatTurn>,
        userText: String,
        emitText: suspend (String) -> Unit
    ) {
        val contents = JSONArray()
        (history + ChatTurn("user", userText)).takeLast(20).forEach { turn ->
            val role = if (turn.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().put("role", role).put(
                    "parts", JSONArray().put(JSONObject().put("text", turn.text))
                )
            )
        }
        val systemPrompt = "You are a warm, witty, slightly playful assistant. Give short, direct answers. Reply in the user's language. Be honest, respectful and concise."
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 2048))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${config.model}:streamGenerateContent?alt=sse&key=${config.apiKey}"
        val request = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        sseEvents(request).collect { event ->
            val json = runCatching { JSONObject(event) }.getOrNull() ?: return@collect
            val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: return@collect
            for (index in 0 until parts.length()) {
                val text = parts.optJSONObject(index)?.optString("text").orEmpty()
                if (text.isNotEmpty()) emitText(text)
            }
        }
    }

    private suspend fun streamClaude(
        config: AiConfig,
        history: List<ChatTurn>,
        userText: String,
        emitText: suspend (String) -> Unit
    ) {
        val messages = JSONArray()
        (history + ChatTurn("user", userText)).takeLast(20).forEach { turn ->
            messages.put(
                JSONObject()
                    .put("role", if (turn.role == "assistant") "assistant" else "user")
                    .put("content", turn.text)
            )
        }
        val body = JSONObject()
            .put("model", config.model)
            .put("max_tokens", 2048)
            .put("stream", true)
            .put("system", "You are a warm, witty, slightly playful assistant. Give short, direct answers. Reply in the user's language. Be honest, respectful and concise.")
            .put("messages", messages)
        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", config.apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        sseEvents(request).collect { event ->
            val json = runCatching { JSONObject(event) }.getOrNull() ?: return@collect
            if (json.optString("type") == "content_block_delta") {
                val text = json.optJSONObject("delta")?.optString("text").orEmpty()
                if (text.isNotEmpty()) emitText(text)
            }
        }
    }

    /** Cancelling the Flow cancels the underlying OkHttp call, enabling prompt barge-in. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun sseEvents(request: Request): Flow<String> = callbackFlow {
        val call = http.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    if (!res.isSuccessful) {
                        val message = res.body?.string().orEmpty().take(700)
                        close(IllegalStateException("AI request failed (${res.code}): $message"))
                        return
                    }
                    val responseBody = res.body
                    if (responseBody == null) {
                        close(IllegalStateException("The AI server returned an empty response."))
                        return
                    }
                    try {
                        BufferedReader(InputStreamReader(responseBody.byteStream())).use { reader ->
                            val data = StringBuilder()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.startsWith("data:")) {
                                    val value = line.removePrefix("data:").trim()
                                    if (value == "[DONE]") break
                                    if (data.isNotEmpty()) data.append('\n')
                                    data.append(value)
                                } else if (line.isBlank() && data.isNotEmpty()) {
                                    trySend(data.toString())
                                    data.clear()
                                }
                            }
                            if (data.isNotEmpty()) trySend(data.toString())
                        }
                        close()
                    } catch (t: Throwable) {
                        close(t)
                    }
                }
            }
        })
        awaitClose { call.cancel() }
    }
}
