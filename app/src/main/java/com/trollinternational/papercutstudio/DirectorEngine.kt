package com.trollinternational.papercutstudio

import android.content.Context
import android.graphics.*
import org.json.JSONObject

data class DirectorScene(
    val characterKey: String,
    val characterName: String,
    val speakerId: String,
    val expression: String,
    val locationKey: String,
    val locationAsset: String,
    val sheetAsset: String,
    val cropRect: RectF,
    val motion: String,
    val caption: String,
    val durationSec: Int
)

object DirectorEngine {

    fun loadStoryScenes(context: Context): List<DirectorScene> {
        val manifest = JSONObject(context.assets.open("cast_manifest.json").bufferedReader().use { it.readText() })
        val story = JSONObject(context.assets.open("story_script.json").bufferedReader().use { it.readText() })

        val charactersObj = manifest.getJSONObject("characters")
        val locationsObj = manifest.getJSONObject("locations")
        val scenesArr = story.getJSONArray("scenes")

        val result = mutableListOf<DirectorScene>()
        for (i in 0 until scenesArr.length()) {
            val s = scenesArr.getJSONObject(i)
            val charKey = s.optString("character", "murugan").lowercase()
            val charObj = charactersObj.optJSONObject(charKey) ?: charactersObj.getJSONObject("murugan")

            val exprName = s.optString("expression", "").lowercase()
            val expressionsObj = charObj.optJSONObject("expressions")
            val exprRectObj = expressionsObj?.optJSONObject(exprName)
                ?: expressionsObj?.keys()?.next()?.let { expressionsObj.getJSONObject(it) }

            val rect = if (exprRectObj != null) {
                val x = exprRectObj.optDouble("x", 0.05).toFloat()
                val y = exprRectObj.optDouble("y", 0.15).toFloat()
                val w = exprRectObj.optDouble("w", 0.35).toFloat()
                val h = exprRectObj.optDouble("h", 0.70).toFloat()
                RectF(x, y, (x + w).coerceAtMost(1f), (y + h).coerceAtMost(1f))
            } else {
                RectF(0.05f, 0.15f, 0.40f, 0.85f)
            }

            val locKey = s.optString("location", "banyan_night").lowercase()
            val locAsset = locationsObj.optString(locKey, "cast/banyan_eye_scene.jpg")

            result.add(
                DirectorScene(
                    characterKey = charKey,
                    characterName = charObj.optString("name", charKey.replaceFirstChar { it.uppercase() }),
                    speakerId = s.optString("speaker", charObj.optString("voice", "am_michael")),
                    expression = exprName.ifBlank { "default" },
                    locationKey = locKey,
                    locationAsset = locAsset,
                    sheetAsset = charObj.optString("sheet", "cast/murugan_sheet.jpg"),
                    cropRect = rect,
                    motion = s.optString("motion", "slow_zoom"),
                    caption = s.optString("caption", ""),
                    durationSec = s.optInt("durationSec", 4).coerceIn(2, 15)
                )
            )
        }
        return result
    }

    private fun stripSpeakerPrefix(raw: String, characterName: String, characterKey: String): String {
        var cleaned = raw.trim()
        listOf(characterName, characterKey)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { prefix ->
                cleaned = cleaned.replace(
                    Regex("^\\s*${Regex.escape(prefix)}\\s*[:\\-–—]+\\s*", RegexOption.IGNORE_CASE),
                    ""
                )
            }
        cleaned = cleaned.replace(Regex("^[A-Za-z0-9_ ]{1,24}\\s*:\\s*"), "")
        return cleaned.trim().ifEmpty { raw.trim() }
    }

