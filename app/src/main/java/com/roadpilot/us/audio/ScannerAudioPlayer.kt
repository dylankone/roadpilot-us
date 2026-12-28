package com.roadpilot.us.audio

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.roadpilot.us.domain.model.ScannerCall
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScannerAudioPlayer(context: Context) {

    private val player = ExoPlayer.Builder(context.applicationContext).build()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentCall = MutableStateFlow<ScannerCall?>(null)
    val currentCall: StateFlow<ScannerCall?> = _currentCall.asStateFlow()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    _isPlaying.value = false
                }
            }
        })
    }

    fun playCall(call: ScannerCall) {
        _currentCall.value = call
        player.setMediaItem(MediaItem.fromUri(call.audioUrl))
        player.prepare()
        player.play()
    }

    fun playStreamUrl(url: String, label: String) {
        _currentCall.value = ScannerCall(
            id = "custom",
            systemShortName = "LIVE",
            talkgroupTag = "STREAM",
            description = label,
            audioUrl = url,
            timestampEpochSec = System.currentTimeMillis() / 1000L,
        )
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.play()
    }

    fun stop() {
        player.stop()
        _isPlaying.value = false
    }

    fun release() {
        player.release()
    }
}
