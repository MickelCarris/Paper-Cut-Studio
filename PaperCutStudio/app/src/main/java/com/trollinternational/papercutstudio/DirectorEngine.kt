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

        // 1. Location background with Ken Burns motion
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
        } else {
            canvas.drawColor(Color.parseColor("#11162E"))
        }

        // 2. Paper-cutout vignette / framing border
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 18f
        paint.color = Color.argb(180, 255, 213, 79)
        canvas.drawRect(12f, 12f, width - 12f, height - 12f, paint)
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

            // Paper shadow card
            paint.color = Color.argb(150, 0, 0, 0)
            canvas.drawRoundRect(
                RectF(dstLeft + 14f, dstTop + 16f, dstLeft + cutoutW + 14f, dstTop + cutoutH + 16f),
                24f, 24f, paint
            )

            // Cream paper backing
            paint.color = Color.parseColor("#FAF3E0")
            canvas.drawRoundRect(
                RectF(dstLeft - 6f, dstTop - 6f, dstLeft + cutoutW + 6f, dstTop + cutoutH + 6f),
                22f, 22f, paint
            )

            canvas.drawBitmap(sheetBmp, srcRect, dstRect, paint)
            sheetBmp.recycle()
        }

        // 4. Cast & expression badge
        val badgeText = "${scene.characterName.uppercase()} • ${scene.expression.uppercase()} • ${scene.speakerId}"
        paint.color = Color.argb(220, 17, 22, 46)
        canvas.drawRoundRect(RectF(width * 0.42f, 36f, width * 0.95f, 92f), 14f, 14f, paint)
        paint.color = Color.parseColor("#FFD54F")
        paint.textSize = 26f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(badgeText, width * 0.44f, 74f, paint)

        // 5. Subtitle paper strip at bottom
        if (scene.caption.isNotBlank()) {
            val stripTop = height * 0.81f
            val stripBottom = height * 0.95f
            paint.color = Color.argb(235, 10, 12, 22)
            canvas.drawRect(width * 0.05f, stripTop, width * 0.95f, stripBottom, paint)

            paint.color = Color.parseColor("#FFF8E1")
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 34f
            canvas.drawText(
                scene.caption.take(78),
                width / 2f,
                stripTop + (stripBottom - stripTop) * 0.66f,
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
