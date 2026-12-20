package com.trollinternational.papercutstudio

import android.content.Context
import android.graphics.*
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object DirectorEngine {

    fun loadStoryScenes(context: Context): List<DirectorScene> = StoryImporter.loadScenes(context)

    fun renderPaperCutFrame(
        context: Context,
        width: Int,
        height: Int,
        scene: DirectorScene,
        progress: Float, // 0f..1f within scene
        elapsedSec: Float = progress * scene.durationSec,
        envelope: FloatArray? = null,
        showCaptionsOverride: Boolean? = null
    ): Bitmap {
        val p = progress.coerceIn(0f, 1f)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Base warm parchment fill
        canvas.drawColor(Color.parseColor("#F7F1E5"))

        // Camera transform (Moralisa-style presets)
        val camSave = canvas.save()
        applyCameraTransform(canvas, width, height, scene, p)

        // Layer 1: Background
        drawBackgroundLayer(context, canvas, paint, width, height, scene.background)

        // Layer 2: Midground props (warm paper sofa / wall shelf)
        drawMidgroundProps(canvas, paint, width, height)

        // Layer 3: Characters (multi-character side-by-side with motion, blink, lip-sync)
        val sortedChars = scene.characters.sortedBy { if (it.isSpeaking) 1 else 0 }
        for (charPlacement in sortedChars) {
            drawCharacterCutout(
                context = context,
                canvas = canvas,
                paint = paint,
                width = width,
                height = height,
                placement = charPlacement,
                progress = p,
                elapsedSec = elapsedSec,
                envelope = envelope,
                line = scene.line
            )
        }

        // Layer 4: Foreground animated prop
        scene.prop?.let { prop ->
            drawAnimatedProp(context, canvas, paint, width, height, prop, p)
        }

        canvas.restoreToCount(camSave)

        // Warm paper-cutout outer frame
        drawPaperFrameBorder(canvas, paint, width, height)

        // Layer 5: Optional captions
        val showCaptions = showCaptionsOverride ?: scene.showCaptions
        if (showCaptions && scene.line.isNotBlank()) {
            drawCaptionStrip(canvas, paint, width, height, scene)
        }

        return bmp
    }

    private fun applyCameraTransform(
        canvas: Canvas,
        width: Int,
        height: Int,
        scene: DirectorScene,
        p: Float
    ) {
        val cx = width * 0.5f
        val cy = height * 0.5f

        when (scene.camera.lowercase()) {
            "static" -> Unit
            "slow_zoom_in" -> {
                val scale = 1.02f + 0.06f * p
                canvas.translate(cx, cy)
                canvas.scale(scale, scale)
                canvas.translate(-cx, -cy)
            }
            "snap_zoom_face" -> {
                val speaker = scene.characters.firstOrNull { it.isSpeaking } ?: scene.characters.firstOrNull()
                val focusX = (speaker?.x ?: 0.5f) * width
                val focusY = ((speaker?.y ?: 0.62f) - 0.18f) * height
                val punch = when {
                    p < 0.18f -> (p / 0.18f)
                    p < 0.78f -> 1f
                    else -> ((1f - p) / 0.22f).coerceAtLeast(0f)
                }
                val scale = 1f + 0.24f * punch
                canvas.translate(focusX, focusY)
                canvas.scale(scale, scale)
                canvas.translate(-focusX, -focusY)
            }
            "pan_left_to_right" -> {
                val scale = 1.12f
                val dx = width * (0.06f - 0.12f * p)
                canvas.translate(cx + dx, cy)
                canvas.scale(scale, scale)
                canvas.translate(-cx, -cy)
            }
            "pan_right_to_left" -> {
                val scale = 1.12f
                val dx = width * (-0.06f + 0.12f * p)
                canvas.translate(cx + dx, cy)
                canvas.scale(scale, scale)
                canvas.translate(-cx, -cy)
            }
            "dramatic_shake" -> {
                val decay = (1f - p * 0.65f)
                val ampX = width * 0.018f * decay
                val ampY = height * 0.014f * decay
                val dx = (sin(p * Math.PI * 18.0) * ampX).toFloat()
                val dy = (cos(p * Math.PI * 22.0) * ampY).toFloat()
                canvas.translate(cx + dx, cy + dy)
                canvas.scale(1.06f, 1.06f)
                canvas.translate(-cx, -cy)
            }
        }
    }

    private fun drawBackgroundLayer(
        context: Context,
        canvas: Canvas,
        paint: Paint,
        width: Int,
        height: Int,
        background: String
    ) {
        val bgBmp = decodeAssetBitmap(context, background, width, height)
        if (bgBmp != null) {
            val dst = Rect(0, 0, width, height)
            canvas.drawBitmap(bgBmp, null, dst, paint)
            bgBmp.recycle()
            return
        }

        // Warm parchment living-room cutout backdrop
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#EFE5D2")
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.76f, paint)

        // Floor plank layer
        paint.color = Color.parseColor("#DFCBB0")
        canvas.drawRect(0f, height * 0.76f, width.toFloat(), height.toFloat(), paint)

        // Cutout window on upper wall
        val winLeft = width * 0.36f
        val winTop = height * 0.12f
        val winRight = width * 0.64f
        val winBottom = height * 0.44f
        paint.color = Color.parseColor("#FFFDF9")
        canvas.drawRoundRect(RectF(winLeft, winTop, winRight, winBottom), 18f, 18f, paint)
        paint.color = Color.parseColor("#C9DDF0")
        canvas.drawRoundRect(RectF(winLeft + 14f, winTop + 14f, winRight - 14f, winBottom - 14f), 12f, 12f, paint)
        paint.color = Color.parseColor("#C7B9A5")
        canvas.drawRect(width * 0.495f, winTop + 14f, width * 0.505f, winBottom - 14f, paint)
    }

    private fun drawMidgroundProps(canvas: Canvas, paint: Paint, width: Int, height: Int) {
        // Subtle paper-cutout couch silhouette behind characters
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(95, 199, 185, 165)
        canvas.drawRoundRect(
            RectF(width * 0.10f, height * 0.66f, width * 0.90f, height * 0.80f),
            26f, 26f, paint
        )
    }

    private fun drawCharacterCutout(
        context: Context,
        canvas: Canvas,
        paint: Paint,
        width: Int,
        height: Int,
        placement: CharacterPlacement,
        progress: Float,
        elapsedSec: Float,
        envelope: FloatArray?,
        line: String
    ) {
        val anchorX = placement.x * width
        val anchorY = placement.y * height
        val baseUnit = height * 0.24f * placement.scale

        var dx = 0f
        var dy = 0f
        var rotDeg = 0f
        var scaleX = if (placement.flipX) -1f else 1f
        var scaleY = 1f

        when (placement.motion.lowercase()) {
            "idle_breathe" -> {
                val breath = (sin(elapsedSec * 2.4) * 0.03).toFloat()
                scaleY += breath
                dy = -breath * baseUnit * 0.5f
            }
            "talk_bounce" -> {
                val bounce = abs(sin(elapsedSec * 9.5)).toFloat()
                dy = -bounce * baseUnit * 0.12f
                rotDeg = (sin(elapsedSec * 5.0) * 3.0).toFloat()
            }
            "head_tilt" -> {
                rotDeg = (sin(progress * Math.PI * 2.0) * 11.0).toFloat()
            }
            "walk_in_left" -> {
                val t = (progress * 1.6f).coerceIn(0f, 1f)
                dx = (1f - t) * (-width * 0.45f)
                dy = -abs(sin(t * Math.PI * 4.0)).toFloat() * baseUnit * 0.10f
            }
            "walk_in_right" -> {
                val t = (progress * 1.6f).coerceIn(0f, 1f)
                dx = (1f - t) * (width * 0.45f)
                dy = -abs(sin(t * Math.PI * 4.0)).toFloat() * baseUnit * 0.10f
            }
            "angry_shake" -> {
                dx = (sin(elapsedSec * 36.0) * baseUnit * 0.09).toFloat()
                rotDeg = (cos(elapsedSec * 36.0) * 4.0).toFloat()
            }
            "recoil_back" -> {
                val kick = sin(progress * Math.PI).toFloat()
                dx = (if (placement.flipX) 1f else -1f) * kick * baseUnit * 0.22f
                rotDeg = (if (placement.flipX) 8f else -8f) * kick
            }
        }

        val save = canvas.save()
        canvas.translate(anchorX + dx, anchorY + dy)
        canvas.scale(scaleX, scaleY)
        canvas.rotate(rotDeg)

        // Optional PNG sprite-sheet swap if present
        val sheetBmp = placement.sheetAsset?.let { decodeAssetBitmap(context, it, 900, 900) }
        if (sheetBmp != null) {
            val crop = placement.cropRect
            val src = if (crop != null) {
                Rect(
                    (crop.left * sheetBmp.width).toInt().coerceIn(0, sheetBmp.width - 1),
                    (crop.top * sheetBmp.height).toInt().coerceIn(0, sheetBmp.height - 1),
                    (crop.right * sheetBmp.width).toInt().coerceIn(1, sheetBmp.width),
                    (crop.bottom * sheetBmp.height).toInt().coerceIn(1, sheetBmp.height)
                )
            } else {
                Rect(0, 0, sheetBmp.width, sheetBmp.height)
            }
            val dst = RectF(-baseUnit * 0.72f, -baseUnit * 1.05f, baseUnit * 0.72f, baseUnit * 0.85f)
            canvas.drawBitmap(sheetBmp, src, dst, paint)
            sheetBmp.recycle()
            canvas.restoreToCount(save)
            return
        }

        // Procedural 2D cutout puppet (distinct roles, hair, torso, arms, blink, lip-sync)
        val isNigerianMom = placement.id.contains("nigerian") || placement.name.contains("Nigerian", true)
        val skinColor = if (isNigerianMom) Color.parseColor("#6E442B") else Color.parseColor("#F1C6A5")
        val outfitColor = if (isNigerianMom) Color.parseColor("#C85A32") else Color.parseColor("#2F6F5E")
        val hairColor = Color.parseColor("#1E242B")

        // Drop shadow
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(55, 30, 36, 43)
        canvas.drawOval(RectF(-baseUnit * 0.65f, baseUnit * 0.78f, baseUnit * 0.65f, baseUnit * 0.96f), paint)

        // Torso / dress cutout
        paint.color = outfitColor
        canvas.drawRoundRect(
            RectF(-baseUnit * 0.56f, baseUnit * 0.08f, baseUnit * 0.56f, baseUnit * 0.86f),
            baseUnit * 0.24f, baseUnit * 0.24f, paint
        )

        // Expressive arm
        val armAngle = if (placement.isSpeaking) sin(elapsedSec * 7.0).toFloat() * 14f else -8f
        canvas.save()
        canvas.translate(baseUnit * 0.45f, baseUnit * 0.24f)
        canvas.rotate(armAngle)
        paint.color = skinColor
        canvas.drawRoundRect(RectF(-10f, 0f, baseUnit * 0.34f, baseUnit * 0.16f), 14f, 14f, paint)
        canvas.restore()

        // Head cutout + cream paper rim
        val headCy = -baseUnit * 0.34f
        val headR = baseUnit * 0.46f
        paint.color = Color.parseColor("#FFFDF9")
        canvas.drawCircle(0f, headCy, headR + 6f, paint)
        paint.color = skinColor
        canvas.drawCircle(0f, headCy, headR, paint)

        // Hair / headwrap silhouette
        paint.color = if (isNigerianMom) Color.parseColor("#D99B26") else hairColor
        canvas.drawArc(
            RectF(-headR * 1.08f, headCy - headR * 1.24f, headR * 1.08f, headCy + headR * 0.15f),
            180f, 180f, true, paint
        )

        // Automatic randomized blink every ~2.5 - 4.5s
        val isBlinking = isBlinkFrame(elapsedSec, placement.id.hashCode())
        val eyeY = headCy - headR * 0.06f
        val eyeOffsetX = headR * 0.34f

        drawEye(canvas, paint, -eyeOffsetX, eyeY, headR * 0.15f, isBlinking)
        drawEye(canvas, paint, eyeOffsetX, eyeY, headR * 0.15f, isBlinking)

        // Expression eyebrows
        drawEyebrows(canvas, paint, placement.expression, eyeOffsetX, eyeY - headR * 0.24f, headR * 0.22f)

        // Lip-sync mouth state
        val mouthState = AudioLipSyncAnalyzer.mouthStateAt(
            progress = p,
            envelope = envelope,
            isSpeaking = placement.isSpeaking,
            fallbackLine = line
        )
        drawMouth(canvas, paint, mouthState, placement.expression, 0f, headCy + headR * 0.42f, headR * 0.28f)

        canvas.restoreToCount(save)
    }

    private fun isBlinkFrame(elapsedSec: Float, seed: Int): Boolean {
        val period = 2.6f + (kotlin.math.abs(seed) % 20) * 0.1f // 2.6s..4.5s
        val phase = (elapsedSec + (kotlin.math.abs(seed) % 7) * 0.4f) % period
        return phase < 0.14f
    }

    private fun drawEye(canvas: Canvas, paint: Paint, x: Float, y: Float, r: Float, blinking: Boolean) {
        if (blinking) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = Color.parseColor("#1E242B")
            canvas.drawLine(x - r, y, x + r, y, paint)
            paint.style = Paint.Style.FILL
            return
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(x, y, r, paint)
        paint.color = Color.parseColor("#1E242B")
        canvas.drawCircle(x, y, r * 0.52f, paint)
    }

    private fun drawEyebrows(
        canvas: Canvas,
        paint: Paint,
        expression: String,
        offsetX: Float,
        y: Float,
        span: Float
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5.5f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.parseColor("#1E242B")

        when (expression.lowercase()) {
            "angry" -> {
                canvas.drawLine(-offsetX - span * 0.5f, y - 8f, -offsetX + span * 0.5f, y + 6f, paint)
                canvas.drawLine(offsetX - span * 0.5f, y + 6f, offsetX + span * 0.5f, y - 8f, paint)
            }
            "raised_eyebrow" -> {
                canvas.drawLine(-offsetX - span * 0.5f, y, -offsetX + span * 0.5f, y, paint)
                canvas.drawLine(offsetX - span * 0.5f, y - 16f, offsetX + span * 0.5f, y - 10f, paint)
            }
            "shocked" -> {
                canvas.drawArc(RectF(-offsetX - span * 0.5f, y - 18f, -offsetX + span * 0.5f, y + 4f), 180f, 180f, false, paint)
                canvas.drawArc(RectF(offsetX - span * 0.5f, y - 18f, offsetX + span * 0.5f, y + 4f), 180f, 180f, false, paint)
            }
            "sad" -> {
                canvas.drawLine(-offsetX - span * 0.5f, y + 8f, -offsetX + span * 0.5f, y - 6f, paint)
                canvas.drawLine(offsetX - span * 0.5f, y - 6f, offsetX + span * 0.5f, y + 8f, paint)
            }
            else -> {
                canvas.drawLine(-offsetX - span * 0.5f, y, -offsetX + span * 0.5f, y, paint)
                canvas.drawLine(offsetX - span * 0.5f, y, offsetX + span * 0.5f, y, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawMouth(
        canvas: Canvas,
        paint: Paint,
        state: MouthState,
        expression: String,
        x: Float,
        y: Float,
        w: Float
    ) {
        when (state) {
            MouthState.MOUTH_CLOSED -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4.5f
                paint.color = Color.parseColor("#1E242B")
                if (expression.equals("happy", true)) {
                    canvas.drawArc(RectF(x - w * 0.7f, y - w * 0.5f, x + w * 0.7f, y + w * 0.4f), 15f, 150f, false, paint)
                } else {
                    canvas.drawLine(x - w * 0.55f, y, x + w * 0.55f, y, paint)
                }
                paint.style = Paint.Style.FILL
            }
            MouthState.MOUTH_OPEN -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#5C1F24")
                canvas.drawRoundRect(RectF(x - w * 0.55f, y - w * 0.25f, x + w * 0.55f, y + w * 0.35f), 14f, 14f, paint)
            }
            MouthState.MOUTH_WIDE -> {
                paint.style = Paint.Style.FILL
                paint.color = Color.parseColor("#3B1014")
                canvas.drawOval(RectF(x - w * 0.68f, y - w * 0.42f, x + w * 0.68f, y + w * 0.52f), paint)
            }
        }
    }

    private fun drawAnimatedProp(
        context: Context,
        canvas: Canvas,
        paint: Paint,
        width: Int,
        height: Int,
        prop: PropPlacement,
        p: Float
    ) {
        val x = (prop.startX + (prop.endX - prop.startX) * p) * width
        val y = (prop.startY + (prop.endY - prop.startY) * p) * height
        val alpha = when {
            p < 0.12f -> (p / 0.12f * 255f).toInt()
            p > 0.88f -> ((1f - p) / 0.12f * 255f).toInt()
            else -> 255
        }.coerceIn(0, 255)

        val save = canvas.save()
        canvas.translate(x, y)
        canvas.scale(prop.scale, prop.scale)
        canvas.rotate(prop.rotation * p)

        paint.alpha = alpha
        val propBmp = decodeAssetBitmap(context, prop.asset, 256, 256)
        if (propBmp != null) {
            canvas.drawBitmap(propBmp, -56f, -56f, paint)
            propBmp.recycle()
        } else {
            // Procedural paper cutout prop card
            paint.color = Color.argb(alpha, 255, 253, 249)
            canvas.drawRoundRect(RectF(-44f, -24f, 44f, 24f), 10f, 10f, paint)
            paint.color = Color.argb(alpha, 200, 90, 50)
            canvas.drawRoundRect(RectF(-38f, -18f, 38f, 18f), 8f, 8f, paint)
        }
        paint.alpha = 255
        canvas.restoreToCount(save)
    }

    private fun drawPaperFrameBorder(canvas: Canvas, paint: Paint, width: Int, height: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 10f
        paint.color = Color.parseColor("#FFFDF9")
        canvas.drawRect(5f, 5f, width - 5f, height - 5f, paint)
        paint.strokeWidth = 3f
        paint.color = Color.parseColor("#C7B9A5")
        canvas.drawRect(12f, 12f, width - 12f, height - 12f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawCaptionStrip(
        canvas: Canvas,
        paint: Paint,
        width: Int,
        height: Int,
        scene: DirectorScene
    ) {
        val left = width * 0.06f
        val right = width * 0.94f
        val top = height * 0.83f
        val bottom = height * 0.95f

        paint.color = Color.argb(240, 255, 253, 249)
        canvas.drawRoundRect(RectF(left, top, right, bottom), 16f, 16f, paint)

        paint.color = Color.parseColor("#C85A32")
        paint.textSize = (height * 0.030f).coerceAtLeast(18f)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(scene.speaker.uppercase(), left + 20f, top + (bottom - top) * 0.38f, paint)

        paint.color = Color.parseColor("#1E242B")
        paint.textSize = (height * 0.036f).coerceAtLeast(22f)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            scene.line.take(86),
            width * 0.5f,
            top + (bottom - top) * 0.80f,
            paint
        )
        paint.textAlign = Paint.Align.LEFT
    }

    private fun decodeAssetBitmap(context: Context, assetPath: String, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            var sample = 1
            while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: IOException) {
            null
        }
    }
}
