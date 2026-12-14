package com.gameforge.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object AiCustomEngine {

    suspend fun generateSwitches(
        context: Context,
        packageName: String,
        gameName: String,
        userPrompt: String
    ): Pair<List<TweakSwitch>, String> = withContext(Dispatchers.IO) {
        val apiKey = ProfileStore.getApiKey(context)
        val provider = ProfileStore.getApiProvider(context)

        if (apiKey.isBlank()) {
            val offline = offlineSmartSwitches(userPrompt)
            return@withContext Pair(offline, "Offline Smart Mode se ${offline.size} switch bane")
        }

        val configFiles = if (ShizukuManager.isConnected()) {
            ShizukuManager.exec(
                "find /sdcard/Android/data/$packageName -maxdepth 4 \\( -name '*.ini' -o -name '*.cfg' -o -name '*.json' -o -name '*.xml' \\) 2>/dev/null | head -n 12"
            )
        } else {
            "Shizuku not connected"
        }

        val systemInstruction = "You are an Android 13 Shizuku game optimization engine. " +
            "User wants custom toggle switches for game '$gameName' (package: $packageName). " +
            "Detected files in /sdcard/Android/data/$packageName:\n$configFiles\n\n" +
            "Return ONLY a valid JSON array (no markdown, no explanation) of 1 to 3 toggle switch objects. " +
            "Each object must have: name (short 2-4 words), description (short), onCommands (array of safe Android 13 shell commands using {PKG} placeholder), offCommands (array of shell commands that cleanly revert onCommands). " +
            "Use valid Android 13 commands like 'cmd game mode performance {PKG}', 'cmd game set --mode 2 --downscale 0.8 --fps 90 {PKG}', 'settings put ...', 'am kill-all', or sed edits with .bak backup ONLY on detected readable files."

        return@withContext try {
            val rawText = if (provider == "OPENROUTER") {
                callOpenRouter(apiKey, systemInstruction, userPrompt)
            } else {
                callGemini(apiKey, systemInstruction, userPrompt)
            }
            val parsed = parseSwitchesJson(rawText)
            if (parsed.isNotEmpty()) {
                Pair(parsed, "AI ne ${parsed.size} custom switch bana diye")
            } else {
                val fallback = offlineSmartSwitches(userPrompt)
                Pair(fallback, "AI format unclear tha, Offline Smart switches add kiye")
            }
        } catch (e: Throwable) {
            val fallback = offlineSmartSwitches(userPrompt)
            Pair(fallback, "API error (${e.message}), Offline Smart switches add kiye")
        }
    }

    private fun callGemini(apiKey: String, sys: String, prompt: String): String {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
        val body = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", "$sys\n\nUser request: $prompt")
                ))
            ))
        }
        val response = postJson(endpoint, body.toString(), emptyMap())
        val json = JSONObject(response)
        return json.getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
    }

    private fun callOpenRouter(apiKey: String, sys: String, prompt: String): String {
        val endpoint = "https://openrouter.ai/api/v1/chat/completions"
        val body = JSONObject().apply {
            put("model", "google/gemini-2.5-flash")
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", sys))
                put(JSONObject().put("role", "user").put("content", prompt))
            })
        }
        val headers = mapOf("Authorization" to "Bearer $apiKey")
        val response = postJson(endpoint, body.toString(), headers)
        val json = JSONObject(response)
        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
    }

    private fun postJson(urlStr: String, payload: String, headers: Map<String, String>): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 25000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        OutputStreamWriter(conn.outputStream).use { it.write(payload) }
        val stream = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
            ?: return "{}"
        return stream.bufferedReader().use { it.readText() }
    }

    private fun parseSwitchesJson(raw: String): List<TweakSwitch> {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start == -1 || end <= start) return emptyList()
        val arr = JSONArray(raw.substring(start, end + 1))
        val result = mutableListOf<TweakSwitch>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val onArr = o.optJSONArray("onCommands") ?: JSONArray()
            val offArr = o.optJSONArray("offCommands") ?: JSONArray()
            val onList = (0 until onArr.length()).map { onArr.getString(it) }
            val offList = (0 until offArr.length()).map { offArr.getString(it) }
            result.add(
                TweakSwitch(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    name = o.optString("name", "AI Tweak ${i + 1}"),
                    description = o.optString("description", "Custom AI tweak"),
                    category = "AI",
                    onCommands = onList,
                    offCommands = offList
                )
            )
        }
        return result
    }

    private fun offlineSmartSwitches(prompt: String): List<TweakSwitch> {
        val p = prompt.lowercase()
        val out = mutableListOf<TweakSwitch>()

        if (p.contains("graphic") || p.contains("hd") || p.contains("enhance") || p.contains("ultra")) {
            out.add(
                TweakSwitch(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    name = "HD Graphics Enhance",
                    description = "Full 100% native resolution + performance render pipeline",
                    category = "AI",
                    onCommands = listOf(
                        "cmd game mode performance {PKG}",
                        "cmd game set --mode 2 --downscale 1.0 --fps 60 {PKG}"
                    ),
                    offCommands = listOf(
                        "cmd game mode standard {PKG}",
                        "cmd game set --mode 2 --downscale disable --fps 0 {PKG}"
                    )
                )
            )
        }

        if (p.contains("fps") || p.contains("90") || p.contains("120") || p.contains("smooth") || p.contains("lag")) {
            val targetFps = when {
                p.contains("120") -> "120"
                p.contains("60") -> "60"
                else -> "90"
            }
            out.add(
                TweakSwitch(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    name = "Extreme ${targetFps} FPS Boost",
                    description = "80% scale + ${targetFps} FPS target + max refresh lock",
                    category = "AI",
                    onCommands = listOf(
                        "cmd game mode performance {PKG}",
                        "cmd game set --mode 2 --downscale 0.8 --fps $targetFps {PKG}",
                        "settings put system peak_refresh_rate $targetFps.0",
                        "am kill-all"
                    ),
                    offCommands = listOf(
                        "cmd game mode standard {PKG}",
                        "cmd game set --mode 2 --downscale disable --fps 0 {PKG}",
                        "settings delete system peak_refresh_rate"
                    )
                )
            )
        }

        if (p.contains("heat") || p.contains("cool") || p.contains("battery") || p.contains("temp")) {
            out.add(
                TweakSwitch(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    name = "Cool Thermal Saver",
                    description = "65% scale + 60 FPS cap taaki phone garam na ho",
                    category = "AI",
                    onCommands = listOf(
                        "cmd game mode battery {PKG}",
                        "cmd game set --mode 3 --downscale 0.65 --fps 60 {PKG}"
                    ),
                    offCommands = listOf(
                        "cmd game mode standard {PKG}",
                        "cmd game set --mode 3 --downscale disable --fps 0 {PKG}"
                    )
                )
            )
        }

        if (out.isEmpty()) {
            val label = prompt.trim().take(24).ifEmpty { "Custom Boost" }
            out.add(
                TweakSwitch(
                    id = "ai_${UUID.randomUUID().toString().take(8)}",
                    name = label,
                    description = "Custom game performance profile + background boost",
                    category = "AI",
                    onCommands = listOf(
                        "cmd game mode performance {PKG}",
                        "cmd game set --mode 2 --downscale 0.85 --fps 90 {PKG}",
                        "am kill-all"
                    ),
                    offCommands = listOf(
                        "cmd game mode standard {PKG}",
                        "cmd game set --mode 2 --downscale disable --fps 0 {PKG}"
                    )
                )
            )
        }
        return out
    }
}
