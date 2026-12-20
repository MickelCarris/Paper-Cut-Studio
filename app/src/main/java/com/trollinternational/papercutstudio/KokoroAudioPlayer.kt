package com.trollinternational.papercutstudio

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.io.IOException

class KokoroAudioPlayer(
    private val context: Context,
    private val ttsProvider: () -> TextToSpeech?,
    private val ttsReadyProvider: () -> Boolean
) {
    private var mediaPlayer: MediaPlayer? = null

    fun playScene(index: Int, scene: DirectorScene, onSourceUsed: (String) -> Unit) {
        stop()
        val assetName = String.format("audio/scene_%02d.wav", index + 1)

        if (assetExists(assetName)) {
            try {
                val afd = context.assets.openFd(assetName)
                val mp = MediaPlayer().apply {
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    setOnCompletionListener { releasePlayer() }
                    prepare()
                    start()
                }
                mediaPlayer = mp
                onSourceUsed("Kokoro WAV: ${scene.speakerId} ($assetName)")
                return
            } catch (_: IOException) {
                // Fall through to TTS backup
            }
        }

        val tts = ttsProvider()
        if (tts != null && ttsReadyProvider()) {
            val cleaned = stripPrefix(scene.caption, scene.characterName, scene.characterKey)
            val chosenVoice = pickOfflineVoice(tts, scene.speakerId)
            if (chosenVoice != null) {
                tts.voice = chosenVoice
            }
            tts.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, scene.characterKey)
            onSourceUsed("Fallback TTS (missing $assetName)")
        } else {
            onSourceUsed("Missing $assetName and TTS not ready")
        }
    }

    fun stop() {
        releasePlayer()
        ttsProvider()?.stop()
    }

    private fun releasePlayer() {
        mediaPlayer?.run {
            try {
                if (isPlaying) stop()
            } catch (_: IllegalStateException) {
            }
            release()
        }
        mediaPlayer = null
    }

    private fun assetExists(path: String): Boolean {
        return try {
            context.assets.open(path).close()
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun pickOfflineVoice(tts: TextToSpeech, speakerId: String): Voice? {
        val offlineEnVoices = tts.voices
            ?.filter { v ->
                v.locale.language == "en" && !v.isNetworkConnectionRequired()
            }
            ?.sortedBy { it.name }
            ?: return null
        if (offlineEnVoices.isEmpty()) return null

        val preferMale = speakerId.lowercase().startsWith("am_") || speakerId.lowercase().startsWith("bm_")
        val matching = offlineEnVoices.filter { v ->
            val n = v.name.lowercase()
            if (preferMale) {
                n.contains("male") || n.contains("-m-") || n.contains("#male")
            } else {
                n.contains("female") || n.contains("-f-") || n.contains("#female")
            }
        }
        val pool = matching.ifEmpty { offlineEnVoices }
        return pool[kotlin.math.abs(speakerId.lowercase().hashCode()) % pool.size]
    }

    private fun stripPrefix(raw: String, name: String, key: String): String {
        var s = raw.trim()
        listOf(name, key).map { it.trim() }.filter { it.isNotEmpty() }.forEach { p ->
            s = s.replace(Regex("^\\s*${Regex.escape(p)}\\s*[:\\-–—]+\\s*", RegexOption.IGNORE_CASE), "")
        }
        s = s.replace(Regex("^[A-Za-z0-9_ ]{1,24}\\s*:\\s*"), "")
        return s.trim().ifEmpty { raw.trim() }
    }
}
