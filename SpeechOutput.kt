package com.prince.jarvis.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class SpeechOutput(
    context: Context,
    private val onPlaybackFinished: () -> Unit,
    private val reportError: (String) -> Unit
) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private val pendingUtterances = AtomicInteger(0)

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) reportError("Text-to-speech could not start on this device.")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                if (pendingUtterances.decrementAndGet() <= 0) {
                    pendingUtterances.set(0)
                    onPlaybackFinished()
                }
            }

            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) {
                reportError("Speech playback failed.")
                if (pendingUtterances.decrementAndGet() <= 0) {
                    pendingUtterances.set(0)
                    onPlaybackFinished()
                }
            }
        })
    }

    fun speak(text: String, language: String = "auto", rate: Float = 1f, pitch: Float = 1f) {
        if (!ready || text.isBlank()) return
        val locale = chooseLocale(text, language)
        val result = tts?.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale.getDefault())
        }
        tts?.setSpeechRate(rate.coerceIn(.75f, 1.25f))
        tts?.setPitch(pitch.coerceIn(.8f, 1.2f))
        val id = UUID.randomUUID().toString()
        pendingUtterances.incrementAndGet()
        val queued = tts?.speak(text, TextToSpeech.QUEUE_ADD, null, id)
        if (queued == TextToSpeech.ERROR) {
            if (pendingUtterances.decrementAndGet() <= 0) {
                pendingUtterances.set(0)
                onPlaybackFinished()
            }
            reportError("Android could not queue speech playback.")
        }
    }

    fun stop() {
        tts?.stop()
        pendingUtterances.set(0)
        onPlaybackFinished()
    }

    fun shutdown() {
        tts?.stop()
        pendingUtterances.set(0)
        tts?.shutdown()
        tts = null
    }

    private fun chooseLocale(text: String, requested: String): Locale {
        if (requested != "auto") return Locale.forLanguageTag(requested)
        val urduChars = text.any { it in '\u0600'..'\u06FF' }
        val devanagari = text.any { it in '\u0900'..'\u097F' }
        return when {
            urduChars -> Locale.forLanguageTag("ur-PK")
            devanagari -> Locale.forLanguageTag("hi-IN")
            else -> Locale.forLanguageTag("en-US")
        }
    }
}
