package com.ayush.bolochat

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.ArrayDeque
import java.util.Locale

/** Controls installed Android TTS voices, language, speed, pitch, and speech cancellation. */
class HindiVoice(context: Context, private val onVoicesChanged: (List<String>) -> Unit = {}) :
    TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null
    private val pendingTexts = ArrayDeque<String>()
    private var languageTag = "hi"
    private var selectedVoiceName = ""
    private var speechRate = 1f
    private var speechPitch = 1f
    private var initialized = false
    private var ready = false
    private var statusListener: (String) -> Unit = {}

    init {
        val prefs = AppPreferences.store(appContext)
        languageTag = prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi"
        selectedVoiceName = prefs.getString(AppPreferences.KEY_VOICE_NAME, "") ?: ""
        speechRate = prefs.getFloat(AppPreferences.KEY_RATE, 1f)
        speechPitch = prefs.getFloat(AppPreferences.KEY_PITCH, 1f)
        engine = TextToSpeech(appContext, this)
    }

    fun setStatusListener(listener: (String) -> Unit) {
        statusListener = listener
    }

    override fun onInit(status: Int) {
        initialized = true
        if (status != TextToSpeech.SUCCESS) {
            ready = false
            pendingTexts.clear()
            reportStatus("Android text-to-speech could not start. Check the phone's speech engine.")
            return
        }
        if (applyLanguageAndVoice()) drainPendingTexts()
    }

    fun setLanguage(tag: String) {
        languageTag = tag
        selectedVoiceName = ""
        if (applyLanguageAndVoice()) drainPendingTexts()
    }

    fun setVoiceName(name: String) {
        selectedVoiceName = name
        applyLanguageAndVoice()
    }

    fun setRate(value: Float) {
        speechRate = value.coerceIn(0.70f, 1.35f)
        engine?.setSpeechRate(speechRate)
    }

    fun setPitch(value: Float) {
        speechPitch = value.coerceIn(0.75f, 1.25f)
        engine?.setPitch(speechPitch)
    }

    fun availableVoiceNames(): List<String> {
        val language = outputLocale().language
        return engine?.voices.orEmpty()
            .filter { it.locale.language == language }
            .sortedWith(compareBy<Voice> { it.isNetworkConnectionRequired }.thenBy { it.name })
            .map { it.name }
    }

    private fun outputLocale(): Locale =
        if (languageTag == "en") Locale("en", "IN") else Locale("hi", "IN")

    private fun applyLanguageAndVoice(): Boolean {
        if (!initialized) return false
        val tts = engine ?: return false
        val result = tts.setLanguage(outputLocale())
        ready = result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED
        if (!ready) {
            pendingTexts.clear()
            reportStatus("The selected speech language is missing. Install a Hindi or English voice in Android settings.")
            onVoicesChanged(emptyList())
            return false
        }

        tts.setSpeechRate(speechRate)
        tts.setPitch(speechPitch)
        val matching = tts.voices.orEmpty().filter {
            it.locale.language == outputLocale().language
        }
        matching.firstOrNull { it.name == selectedVoiceName }?.let { tts.voice = it }
        onVoicesChanged(matching.map { it.name })
        return true
    }

    /**
     * Returns true when the text is accepted either by Android TTS or by the bounded startup queue.
     */
    fun speak(text: String): Boolean {
        if (text.isBlank()) return false
        if (!initialized) {
            if (pendingTexts.size >= MAX_PENDING_TTS) {
                reportStatus("Speech is still starting and its short waiting queue is full.")
                return false
            }
            pendingTexts.addLast(text)
            return true
        }
        if (!ready) {
            reportStatus("The selected speech language is unavailable. Install its voice in Android settings.")
            return false
        }
        return enqueueWithEngine(text)
    }

    private fun drainPendingTexts() {
        while (ready && pendingTexts.isNotEmpty()) {
            if (!enqueueWithEngine(pendingTexts.removeFirst())) {
                pendingTexts.clear()
                return
            }
        }
    }

    private fun enqueueWithEngine(text: String): Boolean {
        val result = engine?.speak(
            text,
            TextToSpeech.QUEUE_ADD,
            null,
            "bolo-" + System.nanoTime()
        ) ?: TextToSpeech.ERROR
        if (result != TextToSpeech.SUCCESS) {
            reportStatus("Android could not queue speech. Check the phone's text-to-speech engine.")
            return false
        }
        return true
    }

    private fun reportStatus(message: String) {
        statusListener(message)
    }

    fun stop() {
        pendingTexts.clear()
        engine?.stop()
    }

    fun close() {
        stop()
        engine?.shutdown()
        engine = null
        initialized = false
        ready = false
    }

    companion object {
        private const val MAX_PENDING_TTS = 25
    }
}
