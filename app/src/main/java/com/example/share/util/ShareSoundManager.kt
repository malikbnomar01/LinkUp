package com.example.share.util

import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object ShareSoundManager {
    private var toneGenerator: ToneGenerator? = null
    private val soundScope = CoroutineScope(Dispatchers.Default)

    init {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        } catch (e: Exception) {
            // Audio subsystem restricted or unavailable
            toneGenerator = null
        }
    }

    fun playClick() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 30)
            } catch (e: Exception) {
                // Ignore audio play errors
            }
        }
    }

    fun playDeviceFound() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 60)
            } catch (e: Exception) {
            }
        }
    }

    fun playSendStart() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_PROMPT, 85)
            } catch (e: Exception) {
            }
        }
    }

    fun playIncomingRequest() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 100)
                delay(120)
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_PROMPT, 120)
            } catch (e: Exception) {
            }
        }
    }

    fun playTransferSuccess() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 70)
                delay(90)
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            } catch (e: Exception) {
            }
        }
    }

    fun playTransferError() {
        soundScope.launch {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 160)
            } catch (e: Exception) {
            }
        }
    }
}
