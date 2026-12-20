package com.trollinternational.papercutstudio

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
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
            speakSceneLine(tts, currentSpeaker, cleaned)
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

    private fun stripPrefix(raw: String, name: String, key: String): String {
        var s = raw.trim()
        listOf(name, key).map { it.trim() }.filter { it.isNotEmpty() }.forEach { p ->
            s = s.replace(Regex("^\\s*${Regex.escape(p)}\\s*[:\\-–—]+\\s*", RegexOption.IGNORE_CASE), "")
        }
        s = s.replace(Regex("^[A-Za-z0-9_ ]{1,24}\\s*:\\s*"), "")
        return s.trim().ifEmpty { raw.trim() }
    }

private fun speakSceneLine(tts: android.speech.tts.TextToSpeech, speaker: String, line: String) {
    val cleanLine = line.replace(Regex("^\\s*${Regex.escape(speaker)}\\s*:\\s*", RegexOption.IGNORE_CASE), "").trim()
    val (pitch, rate, preferFemale) = when (speaker.lowercase()) {
        "grandma" -> Triple(0.82f, 0.88f, true)
        "narrator" -> Triple(0.95f, 0.96f, false)
        else -> Triple(1.08f, 1.02f, true)
    }
    val chosenVoice = tts.voices?.firstOrNull { v ->
        val n = v.name.lowercase()
        val matchLang = v.locale.language == "en"
        val matchGender = if (preferFemale) {
            n.contains("female") || n.contains("f-") || n.contains("heart") || n.contains("tfs")
        } else {
            n.contains("male") || n.contains("m-") || n.contains("george") || n.contains("tms")
        }
        matchLang && matchGender && !v.networkConnectionRequired
    }
    if (chosenVoice != null) tts.voice = chosenVoice
    tts.setPitch(pitch)
    tts.setSpeechRate(rate)
    tts.speak(cleanLine, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "scene_line")
}

}
