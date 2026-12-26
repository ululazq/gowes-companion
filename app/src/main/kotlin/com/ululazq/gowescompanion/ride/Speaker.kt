package com.ululazq.gowescompanion.ride

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceStatus { OFF, PREPARING, READY, MISSING }

/** Suara petunjuk arah lewat pembaca teks bawaan HP. Musik dikecilkan sebentar selama kalimatnya dibacakan. */
class Speaker(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    private val _status = MutableStateFlow(VoiceStatus.OFF)
    val status = _status.asStateFlow()

    private var engine: TextToSpeech? = null
    private var waiting: String? = null

    @Synchronized
    fun say(text: String) {
        val ready = engine
        if (ready == null) {
            waiting = text
            _status.value = VoiceStatus.PREPARING
            val created = TextToSpeech(context) { result -> prepared(result) }
            // HP tanpa pembaca teks sudah menjawab gagal sebelum baris ini
            if (_status.value == VoiceStatus.MISSING) created.shutdown() else engine = created
        } else if (_status.value == VoiceStatus.PREPARING) {
            waiting = text
        } else if (_status.value == VoiceStatus.READY) {
            speak(ready, text)
        }
    }

    @Synchronized
    fun release() {
        engine?.shutdown()
        engine = null
        waiting = null
        audio.abandonAudioFocusRequest(focus)
        _status.value = VoiceStatus.OFF
    }

    @Synchronized
    private fun prepared(result: Int) {
        val ready = engine
        if (ready == null) {
            if (result != TextToSpeech.SUCCESS && _status.value == VoiceStatus.PREPARING) _status.value = VoiceStatus.MISSING
            return
        }
        val voice = if (result == TextToSpeech.SUCCESS) offlineVoice(ready) else null
        if (voice == null || ready.setVoice(voice) != TextToSpeech.SUCCESS) {
            // Dilepas supaya dicoba lagi setelah user memasang suaranya
            release()
            _status.value = VoiceStatus.MISSING
            return
        }
        ready.setAudioAttributes(attributes)
        ready.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finished(id)
            override fun onStop(id: String?, interrupted: Boolean) = finished(id)

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = finished(id)
        })
        _status.value = VoiceStatus.READY
        waiting?.let { speak(ready, it) }
        waiting = null
    }

    /** Suara daring mengirim kalimatnya ke server, jadi hanya suara yang sudah terpasang di HP yang dipakai. */
    private fun offlineVoice(engine: TextToSpeech): Voice? = try {
        engine.voices.orEmpty()
            .filter { it.locale.isO3Language == INDONESIAN && !it.isNetworkConnectionRequired }
            .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
            .maxByOrNull { it.quality }
    } catch (_: RuntimeException) {
        // Sebagian mesin suara bawaan pabrik gagal menyebutkan daftarnya
        null
    }

    private var turn = 0

    private fun speak(engine: TextToSpeech, text: String) {
        audio.requestAudioFocus(focus)
        turn++
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "$turn")
    }

    /** Kalimat lama yang dipotong kalimat baru tidak boleh melepas giliran suara yang baru. */
    @Synchronized
    private fun finished(id: String?) {
        if (id == "$turn") audio.abandonAudioFocusRequest(focus)
    }

    private companion object {
        val INDONESIAN: String = Locale.forLanguageTag("id").isO3Language
    }
}
