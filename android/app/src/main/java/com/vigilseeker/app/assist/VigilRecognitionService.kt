package com.vigilseeker.app.assist

import android.content.Intent
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Required companion RecognitionService declared in vigil_voice_interaction.xml so Android's
 * VoiceInteractionServiceInfo validates VigilVoiceInteractionService as a full Digital Assistant
 * across Android 10-16. Actual in-overlay speech transcription in QuickAuditActivity explicitly
 * binds to the device's system/Google SpeechRecognizer so Indonesian & English voice queries work
 * seamlessly even while VIGIL is selected as the default Digital Assistant.
 */
class VigilRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_NO_MATCH) }
    }

    override fun onCancel(listener: Callback?) = Unit

    override fun onStopListening(listener: Callback?) {
        runCatching { listener?.error(SpeechRecognizer.ERROR_NO_MATCH) }
    }
}
