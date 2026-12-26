package com.ululazq.gowescompanion.ride

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** [from] nama paket app pengirimnya. Kosong kalau tidak diketahui. */
data class BandSignal(val at: Long, val what: String, val from: String?)

/** Mencatat tombol apa saja dari band yang sampai ke app. Tidak pernah menyentuh data ride. */
class BandProbe(private val context: Context, private val notifier: RideNotifier) {
    private val _signals = MutableStateFlow<List<BandSignal>>(emptyList())
    val signals = _signals.asStateFlow()

    private val _listening = MutableStateFlow(false)
    val listening = _listening.asStateFlow()

    private var session: MediaSession? = null
    private var silence: AudioTrack? = null

    fun record(what: String, from: String? = null) =
        _signals.update { (listOf(BandSignal(System.currentTimeMillis(), what, from)) + it).take(MAX_SIGNALS) }

    /** Dipanggil dari thread utama, karena callback sesi memakai looper pemanggilnya. */
    fun startMusicButtons() {
        if (session != null) return
        val session = MediaSession(context, "tes-band")
        session.setCallback(object : MediaSession.Callback() {
            override fun onSkipToNext() = record("Tombol lagu berikutnya", session.sender())
            override fun onSkipToPrevious() = record("Tombol lagu sebelumnya", session.sender())
            override fun onPlay() = record("Tombol putar", session.sender())
            override fun onPause() = record("Tombol jeda", session.sender())
        })
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Berikutnya: sudah makan")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Sebelumnya: sudah minum")
                .build(),
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE,
                )
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build(),
        )
        session.isActive = true
        this.session = session
        silence = silentTrack().also { it.play() }
        notifier.showMusicTest(session.sessionToken)
        _listening.value = true
    }

    fun stopMusicButtons() {
        silence?.release()
        silence = null
        session?.release()
        session = null
        notifier.cancelMusicTest()
        _listening.value = false
    }

    private fun MediaSession.sender(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) currentControllerInfo.packageName else null

    /** Android memberikan tombol musik ke app yang terakhir memutar suara, jadi yang diputar hening. */
    private fun silentTrack(): AudioTrack {
        val pcm = ShortArray(SAMPLE_RATE)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * Short.SIZE_BYTES)
            .build()
        track.write(pcm, 0, pcm.size)
        track.setLoopPoints(0, pcm.size, -1)
        return track
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val MAX_SIGNALS = 12
    }
}
