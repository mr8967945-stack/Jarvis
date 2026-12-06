package com.prince.jarvis.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prince.jarvis.ai.*
import com.prince.jarvis.voice.SpeechInput
import com.prince.jarvis.voice.SpeechOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

private val Space = Color(0xFF030912)
private val Cyan = Color(0xFF42E8FF)
private val Blue = Color(0xFF168BFF)
private val Muted = Color(0xFF7896A8)
private enum class OrbState { IDLE, LISTENING, THINKING, SPEAKING }

@Composable
fun JarvisApp(hasMicPermission: Boolean, requestMicPermission: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyStore = remember { ApiKeyStore(context) }
    val speechInput = remember { SpeechInput(context) }
    var speechOutput by remember { mutableStateOf<SpeechOutput?>(null) }
    var state by remember { mutableStateOf(OrbState.IDLE) }
    var transcript by remember { mutableStateOf("Systems online. How may I assist you?") }
    var livePartial by remember { mutableStateOf("") }
    var conversation by remember { mutableStateOf(listOf<ChatTurn>()) }
    var engine by remember { mutableStateOf(AiEngine.GEMINI) }
    var geminiKey by remember { mutableStateOf(keyStore.geminiKey()) }
    var claudeKey by remember { mutableStateOf(keyStore.claudeKey()) }
    var geminiModel by remember { mutableStateOf("gemini-2.5-flash") }
    var claudeModel by remember { mutableStateOf("claude-sonnet-4-5") }
    var language by remember { mutableStateOf("auto") }
    var settingsOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var responseJob by remember { mutableStateOf<Job?>(null) }
    val ai = remember { StreamingAiClient() }

    DisposableEffect(context) {
        speechOutput = SpeechOutput(context,
            onPlaybackFinished = { if (state == OrbState.SPEAKING) state = OrbState.IDLE },
            reportError = { error = it })
        onDispose {
            speechInput.stop()
            speechOutput?.shutdown()
        }
    }

    fun beginListening() {
        if (state == OrbState.LISTENING) {
            speechInput.stop()
            state = OrbState.IDLE
            livePartial = ""
            return
        }
        // A deliberate mic tap interrupts queued TTS and cancels the active streaming HTTP call.
        responseJob?.cancel()
        responseJob = null
        speechOutput?.stop()
        if (!hasMicPermission) {
            requestMicPermission()
            error = "Allow microphone access, then tap the microphone again."
            state = OrbState.IDLE
            return
        }
        error = ""
        livePartial = ""
        state = OrbState.LISTENING
        speechInput.start(language, onPartial = { livePartial = it }, onFinal = { phrase ->
            livePartial = ""
            transcript = "You: $phrase"
            state = OrbState.THINKING
            val selectedEngine = engine
            val selectedKey = if (selectedEngine == AiEngine.GEMINI) geminiKey else claudeKey
            val selectedModel = if (selectedEngine == AiEngine.GEMINI) geminiModel else claudeModel
            val historySnapshot = conversation
            responseJob = scope.launch {
                val config = AiConfig(selectedEngine, selectedKey, selectedModel)
                val answer = StringBuilder()
                val sentenceBuffer = StringBuilder()
                try {
                    withContext(Dispatchers.IO) {
                        ai.streamReply(config, historySnapshot, phrase).collect { chunk ->
                            answer.append(chunk)
                            sentenceBuffer.append(chunk)
                            val completed = extractCompleteSentences(sentenceBuffer)
                            if (completed.isNotEmpty()) {
                                withContext(Dispatchers.Main) {
                                    state = OrbState.SPEAKING
                                    speechOutput?.speak(completed, language)
                                }
                            }
                            withContext(Dispatchers.Main) {
                                transcript = "You: $phrase\n\nJarvis: ${answer}"
                            }
                        }
                    }
                    val remainder = sentenceBuffer.toString().trim()
                    if (remainder.isNotEmpty()) {
                        state = OrbState.SPEAKING
                        speechOutput?.speak(remainder, language)
                    } else if (answer.isEmpty()) {
                        state = OrbState.IDLE
                    }
                    conversation = (conversation + ChatTurn("user", phrase) + ChatTurn("assistant", answer.toString())).takeLast(20)
                    transcript = "You: $phrase\n\nJarvis: $answer"
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (t: Exception) {
                    error = t.message ?: "Something went wrong while contacting the AI service."
                    state = OrbState.IDLE
                }
            }
        }, onError = { message -> error = message; state = OrbState.IDLE })
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Space, surface = Color(0xFF071522))) {
        Surface(Modifier.fillMaxSize(), color = Space) {
            if (settingsOpen) {
                SettingsScreen(
                    engine = engine, onEngine = { engine = it },
                    geminiKey = geminiKey, onGeminiKey = { geminiKey = it },
                    claudeKey = claudeKey, onClaudeKey = { claudeKey = it },
                    geminiModel = geminiModel, onGeminiModel = { geminiModel = it },
                    claudeModel = claudeModel, onClaudeModel = { claudeModel = it },
                    language = language, onLanguage = { language = it },
                    onSave = {
                        keyStore.saveGeminiKey(geminiKey)
                        keyStore.saveClaudeKey(claudeKey)
                        settingsOpen = false
                    }, onBack = { settingsOpen = false }
                )
            } else {
                Column(
                    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF061827), Space, Color(0xFF02050A))))
                        .padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("JARVIS", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                            Text("PERSONAL INTELLIGENCE SYSTEM", color = Muted, fontSize = 8.sp, letterSpacing = 2.sp)
                        }
                        TextButton(onClick = { settingsOpen = true }) { Text("SETTINGS", color = Cyan, fontSize = 10.sp) }
                    }
                    Spacer(Modifier.weight(.55f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatusItem("ENGINE", engine.name)
                        StatusItem("VOICE", if (speechOutput != null) "READY" else "STARTING")
                        StatusItem("LINK", if (if (engine == AiEngine.GEMINI) geminiKey.isNotBlank() else claudeKey.isNotBlank()) "KEY SET" else "NO KEY")
                        StatusItem("STATE", state.name)
                    }
                    Spacer(Modifier.height(12.dp))
                    HolographicOrb(state, Modifier.fillMaxWidth().weight(3.2f))
                    Spacer(Modifier.height(8.dp))
                    Text(when (state) {
                        OrbState.IDLE -> "J A R V I S   •   STANDBY"
                        OrbState.LISTENING -> "LISTENING"
                        OrbState.THINKING -> "PROCESSING"
                        OrbState.SPEAKING -> "SPEAKING  •  TAP MIC TO INTERRUPT"
                    }, color = Cyan, fontSize = 10.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(18.dp))
                    Column(Modifier.fillMaxWidth().heightIn(min = 94.dp, max = 150.dp)
                        .border(1.dp, Cyan.copy(alpha = .22f), RoundedCornerShape(16.dp))
                        .background(Color(0xFF071522).copy(alpha = .72f), RoundedCornerShape(16.dp))
                        .padding(14.dp).verticalScroll(rememberScrollState())) {
                        Text("LIVE TRANSMISSION", color = Muted, fontSize = 8.sp, letterSpacing = 2.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(listOf(transcript, livePartial.takeIf { it.isNotBlank() }?.let { "\n\n$it" }.orEmpty()).joinToString(""),
                            color = Color(0xFFD8F6FF), fontSize = 13.sp, lineHeight = 19.sp)
                    }
                    if (error.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(error, color = Color(0xFFFFA5A5), fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.size(72.dp).border(1.5.dp, Cyan.copy(alpha = .8f), CircleShape)
                        .background(Brush.radialGradient(listOf(Cyan.copy(alpha = .28f), Color(0xFF071522))), CircleShape)
                        .clickable { beginListening() }, contentAlignment = Alignment.Center) {
                        Text(if (state == OrbState.LISTENING) "■" else "MIC", color = Color.White,
                            fontSize = if (state == OrbState.LISTENING) 24.sp else 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(if (state == OrbState.SPEAKING) "Tap to interrupt and speak" else "Tap to speak",
                        color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(.25f))
                }
            }
        }
    }
}

