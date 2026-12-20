package com.trollinternational.papercutstudio

import android.content.ContentValues
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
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

    private lateinit var previewView: ImageView
    private lateinit var infoText: TextView
    private lateinit var statusText: TextView
    private lateinit var makeVideoBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        scenes = DirectorEngine.loadStoryScenes(this)
        buildUi()
        renderPreview(0)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            ttsReady = true
        }
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 36)
        }

        val title = TextView(this).apply {
            text = "PaperCut Studio — Auto Director"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD54F"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 12)
        }

        previewView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 460)
                .apply { bottomMargin = 12 }
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        infoText = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, 12)
        }

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = 12 }
        }
        val prevBtn = Button(this).apply {
            text = "Prev Scene"
            setOnClickListener {
                activeIndex = (activeIndex - 1).coerceAtLeast(0)
                renderPreview(activeIndex)
            }
        }
        val voiceBtn = Button(this).apply {
            text = "Test Voice"
            setOnClickListener { speakScene(scenes[activeIndex]) }
        }
        val nextBtn = Button(this).apply {
            text = "Next Scene"
            setOnClickListener {
                activeIndex = (activeIndex + 1).coerceAtMost(scenes.lastIndex)
                renderPreview(activeIndex)
            }
        }
        listOf(prevBtn, voiceBtn, nextBtn).forEach {
            it.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = 6 }
            navRow.addView(it)
        }

        makeVideoBtn = Button(this).apply {
            text = "Make Paper-Cut Video (MP4)"
            setBackgroundColor(Color.parseColor("#FFD54F"))
            setTextColor(Color.parseColor("#121212"))
            setTypeface(null, Typeface.BOLD)
            setOnClickListener {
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
            text = "Loaded ${scenes.size} scenes + cast sheets"
            textSize = 13f
            setTextColor(Color.parseColor("#FFD54F"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 16, 0, 0)
        }

        root.addView(title)
        root.addView(previewView)
        root.addView(infoText)
        root.addView(navRow)
        root.addView(makeVideoBtn)
        root.addView(statusText)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun renderPreview(index: Int) {
        if (scenes.isEmpty()) return
        val s = scenes[index]
        infoText.text = "Scene ${index + 1}/${scenes.size} • ${s.characterName} (${s.expression}) • ${s.speakerId}"
        val bmp = DirectorEngine.renderPaperCutFrame(this, 640, 360, s, 0.35f)
        previewView.setImageBitmap(bmp)
    }

    private fun speakScene(scene: DirectorScene) {
        if (!ttsReady) return
        when (scene.speakerId) {
            "af_heart" -> { tts?.setSpeechRate(1.05f); tts?.setPitch(1.18f) }
            "am_liam" -> { tts?.setSpeechRate(1.08f); tts?.setPitch(1.12f) }
            "bm_george" -> { tts?.setSpeechRate(0.90f); tts?.setPitch(0.86f) }
            "am_puck" -> { tts?.setSpeechRate(1.15f); tts?.setPitch(1.24f) }
            else -> { tts?.setSpeechRate(1.0f); tts?.setPitch(1.0f) }
        }
        tts?.speak(scene.caption, TextToSpeech.QUEUE_FLUSH, null, scene.characterKey)
        statusText.text = "Voice: ${scene.speakerId} (${scene.characterName})"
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
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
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
