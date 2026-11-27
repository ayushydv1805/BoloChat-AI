package com.ayush.bolochat

import android.content.ComponentName
import android.content.Context
import android.provider.Settings

object AppPreferences {
    const val PREFS = "bolo_chat_settings"
    const val KEY_AUTO_READ = "auto_read"
    const val KEY_PAUSED = "paused"
    const val KEY_RATE = "speech_rate"
    const val KEY_PITCH = "speech_pitch"
    const val KEY_TARGET_LANGUAGE = "target_language"
    const val KEY_VOICE_NAME = "voice_name"
    const val KEY_INCOMING_ONLY = "incoming_only"
    const val KEY_ALLOW_LIST_ONLY = "allow_list_only"
    const val KEY_ALLOWED_CONTACTS = "allowed_contacts"
    const val KEY_LAST_READER_STATUS = "last_reader_status"

    fun store(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isReaderEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val expected = ComponentName(context, WhatsAppAccessibilityService::class.java)
        val components = enabled.split(':').mapNotNull { ComponentName.unflattenFromString(it) }
        val master = Settings.Secure.getInt(
            context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0
        ) == 1
        return master && components.any { it == expected }
    }
}