private fun extractCompleteSentences(buffer: StringBuilder): String {
    val text = buffer.toString()
    val match = Regex("(?s)^.*?[.!?۔؟।](?:\\s+|$)").find(text) ?: return ""
    val sentence = match.value.trim()
    buffer.delete(0, match.range.last + 1)
    return sentence
}

@Composable
private fun StatusItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = Cyan, fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsScreen(
    engine: AiEngine, onEngine: (AiEngine) -> Unit,
    geminiKey: String, onGeminiKey: (String) -> Unit,
    claudeKey: String, onClaudeKey: (String) -> Unit,
    geminiModel: String, onGeminiModel: (String) -> Unit,
    claudeModel: String, onClaudeModel: (String) -> Unit,
    language: String, onLanguage: (String) -> Unit,
    onSave: () -> Unit, onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Space).verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = onBack) { Text("← BACK", color = Cyan) }
        Text("AI & VOICE SETTINGS", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(18.dp))
        Text("AI PROVIDER", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = engine == AiEngine.GEMINI, onClick = { onEngine(AiEngine.GEMINI) }, label = { Text("Gemini") })
            FilterChip(selected = engine == AiEngine.CLAUDE, onClick = { onEngine(AiEngine.CLAUDE) }, label = { Text("Claude") })
        }
        Spacer(Modifier.height(14.dp))
        Text("GEMINI API KEY", color = Muted, fontSize = 10.sp)
        OutlinedTextField(geminiKey, onGeminiKey, Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            placeholder = { Text("Paste Gemini key") })
        OutlinedTextField(geminiModel, onGeminiModel, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Gemini model") })
        Spacer(Modifier.height(12.dp))
        Text("CLAUDE API KEY", color = Muted, fontSize = 10.sp)
        OutlinedTextField(claudeKey, onClaudeKey, Modifier.fillMaxWidth(), singleLine = true,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            placeholder = { Text("Paste Anthropic key") })
        OutlinedTextField(claudeModel, onClaudeModel, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Claude model") })
        Spacer(Modifier.height(14.dp))
        Text("SPEECH RECOGNITION LANGUAGE", color = Cyan, fontSize = 10.sp, letterSpacing = 1.5.sp)
        listOf("auto" to "Automatic / Hinglish", "ur-PK" to "Urdu (Pakistan)", "ur-IN" to "Urdu (India)", "hi-IN" to "Hindi", "en-US" to "English (US)").forEach { (tag, title) ->
            Row(Modifier.fillMaxWidth().clickable { onLanguage(tag) }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = language == tag, onClick = { onLanguage(tag) })
                Text(title, color = Color(0xFFD8F6FF), fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("API keys are encrypted on this device. You pay the selected provider directly; network access is required for AI replies.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onSave, Modifier.fillMaxWidth()) { Text("SAVE SETTINGS") }
    }
}

@Composable
private fun HolographicOrb(state: OrbState, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(.94f, if (state == OrbState.LISTENING) 1.10f else 1.04f,
        infiniteRepeatable(tween(when (state) { OrbState.IDLE -> 2400; OrbState.LISTENING -> 900; OrbState.THINKING -> 420; OrbState.SPEAKING -> 700 }, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val rotation by transition.animateFloat(0f, 360f,
        infiniteRepeatable(tween(if (state == OrbState.THINKING) 1800 else 11000), RepeatMode.Restart), label = "rotation")
    val wave by transition.animateFloat(.2f, 1f,
        infiniteRepeatable(tween(if (state == OrbState.LISTENING) 950 else 1800), RepeatMode.Reverse), label = "wave")
    Canvas(modifier) {
        val cx = size.width / 2f; val cy = size.height / 2f
        val radius = size.minDimension * .235f; val center = Offset(cx, cy)
        for (i in 0 until 48) {
            val angle = Math.toRadians(i * 7.5); val inner = radius * 1.48f; val outer = radius * (1.66f + (i % 3) * .08f)
            drawLine(Cyan.copy(alpha = .12f), Offset(cx + cos(angle).toFloat()*inner, cy + sin(angle).toFloat()*inner),
                Offset(cx + cos(angle).toFloat()*outer, cy + sin(angle).toFloat()*outer), 1.dp.toPx())
        }
        if (state == OrbState.LISTENING) for (ring in 0..2) {
            val r = radius * (1.42f + wave*.30f + ring*.24f)
            drawCircle(Cyan.copy(alpha = (.34f-ring*.08f)*(1f-wave*.25f)), r, center, style = Stroke(2.dp.toPx()))
        }
        val colors = listOf(Cyan, Blue, Color(0xFF70CFFF))
        for (ring in 0..2) {
            val r = radius*(1.25f+ring*.22f); val start = rotation*(if (ring%2==0) 1f else -1f)+ring*73f
            drawArc(colors[ring].copy(alpha=.75f-ring*.12f), start, 215f-ring*25f, false, Offset(cx-r,cy-r), Size(r*2,r*2), style=Stroke((2.4f-ring*.45f).dp.toPx(), cap=StrokeCap.Round))
            drawArc(colors[ring].copy(alpha=.25f), start+220f, 55f, false, Offset(cx-r,cy-r), Size(r*2,r*2), style=Stroke(1.dp.toPx()))
        }
        drawCircle(Brush.radialGradient(listOf(Color(0xFFB8FAFF).copy(alpha=.9f), Cyan.copy(alpha=.42f), Blue.copy(alpha=.13f), Color.Transparent), center, radius*1.45f*pulse), radius*1.45f*pulse, center)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFE5FFFF), Cyan, Color(0xFF0876C9), Color(0xFF03152B)), Offset(cx-radius*.25f,cy-radius*.30f),radius*1.05f), radius*pulse, center)
        drawCircle(Color.White.copy(alpha=.75f), radius*.055f, Offset(cx-radius*.28f,cy-radius*.33f))
        drawCircle(Cyan.copy(alpha=.65f), radius*1.72f, center, style=Stroke(1.dp.toPx()))
    }
}
