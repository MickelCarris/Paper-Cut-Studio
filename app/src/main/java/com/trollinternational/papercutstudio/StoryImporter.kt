package com.trollinternational.papercutstudio

import android.content.Context
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class CharacterPlacement(
    val id: String,
    val name: String,
    val x: Float,
    val y: Float,
    val scale: Float,
    val flipX: Boolean,
    val expression: String,
    val motion: String,
    val isSpeaking: Boolean,
    val sheetAsset: String?,
    val cropRect: RectF?
)

data class PropPlacement(
    val asset: String,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val scale: Float,
    val rotation: Float
)

data class DirectorScene(
    val sceneId: String,
    val durationSec: Int,
    val speaker: String,
    val line: String,
    val voiceId: String,
    val camera: String,
    val background: String,
    val showCaptions: Boolean,
    val characters: List<CharacterPlacement>,
    val prop: PropPlacement?
) {
    // Compatibility helpers for UI/audio status displays
    val characterKey: String
        get() = characters.firstOrNull { it.isSpeaking }?.id
            ?: characters.firstOrNull()?.id
            ?: speaker.lowercase()

    val characterName: String
        get() = characters.firstOrNull { it.isSpeaking }?.name
            ?: speaker

    val expression: String
        get() = characters.firstOrNull { it.isSpeaking }?.expression
            ?: characters.firstOrNull()?.expression
            ?: "neutral"
}

object StoryImporter {

    fun loadScenes(context: Context): List<DirectorScene> {
        val storyJson = readAssetOrNull(context, "story.json")
            ?: readAssetOrNull(context, "sample_story.json")
            ?: readAssetOrNull(context, "story_script.json")

        val manifestJson = readAssetOrNull(context, "cast_manifest.json")
        val manifestChars = manifestJson?.let {
            try { JSONObject(it).optJSONObject("characters") } catch (_: Exception) { null }
        }
        val manifestLocs = manifestJson?.let {
            try { JSONObject(it).optJSONObject("locations") } catch (_: Exception) { null }
        }

        if (storyJson != null) {
            val trimmed = storyJson.trim()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                val parsed = parseJsonScenes(trimmed, manifestChars, manifestLocs)
                if (parsed.isNotEmpty()) return parsed
            } else {
                val parsed = parsePlainScript(trimmed)
                if (parsed.isNotEmpty()) return parsed
            }
        }

