package com.ayush.bolochat

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

/** Detects message language and translates into the selected supported output language on-device. */
class HindiTranslator {
    private val identifier = LanguageIdentification.getClient()

    fun translate(text: String, targetLanguageTag: String, success: (String) -> Unit, failure: (String) -> Unit) {
        val clean = text.trim()
        if (clean.isBlank()) {
            failure("Enter a message first.")
            return
        }
        val target = TranslateLanguage.fromLanguageTag(targetLanguageTag)
        if (target == null) {
            failure("This output language is not supported.")
            return
        }
        identifier.identifyLanguage(clean)
            .addOnSuccessListener { sourceTag ->
                if (sourceTag == "und") {
                    failure("Could not identify the message language.")
                    return@addOnSuccessListener
                }
                val source = TranslateLanguage.fromLanguageTag(sourceTag)
                if (source == null) {
                    failure("This source language is not supported by the translation engine.")
                    return@addOnSuccessListener
                }
                if (source == target) {
                    success(clean)
                    return@addOnSuccessListener
                }
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(target)
                    .build()
                val client = Translation.getClient(options)
                client.downloadModelIfNeeded(DownloadConditions.Builder().build())
                    .addOnSuccessListener {
                        client.translate(clean)
                            .addOnSuccessListener { translated ->
                                success(translated)
                                client.close()
                            }
                            .addOnFailureListener { error ->
                                failure(error.localizedMessage ?: "Translation failed.")
                                client.close()
                            }
                    }
                    .addOnFailureListener { error ->
                        failure(error.localizedMessage ?: "Could not download the language model. Check internet.")
                        client.close()
                    }
            }
            .addOnFailureListener { error ->
                failure(error.localizedMessage ?: "Language detection failed.")
            }
    }

    fun close() = identifier.close()
}
