package com.ayush.bolochat

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/** Controls Android's installed TTS voices, language, speed, and pitch. */
class HindiVoice(context: Context, private val onVoicesChanged: (List<String>) -> Unit = {}) :
    TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private var engine: TextToSpeech? = null
    private var pendingText: String? = null
    private var languageTag = "hi"
    private var selectedVoiceName = ""
    private var speechRate = 1f
    private var speechPitch = 1f
    private var ready = false

    init {
        val prefs = AppPreferences.store(appContext)
        languageTag = prefs.getString(AppPreferences.KEY_TARGET_LANGUAGE, "hi") ?: "hi"
        selectedVoiceName = prefs.getString(AppPreferences.KEY_VOICE_NAME, "") ?: ""
        speechRate = prefs.getFloat(AppPreferences.KEY_RATE, 1f)
        speechPitch = prefs.getFloat(AppPreferences.KEY_PITCH, 1f)
        engine = TextToSpeech(appContext, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        applyLanguageAndVoice()
        pendingText?.let { pendingText = null; speak(it) }
    }

    fun setLanguage(tag: String) {
        languageTag = tag
        selectedVoiceName = ""
        applyLanguageAndVoice()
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

    private fun outputLocale(): Locale = when (languageTag) {
        "en" -> Locale("en", "IN")
        else -> Locale("hi", "IN")
    }

    private fun applyLanguageAndVoice() {
        val tts = engine ?: return
        val result = tts.setLanguage(outputLocale())
        ready = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
        tts.setSpeechRate(speechRate)
        tts.setPitch(speechPitch)
        val matchingVoices = tts.voices.orEmpty().filter { it.locale.language == outputLocale().language }
        matchingVoices.firstOrNull { it.name == selectedVoiceName }?.let { tts.voice = it }
        onVoicesChanged(matchingVoices.map { it.name })
    }

    fun speak(text: String) {
        if (!ready) {
            pendingText = text
            return
        }
        engine?.speak(text, TextToSpeech.QUEUE_ADD, null, "bolo-${System.nanoTime()}")
    }

    fun stop() {
        pendingText = null
        engine?.stop()
    }

    fun close() {
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
}