        return builtInMoralisaDemo()
    }

    fun stripSpeakerPrefix(raw: String, speaker: String = "", characterId: String = ""): String {
        var cleaned = raw.trim()
        listOf(speaker, characterId)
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

    private fun parseJsonScenes(
        raw: String,
        manifestChars: JSONObject?,
        manifestLocs: JSONObject?
    ): List<DirectorScene> {
        return try {
            val scenesArr: JSONArray = if (raw.startsWith("[")) {
                JSONArray(raw)
            } else {
                val root = JSONObject(raw)
                root.optJSONArray("scenes") ?: JSONArray()
            }

            val result = mutableListOf<DirectorScene>()
            for (i in 0 until scenesArr.length()) {
                val s = scenesArr.optJSONObject(i) ?: continue
                val sceneId = s.optString("sceneId", s.optString("id", "scene_${i + 1}"))
                val durationSec = s.optInt("durationSec", s.optInt("duration", 4)).coerceIn(2, 20)
                val speaker = s.optString("speaker", s.optString("character", "Mom"))
                val rawLine = s.optString("line", s.optString("caption", ""))
                val line = stripSpeakerPrefix(rawLine, speaker)
                val voiceId = s.optString("voiceId", s.optString("speakerId", "af_heart"))
                val camera = s.optString("camera", "slow_zoom_in")
                val locKey = s.optString("background", s.optString("location", "living_room"))
                val background = manifestLocs?.optString(locKey, locKey) ?: locKey
                val showCaptions = s.optBoolean("showCaptions", true)

                val chars = mutableListOf<CharacterPlacement>()
                val charsArr = s.optJSONArray("characters")
                if (charsArr != null && charsArr.length() > 0) {
                    for (cIdx in 0 until charsArr.length()) {
                        val c = charsArr.optJSONObject(cIdx) ?: continue
                        val id = c.optString("id", "char_$cIdx").lowercase()
                        val mChar = manifestChars?.optJSONObject(id)
                        val expr = c.optString("expression", "neutral").lowercase()
                        val rect = resolveCropRect(mChar, expr)
                        chars.add(
                            CharacterPlacement(
                                id = id,
                                name = c.optString("name", mChar?.optString("name") ?: id.replaceFirstChar { it.uppercase() }),
                                x = c.optDouble("x", if (cIdx == 0) 0.28 else 0.72).toFloat(),
                                y = c.optDouble("y", 0.62).toFloat(),
                                scale = c.optDouble("scale", 1.0).toFloat(),
                                flipX = c.optBoolean("flipX", cIdx == 1),
                                expression = expr,
                                motion = c.optString("motion", "idle_breathe"),
                                isSpeaking = c.optBoolean("isSpeaking", id.equals(speaker, ignoreCase = true)),
                                sheetAsset = c.optString("sheetAsset", mChar?.optString("sheet") ?: "").ifBlank { null },
                                cropRect = rect
                            )
                        )
                    }
                } else {
                    val id = speaker.lowercase().replace(" ", "_")
                    val mChar = manifestChars?.optJSONObject(id)
                    val expr = s.optString("expression", "neutral").lowercase()
                    chars.add(
                        CharacterPlacement(
                            id = id,
                            name = speaker,
                            x = 0.5f,
                            y = 0.62f,
                            scale = 1.0f,
                            flipX = false,
                            expression = expr,
                            motion = s.optString("motion", "talk_bounce"),
                            isSpeaking = true,
                            sheetAsset = mChar?.optString("sheet")?.ifBlank { null },
                            cropRect = resolveCropRect(mChar, expr)
                        )
                    )
                }

                val propObj = s.optJSONObject("prop")
                val prop = if (propObj != null) {
                    PropPlacement(
                        asset = propObj.optString("asset", "remote"),
                        startX = propObj.optDouble("startX", 0.15).toFloat(),
                        startY = propObj.optDouble("startY", 0.65).toFloat(),
                        endX = propObj.optDouble("endX", 0.80).toFloat(),
                        endY = propObj.optDouble("endY", 0.52).toFloat(),
                        scale = propObj.optDouble("scale", 1.0).toFloat(),
                        rotation = propObj.optDouble("rotation", 0.0).toFloat()
                    )
                } else {
                    null
                }

                result.add(
                    DirectorScene(
                        sceneId = sceneId,
                        durationSec = durationSec,
                        speaker = speaker,
                        line = line,
                        voiceId = voiceId,
                        camera = camera,
                        background = background,
                        showCaptions = showCaptions,
                        characters = chars,
                        prop = prop
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parsePlainScript(script: String): List<DirectorScene> {
        val lines = script.lines().map { it.trim() }.filter { it.isNotBlank() }
        return lines.mapIndexed { idx, raw ->
            val parts = raw.split(":", limit = 2)
            val speaker = if (parts.size == 2) parts[0].trim() else "Narrator"
            val line = if (parts.size == 2) parts[1].trim() else raw
            val isSecond = idx % 2 == 1
            val voiceId = if (isSecond) "af_heart" else "bm_george"
            DirectorScene(
                sceneId = "scene_${idx + 1}",
                durationSec = 4,
                speaker = speaker,
                line = line,
                voiceId = voiceId,
                camera = if (idx % 3 == 0) "snap_zoom_face" else "slow_zoom_in",
                background = "living_room",
                showCaptions = true,
                characters = listOf(
                    CharacterPlacement(
                        id = "char_a",
                        name = if (isSecond) "American Mom" else "Nigerian Mom",
                        x = 0.28f,
                        y = 0.64f,
                        scale = 1.0f,
                        flipX = false,
                        expression = if (!isSecond) "raised_eyebrow" else "happy",
                        motion = if (!isSecond) "talk_bounce" else "idle_breathe",
                        isSpeaking = !isSecond,
                        sheetAsset = null,
                        cropRect = null
                    ),
                    CharacterPlacement(
                        id = "char_b",
                        name = if (isSecond) "Nigerian Mom" else "American Mom",
                        x = 0.72f,
                        y = 0.64f,
                        scale = 1.0f,
                        flipX = true,
                        expression = if (isSecond) "shocked" else "neutral",
                        motion = if (isSecond) "angry_shake" else "head_tilt",
                        isSpeaking = isSecond,
                        sheetAsset = null,
                        cropRect = null
                    )
                ),
                prop = null
            )
        }
    }

    private fun resolveCropRect(mChar: JSONObject?, expr: String): RectF? {
        val expressionsObj = mChar?.optJSONObject("expressions") ?: return null
        val rectObj = expressionsObj.optJSONObject(expr)
            ?: expressionsObj.optJSONObject("neutral")
            ?: expressionsObj.keys()?.next()?.let { expressionsObj.getJSONObject(it) }
            ?: return null
        val x = rectObj.optDouble("x", 0.05).toFloat()
        val y = rectObj.optDouble("y", 0.15).toFloat()
        val w = rectObj.optDouble("w", 0.35).toFloat()
        val h = rectObj.optDouble("h", 0.70).toFloat()
        return RectF(x, y, (x + w).coerceAtMost(1f), (y + h).coerceAtMost(1f))
    }

    private fun readAssetOrNull(context: Context, path: String): String? {
        return try {
            context.assets.open(path).bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            null
        }
    }

    fun builtInMoralisaDemo(): List<DirectorScene> = listOf(
        DirectorScene(
            sceneId = "s1_remote",
            durationSec = 4,
            speaker = "Nigerian Mom",
            line = "Did I tell you to touch that remote before finishing your chores?",
            voiceId = "af_heart",
            camera = "snap_zoom_face",
            background = "living_room",
            showCaptions = true,
            characters = listOf(
                CharacterPlacement(
                    id = "nigerian_mom",
                    name = "Nigerian Mom",
                    x = 0.28f,
                    y = 0.64f,
                    scale = 1.04f,
                    flipX = false,
                    expression = "raised_eyebrow",
                    motion = "talk_bounce",
                    isSpeaking = true,
                    sheetAsset = null,
                    cropRect = null
                ),
                CharacterPlacement(
                    id = "american_mom",
                    name = "American Mom",
                    x = 0.72f,
                    y = 0.64f,
                    scale = 0.98f,
                    flipX = true,
                    expression = "shocked",
                    motion = "recoil_back",
                    isSpeaking = false,
                    sheetAsset = null,
                    cropRect = null
                )
            ),
            prop = PropPlacement("remote", 0.50f, 0.72f, 0.34f, 0.50f, 1.0f, -24f)
        ),
        DirectorScene(
            sceneId = "s2_answer",
            durationSec = 4,
            speaker = "American Mom",
            line = "Oh honey, no worries, you can watch one cartoon and tell me your feelings!",
            voiceId = "am_liam",
            camera = "pan_left_to_right",
            background = "living_room",
            showCaptions = true,
            characters = listOf(
                CharacterPlacement(
                    id = "nigerian_mom",
                    name = "Nigerian Mom",
                    x = 0.28f,
                    y = 0.64f,
                    scale = 0.98f,
                    flipX = false,
                    expression = "angry",
                    motion = "head_tilt",
                    isSpeaking = false,
                    sheetAsset = null,
                    cropRect = null
                ),
                CharacterPlacement(
                    id = "american_mom",
                    name = "American Mom",
                    x = 0.72f,
                    y = 0.64f,
                    scale = 1.04f,
                    flipX = true,
                    expression = "happy",
                    motion = "talk_bounce",
                    isSpeaking = true,
                    sheetAsset = null,
                    cropRect = null
                )
            ),
            prop = PropPlacement("phone", 0.78f, 0.78f, 0.66f, 0.56f, 0.95f, 12f)
        ),
        DirectorScene(
            sceneId = "s3_punchline",
            durationSec = 4,
            speaker = "Nigerian Mom",
            line = "Feelings?! The Wi-Fi bill does not accept feelings!",
            voiceId = "af_heart",
            camera = "dramatic_shake",
            background = "living_room",
            showCaptions = true,
            characters = listOf(
                CharacterPlacement(
                    id = "nigerian_mom",
                    name = "Nigerian Mom",
                    x = 0.30f,
                    y = 0.64f,
                    scale = 1.10f,
                    flipX = false,
                    expression = "angry",
                    motion = "angry_shake",
                    isSpeaking = true,
                    sheetAsset = null,
                    cropRect = null
                ),
                CharacterPlacement(
                    id = "american_mom",
                    name = "American Mom",
                    x = 0.74f,
                    y = 0.64f,
                    scale = 0.96f,
                    flipX = true,
                    expression = "sad",
                    motion = "recoil_back",
                    isSpeaking = false,
                    sheetAsset = null,
                    cropRect = null
                )
            ),
            prop = PropPlacement("test_paper", 0.45f, 0.35f, 0.54f, 0.62f, 1.05f, 18f)
        )
    )
}
