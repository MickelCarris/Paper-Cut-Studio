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

    fun sceneAssetPath(index: Int): String = String.format("audio/scene_%02d.wav", index + 1)

    fun hasSceneWav(index: Int): Boolean = assetExists(sceneAssetPath(index))

    fun playScene(
        index: Int,
        scene: DirectorScene,
        onSourceUsed: (String) -> Unit
    ) {
        stop()
        val assetName = sceneAssetPath(index)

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
                onSourceUsed("Kokoro WAV: ${scene.voiceId} ($assetName)")
                return
            } catch (_: IOException) {
                // Fall back to offline TTS
            }
        }

        val tts = ttsProvider()
        if (tts != null && ttsReadyProvider()) {
            val cleaned = StoryImporter.stripSpeakerPrefix(scene.line, scene.speaker)
            val chosenVoice = pickOfflineVoice(tts, scene.voiceId)
            if (chosenVoice != null) {
                tts.voice = chosenVoice
            }
            configureProsody(tts, scene.voiceId)
            tts.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, scene.sceneId)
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

    private fun configureProsody(tts: TextToSpeech, voiceId: String) {
        when (voiceId.lowercase()) {
            "af_heart" -> {
                tts.setSpeechRate(1.04f)
                tts.setPitch(1.16f)
            }
            "am_liam" -> {
                tts.setSpeechRate(1.06f)
                tts.setPitch(0.94f)
            }
            "bm_george" -> {
                tts.setSpeechRate(0.90f)
                tts.setPitch(0.80f)
            }
            "am_puck" -> {
                tts.setSpeechRate(1.14f)
                tts.setPitch(1.22f)
            }
            else -> {
                tts.setSpeechRate(1.0f)
                tts.setPitch(1.0f)
            }
        }
    }

    private fun pickOfflineVoice(tts: TextToSpeech, voiceId: String): Voice? {
        val offlineEnVoices = tts.voices
            ?.filter { v -> v.locale.language == "en" && !v.isNetworkConnectionRequired() }
            ?.sortedBy { it.name }
            ?: return null
        if (offlineEnVoices.isEmpty()) return null

        val lower = voiceId.lowercase()
        val preferMale = lower.startsWith("am_") || lower.startsWith("bm_")
        val matching = offlineEnVoices.filter { v ->
            val n = v.name.lowercase()
            if (preferMale) {
                n.contains("male") || n.contains("-m-") || n.contains("#male")
            } else {
                n.contains("female") || n.contains("-f-") || n.contains("#female")
            }
        }
        val pool = matching.ifEmpty { offlineEnVoices }
        return pool[kotlin.math.abs(lower.hashCode()) % pool.size]
    }
}
