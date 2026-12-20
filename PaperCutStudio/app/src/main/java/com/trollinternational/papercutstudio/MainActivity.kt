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
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.min

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private var scenes: List<DirectorScene> = emptyList()
    private var sceneEnvelopes: List<FloatArray?> = emptyList()
    private var activeIndex = 0
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private lateinit var kokoroPlayer: KokoroAudioPlayer

    private var fullHdEnabled = false
    private var cleanExportNoCaptions = false

    private lateinit var previewView: ImageView
    private lateinit var infoText: TextView
    private lateinit var captionText: TextView
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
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
        sceneEnvelopes = scenes.mapIndexed { idx, _ ->
            val wav = AudioLipSyncAnalyzer.loadWavPcm(this, kokoroPlayer.sceneAssetPath(idx))
            AudioLipSyncAnalyzer.buildEnvelope(wav)
        }
        buildUi()
        renderPreview(0)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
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
            text = "2D Cutout Puppet Studio • 24fps • Kokoro Lip-Sync"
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
            setPadding(0, 0, 0, dp(10))
        }

        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 3f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        fun makeNavButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 13f
            isAllCaps = false
            setTextColor(Color.parseColor("#1E242B"))
            background = cardBg("#FFFDF9", "#C7B9A5", 12f)
            setOnClickListener { onClick() }
        }

        val prevBtn = makeNavButton("Prev Scene") {
            if (scenes.isNotEmpty()) {
                kokoroPlayer.stop()
                activeIndex = (activeIndex - 1).coerceAtLeast(0)
                renderPreview(activeIndex)
            }
        }
        val voiceBtn = makeNavButton("Test Voice") {
            if (scenes.isNotEmpty()) {
                val scene = scenes[activeIndex]
                kokoroPlayer.playScene(activeIndex, scene) { label -> statusText.text = label }
            }
        }
        val nextBtn = makeNavButton("Next Scene") {
            if (scenes.isNotEmpty()) {
                kokoroPlayer.stop()
                activeIndex = (activeIndex + 1).coerceAtMost(scenes.lastIndex)
                renderPreview(activeIndex)
            }
        }

        listOf(prevBtn, voiceBtn, nextBtn).forEachIndexed { idx, btn ->
            btn.layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                if (idx < 2) marginEnd = dp(8)
            }
            navRow.addView(btn)
        }

        val togglesCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#FFFDF9", "#D8CEBE", 14f)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val resSwitch = Switch(this).apply {
            text = "1080p Export (1920×1080, default 720p)"
            setTextColor(Color.parseColor("#1E242B"))
            setOnCheckedChangeListener { _, checked -> fullHdEnabled = checked }
        }
        val cleanSwitch = Switch(this).apply {
            text = "Clean Export (No Captions for CapCut)"
            setTextColor(Color.parseColor("#1E242B"))
            setOnCheckedChangeListener { _, checked ->
                cleanExportNoCaptions = checked
                renderPreview(activeIndex)
            }
        }
        togglesCard.addView(resSwitch)
        togglesCard.addView(cleanSwitch)

        makeVideoBtn = Button(this).apply {
            text = "Export 24fps Puppet MP4"
            textSize = 15f
            isAllCaps = false
            setTypeface(null, Typeface.BOLD)
            background = cardBg("#C85A32", null, 14f)
            setTextColor(Color.parseColor("#FFFDF9"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
            setOnClickListener {
                if (scenes.isEmpty()) return@setOnClickListener
                kokoroPlayer.stop()
                makeVideoBtn.isEnabled = false
                progressBar.progress = 0
                statusText.text = "Exporting 0%..."
                thread {
                    try {
                        val outName = exportPuppetVideo(
                            sceneList = scenes,
                            width = if (fullHdEnabled) 1920 else 1280,
                            height = if (fullHdEnabled) 1080 else 720,
                            fps = 24,
                            cleanCaptions = cleanExportNoCaptions
                        ) { pct ->
                            runOnUiThread {
                                progressBar.progress = pct
                                statusText.text = "Exporting $pct%..."
                            }
                        }
                        runOnUiThread {
                            progressBar.progress = 100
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

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(14)
            ).apply { topMargin = dp(10) }
        }

        statusText = TextView(this).apply {
            text = "Loaded ${scenes.size} scenes • Ready for 24fps export"
            textSize = 13f
            setTextColor(Color.parseColor("#2F6F5E"))
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(previewCard)
        root.addView(infoText)
        root.addView(navRow)
        root.addView(togglesCard)
        root.addView(makeVideoBtn)
        root.addView(progressBar)
        root.addView(statusText)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun renderPreview(index: Int) {
        if (scenes.isEmpty()) return
        val s = scenes[index]
        val env = sceneEnvelopes.getOrNull(index)
        infoText.text = "Scene ${index + 1}/${scenes.size} • ${s.speaker} • ${s.camera}"
        captionText.text = if (cleanExportNoCaptions || !s.showCaptions) {
            "[Clean Export — Captions Hidden]"
        } else {
            "“${s.line}”"
        }
        val bmp = DirectorEngine.renderPaperCutFrame(
            context = this,
            width = 640,
            height = 360,
            scene = s,
            progress = 0.35f,
            elapsedSec = s.durationSec * 0.35f,
            envelope = env,
            showCaptionsOverride = if (cleanExportNoCaptions) false else null
        )
        previewView.setImageBitmap(bmp)
    }

    private fun exportPuppetVideo(
        sceneList: List<DirectorScene>,
        width: Int,
        height: Int,
        fps: Int,
        cleanCaptions: Boolean,
        onProgress: (Int) -> Unit
    ): String {
        val outputFile = File(
            getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "papercut_24fps_${System.currentTimeMillis()}.mp4"
        )

        // 1. Video encoder (H.264 Surface)
        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, if (width >= 1920) 6_000_000 else 3_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = videoCodec.createInputSurface()
        videoCodec.start()

        // 2. Audio encoder (AAC-LC 44100Hz mono)
        val sampleRate = 44100
        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        audioCodec.start()

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var videoTrack = -1
        var audioTrack = -1
        var muxerStarted = false

        val pendingVideo = mutableListOf<Pair<MediaCodec.BufferInfo, ByteArray>>()
        val pendingAudio = mutableListOf<Pair<MediaCodec.BufferInfo, ByteArray>>()

        fun flushPendingToMuxer() {
            if (!muxerStarted || videoTrack < 0 || audioTrack < 0) return
            for ((info, data) in pendingVideo) {
                val bb = ByteBuffer.wrap(data)
                muxer.writeSampleData(videoTrack, bb, info)
            }
            pendingVideo.clear()
            for ((info, data) in pendingAudio) {
                val bb = ByteBuffer.wrap(data)
                muxer.writeSampleData(audioTrack, bb, info)
            }
            pendingAudio.clear()
        }

        fun drainCodec(codec: MediaCodec, isAudio: Boolean, endOfStream: Boolean) {
            if (endOfStream) codec.signalEndOfInputStream()
            val info = MediaCodec.BufferInfo()
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, 5_000)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) break
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (isAudio) audioTrack = muxer.addTrack(codec.outputFormat)
                        else videoTrack = muxer.addTrack(codec.outputFormat)
                        if (videoTrack >= 0 && audioTrack >= 0 && !muxerStarted) {
                            muxer.start()
                            muxerStarted = true
                            flushPendingToMuxer()
                        }
                    }
                    idx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(idx)
                        if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val copy = ByteArray(info.size)
                            outBuf.get(copy)
                            val infoCopy = MediaCodec.BufferInfo().apply {
                                set(0, copy.size, info.presentationTimeUs, info.flags)
                            }
                            if (!muxerStarted) {
                                if (isAudio) pendingAudio.add(infoCopy to copy)
                                else pendingVideo.add(infoCopy to copy)
                            } else {
                                muxer.writeSampleData(if (isAudio) audioTrack else videoTrack, ByteBuffer.wrap(copy), infoCopy)
                            }
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        }

        // Encode video frames + matched scene audio chunks
        val totalScenes = sceneList.size.coerceAtLeast(1)
        var globalFrame = 0
        var audioPtsUs = 0L

        for ((sIdx, scene) in sceneList.withIndex()) {
            val wav = AudioLipSyncAnalyzer.loadWavPcm(this, kokoroPlayer.sceneAssetPath(sIdx))
            val env = sceneEnvelopes.getOrNull(sIdx) ?: AudioLipSyncAnalyzer.buildEnvelope(wav)
            val sceneDurationSec = scene.durationSec.coerceAtLeast(1)
            val framesInScene = sceneDurationSec * fps

            // Build scene PCM buffer matched to exact sceneDurationSec
            val scenePcm = buildMatchedScenePcm(wav, sceneDurationSec, sampleRate)
            feedPcmToAudioEncoder(audioCodec, scenePcm, audioPtsUs) { drainCodec(audioCodec, true, false) }
            audioPtsUs += sceneDurationSec * 1_000_000L

            for (f in 0 until framesInScene) {
                val progress = f.toFloat() / framesInScene.toFloat()
                val elapsed = globalFrame.toFloat() / fps.toFloat()
                val frameBmp = DirectorEngine.renderPaperCutFrame(
                    context = this,
                    width = width,
                    height = height,
                    scene = scene,
                    progress = progress,
                    elapsedSec = elapsed,
                    envelope = env,
                    showCaptionsOverride = if (cleanCaptions) false else null
                )
                val canvas = inputSurface.lockCanvas(null)
                canvas.drawBitmap(frameBmp, 0f, 0f, null)
                inputSurface.unlockCanvasAndPost(canvas)
                frameBmp.recycle()

                globalFrame++
                drainCodec(videoCodec, false, false)
                drainCodec(audioCodec, true, false)

                val totalFramesEst = sceneList.sumOf { it.durationSec.coerceAtLeast(1) * fps }.coerceAtLeast(1)
                val pct = ((globalFrame * 100L) / totalFramesEst).toInt().coerceIn(0, 99)
                if (f % 3 == 0) onProgress(pct)
            }
            onProgress((((sIdx + 1) * 100) / totalScenes).coerceIn(0, 99))
        }

        drainCodec(videoCodec, false, true)
        drainCodec(audioCodec, true, true)

        videoCodec.stop()
        videoCodec.release()
        audioCodec.stop()
        audioCodec.release()
        if (muxerStarted) {
            muxer.stop()
        }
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

    private fun buildMatchedScenePcm(wav: WavPcmData?, durationSec: Int, targetSampleRate: Int): ByteArray {
        val targetSamples = durationSec * targetSampleRate
        val out = ByteArray(targetSamples * 2) // 16-bit mono PCM
        if (wav == null || wav.pcmBytes.isEmpty()) return out

        val bytesPerSample = (wav.bitsPerSample / 8).coerceAtLeast(1)
        val frameSize = bytesPerSample * wav.channels
        val srcFrames = wav.pcmBytes.size / frameSize
        if (srcFrames <= 0) return out

        val srcBuf = ByteBuffer.wrap(wav.pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        val dstBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val copySamples = min(targetSamples, ((wav.durationSec * targetSampleRate).toInt()).coerceAtLeast(0))

        for (i in 0 until copySamples) {
            val srcPos = ((i.toLong() * wav.sampleRate) / targetSampleRate).toInt().coerceIn(0, srcFrames - 1)
            val byteIdx = srcPos * frameSize
            val sample = if (wav.bitsPerSample == 8) {
                (((wav.pcmBytes[byteIdx].toInt() and 0xFF) - 128) shl 8).toShort()
            } else if (byteIdx + 1 < wav.pcmBytes.size) {
                srcBuf.getShort(byteIdx)
            } else {
                0
            }
            dstBuf.putShort(i * 2, sample)
        }
        return out
    }

    private fun feedPcmToAudioEncoder(
        encoder: MediaCodec,
        pcm: ByteArray,
        startPtsUs: Long,
        onDrain: () -> Unit
    ) {
        val bytesPerSec = 44100 * 2
        var offset = 0
        while (offset < pcm.size) {
            val inIdx = encoder.dequeueInputBuffer(10_000)
            if (inIdx < 0) {
                onDrain()
                continue
            }
            val inBuf = encoder.getInputBuffer(inIdx) ?: break
            inBuf.clear()
            val chunk = min(inBuf.remaining(), pcm.size - offset)
            inBuf.put(pcm, offset, chunk)
            val ptsUs = startPtsUs + ((offset.toLong() * 1_000_000L) / bytesPerSec)
            encoder.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
            offset += chunk
            onDrain()
        }
    }

    override fun onDestroy() {
        kokoroPlayer.stop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
