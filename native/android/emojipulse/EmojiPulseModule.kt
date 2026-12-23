package com.emojipulse.app.emojipulse

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableMap

class EmojiPulseModule(private val reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName(): String = "EmojiPulseModule"

    private fun isAccessibilityEnabledInSettings(): Boolean {
        val expectedComponent = ComponentName(
            reactContext.packageName,
            EmojiAccessibilityService::class.java.name
        ).flattenToString()

        val enabledServices = try {
            Settings.Secure.getString(
                reactContext.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        } catch (_: Exception) {
            null
        } ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = splitter.next()
            if (component.equals(expectedComponent, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = reactContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(reactContext.packageName) ?: false
        } else {
            true
        }
    }

    private fun launchIntent(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            reactContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    @ReactMethod
    fun getPermissionStatus(promise: Promise) {
        try {
            val map = Arguments.createMap().apply {
                putBoolean("overlayGranted", EmojiOverlayManager.canDrawOverlays(reactContext))
                putBoolean("accessibilityEnabled", isAccessibilityEnabledInSettings())
                putBoolean("accessibilityConnected", EmojiAccessibilityService.isConnected)
                putBoolean("batteryOptimizationIgnored", isIgnoringBatteryOptimizations())
                putInt("androidSdk", Build.VERSION.SDK_INT)
                putBoolean("restrictedSettingsRequired", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                putString("packageName", reactContext.packageName)
            }
            promise.resolve(map)
        } catch (e: Exception) {
            promise.reject("STATUS_ERROR", e.message, e)
        }
    }

    @ReactMethod
    fun openOverlaySettings(promise: Promise) {
        val pkgUri = Uri.parse("package:${reactContext.packageName}")
        val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            launchIntent(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)) ||
                launchIntent(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        } else {
            launchIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
        }
        promise.resolve(opened)
    }

    @ReactMethod
    fun openAppInfoSettings(promise: Promise) {
        val pkgUri = Uri.parse("package:${reactContext.packageName}")
        val opened = launchIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)) ||
            launchIntent(Intent(Settings.ACTION_SETTINGS))
        promise.resolve(opened)
    }

    @ReactMethod
    fun openAccessibilitySettings(promise: Promise) {
        val component = ComponentName(
            reactContext.packageName,
            EmojiAccessibilityService::class.java.name
        ).flattenToString()

        // Deep-link hint used by Pixel / AOSP / many OEMs to highlight our exact service row
        val highlightedIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            val args = Bundle().apply {
                putString(":settings:fragment_args_key", component)
            }
            putExtra(":settings:fragment_args_key", component)
            putExtra(":settings:show_fragment_args", args)
        }

        val opened = launchIntent(highlightedIntent) ||
            launchIntent(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) ||
            launchIntent(Intent(Settings.ACTION_SETTINGS))
        promise.resolve(opened)
    }

    @ReactMethod
    fun openBatterySettings(promise: Promise) {
        val pkgUri = Uri.parse("package:${reactContext.packageName}")
        val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            launchIntent(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)) ||
                launchIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
                launchIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
        } else {
            launchIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri))
        }
        promise.resolve(opened)
    }

    @ReactMethod
    fun getConfig(promise: Promise) {
        try {
            val cfg = EmojiPulseConfig.load(reactContext)
            val appsArr = Arguments.createArray().apply {
                cfg.allowedPackages.forEach { pushString(it) }
            }
            val rulesMap = Arguments.createMap().apply {
                cfg.customRules.forEach { (emoji, style) -> putString(emoji, style) }
            }
            val result = Arguments.createMap().apply {
                putBoolean("enabled", cfg.enabled)
                putBoolean("allApps", cfg.allApps)
                putArray("allowedPackages", appsArr)
                putBoolean("skipEditable", cfg.skipEditable)
                putBoolean("insideChatOnly", cfg.insideChatOnly)
                putBoolean("reactionsOnly", cfg.reactionsOnly)
                putString("intensity", cfg.intensity)
                putString("sizeScale", cfg.sizeScale)
                putDouble("cooldownMs", cfg.cooldownMs.toDouble())
                putMap("customRules", rulesMap)
            }
            promise.resolve(result)
        } catch (e: Exception) {
            promise.reject("CONFIG_READ_ERROR", e.message, e)
        }
    }

    @ReactMethod
    fun updateConfig(updates: ReadableMap, promise: Promise) {
        try {
            val enabled = if (updates.hasKey("enabled")) updates.getBoolean("enabled") else null
            val allApps = if (updates.hasKey("allApps")) updates.getBoolean("allApps") else null
            val skipEditable = if (updates.hasKey("skipEditable")) updates.getBoolean("skipEditable") else null
            val insideChatOnly = if (updates.hasKey("insideChatOnly")) updates.getBoolean("insideChatOnly") else null
            val reactionsOnly = if (updates.hasKey("reactionsOnly")) updates.getBoolean("reactionsOnly") else null
            val intensity = if (updates.hasKey("intensity")) updates.getString("intensity") else null
            val sizeScale = if (updates.hasKey("sizeScale")) updates.getString("sizeScale") else null
            val cooldownMs = if (updates.hasKey("cooldownMs")) updates.getDouble("cooldownMs").toLong() else null

            val allowedPackages = if (updates.hasKey("allowedPackages")) {
                val arr = updates.getArray("allowedPackages")
                val set = mutableSetOf<String>()
                if (arr != null) {
                    for (i in 0 until arr.size()) {
                        arr.getString(i)?.let { if (it.isNotBlank()) set.add(it) }
                    }
                }
                set
            } else {
                null
            }

            val customRules = if (updates.hasKey("customRules")) {
                val map = updates.getMap("customRules")
                val out = mutableMapOf<String, String>()
                if (map != null) {
                    val iter = map.keySetIterator()
                    while (iter.hasNextKey()) {
                        val k = iter.nextKey()
                        val v = map.getString(k)
                        if (!v.isNullOrBlank()) out[k] = v
                    }
                }
                out
            } else {
                null
            }

            EmojiPulseConfig.save(
                context = reactContext,
                enabled = enabled,
                allApps = allApps,
                allowedPackages = allowedPackages,
                skipEditable = skipEditable,
                insideChatOnly = insideChatOnly,
                reactionsOnly = reactionsOnly,
                intensity = intensity,
                sizeScale = sizeScale,
                cooldownMs = cooldownMs,
                customRules = customRules
            )
            getConfig(promise)
        } catch (e: Exception) {
            promise.reject("CONFIG_WRITE_ERROR", e.message, e)
        }
    }

    @ReactMethod
    fun triggerTestAnimation(emoji: String, styleOverride: String?, promise: Promise) {
        try {
            if (!EmojiOverlayManager.canDrawOverlays(reactContext)) {
                val res = Arguments.createMap().apply {
                    putBoolean("played", false)
                    putString("reason", "overlay_missing")
                }
                promise.resolve(res)
                return
            }
            val cfg = EmojiPulseConfig.load(reactContext)
            val safeEmoji = if (emoji.isBlank()) "🎉" else emoji
            val style = if (!styleOverride.isNullOrBlank() && EmojiPulseConfig.isValidStyle(styleOverride)) {
                styleOverride
            } else {
                EmojiPulseConfig.resolveStyle(safeEmoji, cfg.customRules)
            }
            val played = EmojiOverlayManager.play(
                context = reactContext,
                emoji = safeEmoji,
                style = style,
                intensity = cfg.intensity,
                sizeScale = cfg.sizeScale
            )
            val res = Arguments.createMap().apply {
                putBoolean("played", played)
                putString("style", style)
                if (!played) putString("reason", "overlay_failed")
            }
            promise.resolve(res)
        } catch (e: Exception) {
            promise.reject("ANIMATION_ERROR", e.message, e)
        }
    }

    @ReactMethod
    fun getRecentEvents(promise: Promise) {
        try {
            val jsonArr = EmojiPulseConfig.getRecentEvents(reactContext)
            val out = Arguments.createArray()
            for (i in 0 until jsonArr.length()) {
                val obj = jsonArr.optJSONObject(i) ?: continue
                val map = Arguments.createMap().apply {
                    putString("emoji", obj.optString("emoji", "✨"))
                    putString("packageName", obj.optString("packageName", ""))
                    putString("appLabel", obj.optString("appLabel", "Chat"))
                    putString("style", obj.optString("style", "rise"))
                    putDouble("timestamp", obj.optLong("timestamp", 0L).toDouble())
                }
                out.pushMap(map)
            }
            promise.resolve(out)
        } catch (e: Exception) {
            promise.reject("EVENTS_ERROR", e.message, e)
        }
    }

    @ReactMethod
    fun clearRecentEvents(promise: Promise) {
        EmojiPulseConfig.clearRecentEvents(reactContext)
        promise.resolve(true)
    }

    @ReactMethod
    fun getDebugLogs(promise: Promise) {
        val arr = Arguments.createArray()
        EmojiAccessibilityService.getDebugLogs().forEach { arr.pushString(it) }
        promise.resolve(arr)
    }

    @ReactMethod
    fun clearDebugLogs(promise: Promise) {
        EmojiAccessibilityService.clearDebugLogs()
        promise.resolve(true)
    }
}
