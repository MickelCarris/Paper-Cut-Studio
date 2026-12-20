package com.trollinternational.papercutstudio

import android.content.ContentValues
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var scenes: List<DirectorScene> = emptyList()
    private var activeIndex = 0
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var cachedVoices: List<Voice> = emptyList()
    private lateinit var kokoroPlayer: KokoroAudioPlayer

    private lateinit var previewView: ImageView
    private lateinit var infoText: TextView
    private lateinit var captionText: TextView
    private lateinit var statusText: TextView
    private lateinit var makeVideoBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        kokoroPlayer = KokoroAudioPlayer(
            context = this,
            ttsProvider = { tts },
            ttsReadyProvider = { ttsReady }
        )
        scenes = DirectorEngine.loadStoryScenes(this)
        buildUi()
        renderPreview(0)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            cachedVoices = tts?.voices
                ?.filter { it.locale.language == "en" && !it.networkConnectionRequired }
                ?.sortedBy { it.name }
                ?: emptyList()
            ttsReady = true
        }
    }

    private fun cardBg(fillHex: String, strokeHex: String? = null, radiusDp: Float = 16f): GradientDrawable {
        val density = resources.displayMetrics.density
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = radiusDp * density
            if (strokeHex != null) {
                setStroke((1.5f * density).toInt(), Color.parseColor(strokeHex))
            }
        }
    }

    private fun buildUi() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F7F1E5"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(32))
        }

        val title = TextView(this).apply {
            text = "PaperCut Studio"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E242B"))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val subtitle = TextView(this).apply {
            text = "Warm Storyboard & Kokoro Voice Director"
            textSize = 13f
            setTextColor(Color.parseColor("#6B6257"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, dp(14))
        }

        val previewCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#FFFDF9", "#D8CEBE", 18f)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val previewHeight = (resources.displayMetrics.widthPixels * 9f / 16f).toInt().coerceAtLeast(dp(190))
        previewView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, previewHeight)
            setBackgroundColor(Color.parseColor("#EFE7D8"))
            scaleType = ImageView.ScaleType.FIT_CENTER
            clipToOutline = true
        }

        captionText = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#1E242B"))
            setBackgroundColor(Color.parseColor("#F3ECE0"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        previewCard.addView(previewView)
        previewCard.addView(captionText)

        infoText = TextView(this).apply {
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#3B424C"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        fun makeNavButton(label: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 13f
                isAllCaps = false
                setTextColor(Color.parseColor("#1E242B"))
                background = cardBg("#FFFDF9", "#C7B9A5", 12f)
                setOnClickListener { onClick() }
            }
        }

        val prevBtn = makeNavButton("Prev Scene") {
            if (scenes.isNotEmpty()) {
                kokoroPlayer.stop()
                activeIndex = (activeIndex - 1).coerceAtLeast(0)
                renderPreview(activeIndex)
            }
        }
        val voiceBtn = makeNavButton("Test Voice") {
            if (scenes.isNotEmpty()) speakScene(scenes[activeIndex])
        }
        val nextBtn = makeNavButton("Next Scene") {
            if (scenes.isNotEmpty()) {
                kokoroPlayer.stop()
                activeIndex = (activeIndex + 1).coerceAtMost(scenes.lastIndex)
                renderPreview(activeIndex)
            }
        }

        listOf(prevBtn, voiceBtn, nextBtn).forEachIndexed { idx, btn ->
            btn.layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                if (idx < 2) marginEnd = dp(8)
            }
            navRow.addView(btn)
        }

        makeVideoBtn = Button(this).apply {
            text = "Make Paper-Cut Video (MP4)"
            textSize = 15f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            background = cardBg("#C85A32", null, 14f)
            setTextColor(Color.parseColor("#FFFDF9"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(54)
            )
            setOnClickListener {
                if (scenes.isEmpty()) return@setOnClickListener
                kokoroPlayer.stop()
                makeVideoBtn.isEnabled = false
                statusText.text = "Rendering animated paper-cut MP4..."
                thread {
                    try {
                        val outName = exportVideo(scenes)
                        runOnUiThread {
                            statusText.text = "Saved to Movies: $outName"
                            makeVideoBtn.isEnabled = true
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            statusText.text = "Export error: ${e.message}"
                            makeVideoBtn.isEnabled = true
                        }
                    }
                }
            }
        }

        statusText = TextView(this).apply {
            text = "Loaded ${scenes.size} scenes • Ready for Kokoro WAVs"
            textSize = 13f
            setTextColor(Color.parseColor("#2F6F5E"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(previewCard)
        root.addView(infoText)
        root.addView(navRow)
        root.addView(makeVideoBtn)
        root.addView(statusText)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun stripSpeakerPrefix(raw: String, characterName: String, characterKey: String): String {
        var cleaned = raw.trim()
        val prefixes = listOfNotNull(characterName, characterKey)
            .map { Regex.escape(it.trim()) }
            .filter { it.isNotEmpty() }

        for (prefix in prefixes) {
            cleaned = cleaned.replace(
                Regex("^\\s*$prefix\\s*[:\\-–—]+\\s*", RegexOption.IGNORE_CASE),
                ""
            )
        }
        cleaned = cleaned.replace(Regex("^[A-Za-z0-9_ ]{1,24}\\s*:\\s*"), "")
        return cleaned.trim().ifEmpty { raw.trim() }
    }

    private fun renderPreview(index: Int) {
        if (scenes.isEmpty()) return
        val s = scenes[index]
        val spokenLine = stripSpeakerPrefix(s.caption, s.characterName, s.characterKey)
        infoText.text = "Scene ${index + 1}/${scenes.size} • ${s.characterName} (${s.expression}) • ${s.speakerId}"
        captionText.text = "“$spokenLine”"
        val bmp = DirectorEngine.renderPaperCutFrame(this, 640, 360, s, 0.35f)
        previewView.setImageBitmap(bmp)
    }

    private fun pickVoiceForRole(speakerId: String, characterName: String, characterKey: String): Voice? {
        if (cachedVoices.isEmpty()) return null
        val roleText = "${speakerId.lowercase()} ${characterName.lowercase()} ${characterKey.lowercase()}"
        val isMaleRole = roleText.contains("george") ||
            roleText.contains("liam") ||
            roleText.contains("puck") ||
            roleText.contains("am_") ||
            roleText.contains("bm_") ||
            roleText.contains("father") ||
            roleText.contains("grandfather") ||
            roleText.contains("boy") ||
            roleText.contains("narrator")

        val candidates = if (isMaleRole) {
            cachedVoices.filter { v ->
                val n = v.name.lowercase()
                n.contains("male") || n.contains("-m-") || n.contains("#male") || n.contains("tms")
            }.ifEmpty { cachedVoices }
        } else {
            cachedVoices.filter { v ->
                val n = v.name.lowercase()
                n.contains("female") || n.contains("-f-") || n.contains("#female") || n.contains("tfs")
            }.ifEmpty { cachedVoices }
        }

        val slotIndex = when (speakerId.lowercase()) {
            "af_heart" -> 0
            "am_liam" -> 1
            "bm_george" -> 2
            "am_puck" -> 3
            else -> kotlin.math.abs(characterKey.hashCode())
        }
        return candidates[slotIndex % candidates.size]
    }

    private fun speakScene(scene: DirectorScene) {
        // Configure fallback TTS voice/pitch in case a Kokoro WAV file is missing
        tts?.let { engine ->
            val (rate, pitch) = when (scene.speakerId.lowercase()) {
                "af_heart" -> 1.03f to 1.16f
                "am_liam" -> 1.05f to 0.92f
                "bm_george" -> 0.88f to 0.78f
                "am_puck" -> 1.14f to 1.25f
                else -> 1.0f to 1.0f
            }
            pickVoiceForRole(scene.speakerId, scene.characterName, scene.characterKey)?.let { voice ->
                engine.voice = voice
            }
            engine.setSpeechRate(rate)
            engine.setPitch(pitch)
        }

        kokoroPlayer.playScene(activeIndex, scene) { label ->
            statusText.text = label
        }
    }

    private fun exportVideo(sceneList: List<DirectorScene>): String {
        val width = 1280
        val height = 720
        val fps = 15
        val outputFile = File(
            getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "papercut_director_${System.currentTimeMillis()}.mp4"
        )

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = codec.createInputSurface()
        codec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        fun drainEncoder(endOfStream: Boolean) {
            if (endOfStream) codec.signalEndOfInputStream()
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIndex >= 0 -> {
                        val encoded = codec.getOutputBuffer(outIndex) ?: continue
                        if (bufferInfo.size > 0 && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        for (scene in sceneList) {
            val totalFrames = scene.durationSec * fps
            for (f in 0 until totalFrames) {
                val progress = f.toFloat() / totalFrames.coerceAtLeast(1)
                val frameBmp = DirectorEngine.renderPaperCutFrame(this, width, height, scene, progress)
                val canvas = inputSurface.lockCanvas(null)
                canvas.drawBitmap(frameBmp, 0f, 0f, null)
                inputSurface.unlockCanvasAndPost(canvas)
                frameBmp.recycle()
                drainEncoder(false)
            }
        }

        drainEncoder(true)
        codec.stop()
        codec.release()
        muxer.stop()
        muxer.release()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, outputFile.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
            }
            contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                contentResolver.openOutputStream(uri)?.use { out ->
                    outputFile.inputStream().use { it.copyTo(out) }
                }
            }
        }
        return outputFile.name
    }

    override fun onDestroy() {
        kokoroPlayer.stop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
