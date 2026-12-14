package com.gameforge.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TweakSwitch(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val onCommands: List<String>,
    val offCommands: List<String>,
    var isEnabled: Boolean = false
)

data class GameProfile(
    val packageName: String,
    val appName: String,
    val switches: MutableList<TweakSwitch>
)

object ProfileStore {
    private const val PREF_NAME = "gameforge_prefs"

    fun defaultSwitches(): MutableList<TweakSwitch> = mutableListOf(
        TweakSwitch(
            id = "sys_perf_mode",
            name = "Performance Mode (Max FPS)",
            description = "Android 13 game engine ko performance mode pe lock karega",
            category = "SYS",
            onCommands = listOf("cmd game mode performance {PKG}"),
            offCommands = listOf("cmd game mode standard {PKG}")
        ),
        TweakSwitch(
            id = "sys_res_75",
            name = "75% Resolution FPS Boost",
            description = "GPU load kam karke FPS stable karega (Relaunch se best)",
            category = "SYS",
            onCommands = listOf("cmd game set --mode 2 --downscale 0.75 --fps 90 {PKG}"),
            offCommands = listOf("cmd game set --mode 2 --downscale disable --fps 0 {PKG}")
        ),
        TweakSwitch(
            id = "sys_refresh_120",
            name = "Max Refresh Rate Lock",
            description = "Screen ko highest supported Hz (90/120Hz) par force karega",
            category = "SYS",
            onCommands = listOf(
                "settings put system peak_refresh_rate 120.0",
                "settings put system min_refresh_rate 120.0"
            ),
            offCommands = listOf(
                "settings delete system min_refresh_rate",
                "settings delete system peak_refresh_rate"
            )
        ),
        TweakSwitch(
            id = "sys_touch_anim",
            name = "Zero-Lag Touch & Anim Off",
            description = "System animations off karke fast response dega",
            category = "SYS",
            onCommands = listOf(
                "settings put global window_animation_scale 0",
                "settings put global transition_animation_scale 0",
                "settings put global animator_duration_scale 0"
            ),
            offCommands = listOf(
                "settings put global window_animation_scale 1",
                "settings put global transition_animation_scale 1",
                "settings put global animator_duration_scale 1"
            )
        ),
        TweakSwitch(
            id = "sys_ram_clean",
            name = "Background RAM Freeze",
            description = "Faltu background apps aur cache clear karega",
            category = "SYS",
            onCommands = listOf("am kill-all", "pm trim-caches 512M"),
            offCommands = listOf("echo restored")
        ),
        TweakSwitch(
            id = "hud_crosshair",
            name = "Aim Crosshair Overlay",
            description = "Screen ke center mein custom neon aim dot/crosshair",
            category = "OVERLAY",
            onCommands = emptyList(),
            offCommands = emptyList()
        )
    )

    fun loadProfile(context: Context, packageName: String, appName: String): GameProfile {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("profile_$packageName", null)
        if (raw.isNullOrBlank()) {
            val fresh = GameProfile(packageName, appName, defaultSwitches())
            saveProfile(context, fresh)
            return fresh
        }
        return try {
            val obj = JSONObject(raw)
            val arr = obj.getJSONArray("switches")
            val list = mutableListOf<TweakSwitch>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                list.add(
                    TweakSwitch(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        description = item.optString("description", ""),
                        category = item.optString("category", "SYS"),
                        onCommands = jsonToList(item.optJSONArray("onCommands")),
                        offCommands = jsonToList(item.optJSONArray("offCommands")),
                        isEnabled = item.optBoolean("isEnabled", false)
                    )
                )
            }
            GameProfile(packageName, obj.optString("appName", appName), list)
        } catch (_: Throwable) {
            GameProfile(packageName, appName, defaultSwitches())
        }
    }

    fun saveProfile(context: Context, profile: GameProfile) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val root = JSONObject()
        root.put("packageName", profile.packageName)
        root.put("appName", profile.appName)
        val arr = JSONArray()
        for (sw in profile.switches) {
            val item = JSONObject()
            item.put("id", sw.id)
            item.put("name", sw.name)
            item.put("description", sw.description)
            item.put("category", sw.category)
            item.put("onCommands", JSONArray(sw.onCommands))
            item.put("offCommands", JSONArray(sw.offCommands))
            item.put("isEnabled", sw.isEnabled)
            arr.put(item)
        }
        root.put("switches", arr)
        prefs.edit().putString("profile_${profile.packageName}", root.toString()).apply()
    }

    fun saveApiConfig(context: Context, provider: String, apiKey: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("ai_provider", provider)
            .putString("ai_key", apiKey.trim())
            .apply()
    }

    fun getApiProvider(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("ai_provider", "GEMINI") ?: "GEMINI"
    }

    fun getApiKey(context: Context): String {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("ai_key", "") ?: ""
    }

    private fun jsonToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            out.add(arr.getString(i))
        }
        return out
    }
}