    fun renderPaperCutFrame(
        context: Context,
        width: Int,
        height: Int,
        scene: DirectorScene,
        progress: Float // 0f..1f within scene
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Warm parchment background + location artwork with Ken Burns motion
        canvas.drawColor(Color.parseColor("#F7F1E5"))
        val bgBmp = decodeAssetBitmap(context, scene.locationAsset, width, height)
        if (bgBmp != null) {
            val scale = when (scene.motion) {
                "slow_zoom" -> 1.04f + (progress * 0.08f)
                "pan_right" -> 1.10f
                else -> 1.06f
            }
            val dx = when (scene.motion) {
                "pan_right" -> -width * 0.05f * progress
                else -> -width * (scale - 1f) * 0.5f
            }
            val dy = -height * (scale - 1f) * 0.5f
            val scaled = Bitmap.createScaledBitmap(
                bgBmp,
                (width * scale).toInt(),
                (height * scale).toInt(),
                true
            )
            canvas.drawBitmap(scaled, dx, dy, paint)
            scaled.recycle()
            bgBmp.recycle()
        }

        // 2. Warm paper-cutout framing border
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 14f
        paint.color = Color.parseColor("#FFFDF9")
        canvas.drawRect(10f, 10f, width - 10f, height - 10f, paint)
        paint.strokeWidth = 4f
        paint.color = Color.parseColor("#C7B9A5")
        canvas.drawRect(18f, 18f, width - 18f, height - 18f, paint)
        paint.style = Paint.Style.FILL

        // 3. Character cutout cropped from character sheet + paper drop shadow
        val sheetBmp = decodeAssetBitmap(context, scene.sheetAsset, 1280, 1280)
        if (sheetBmp != null) {
            val srcLeft = (scene.cropRect.left * sheetBmp.width).toInt().coerceIn(0, sheetBmp.width - 1)
            val srcTop = (scene.cropRect.top * sheetBmp.height).toInt().coerceIn(0, sheetBmp.height - 1)
            val srcRight = (scene.cropRect.right * sheetBmp.width).toInt().coerceIn(srcLeft + 1, sheetBmp.width)
            val srcBottom = (scene.cropRect.bottom * sheetBmp.height).toInt().coerceIn(srcTop + 1, sheetBmp.height)
            val srcRect = Rect(srcLeft, srcTop, srcRight, srcBottom)

            val bobOffset = when (scene.motion) {
                "bob" -> (Math.sin(progress * Math.PI * 4.0) * 14.0).toFloat()
                "hop" -> -Math.abs(Math.sin(progress * Math.PI * 3.0) * 28.0).toFloat()
                else -> (Math.sin(progress * Math.PI * 2.0) * 6.0).toFloat()
            }

            val cutoutW = (height * 0.56f).toInt()
            val cutoutH = (height * 0.62f).toInt()
            val dstLeft = (width * 0.06f).toInt()
            val dstTop = (height * 0.16f + bobOffset).toInt()
            val dstRect = Rect(dstLeft, dstTop, dstLeft + cutoutW, dstTop + cutoutH)

            // Soft paper shadow
            paint.color = Color.argb(90, 40, 30, 20)
            canvas.drawRoundRect(
                RectF(dstLeft + 10f, dstTop + 12f, dstLeft + cutoutW + 10f, dstTop + cutoutH + 12f),
                24f, 24f, paint
            )

            // Cream paper backing
            paint.color = Color.parseColor("#FFFDF9")
            canvas.drawRoundRect(
                RectF(dstLeft - 6f, dstTop - 6f, dstLeft + cutoutW + 6f, dstTop + cutoutH + 6f),
                22f, 22f, paint
            )

            canvas.drawBitmap(sheetBmp, srcRect, dstRect, paint)
            sheetBmp.recycle()
        }

        // 4. Cast & expression paper tag
        val badgeText = "${scene.characterName.uppercase()} • ${scene.expression.uppercase()}"
        paint.color = Color.argb(235, 255, 253, 249)
        canvas.drawRoundRect(RectF(width * 0.44f, 34f, width * 0.94f, 88f), 14f, 14f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.parseColor("#D8CEBE")
        canvas.drawRoundRect(RectF(width * 0.44f, 34f, width * 0.94f, 88f), 14f, 14f, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#C85A32")
        paint.textSize = 24f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(badgeText, width * 0.46f, 69f, paint)

        // 5. Warm paper subtitle strip at bottom (no speaker-name prefix)
        val cleanCaption = stripSpeakerPrefix(scene.caption, scene.characterName, scene.characterKey)
        if (cleanCaption.isNotBlank()) {
            val stripTop = height * 0.81f
            val stripBottom = height * 0.94f
            paint.color = Color.argb(242, 255, 253, 249)
            canvas.drawRoundRect(RectF(width * 0.05f, stripTop, width * 0.95f, stripBottom), 12f, 12f, paint)

            paint.color = Color.parseColor("#1E242B")
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 30f
            canvas.drawText(
                cleanCaption.take(76),
                width / 2f,
                stripTop + (stripBottom - stripTop) * 0.65f,
                paint
            )
            paint.textAlign = Paint.Align.LEFT
        }

        return bmp
    }

    private fun decodeAssetBitmap(context: Context, assetPath: String, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > reqW * 2 || opts.outHeight / sample > reqH * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: Exception) {
            null
        }
    }
}
