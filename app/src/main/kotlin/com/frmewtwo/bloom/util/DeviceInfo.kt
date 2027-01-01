package com.frmewtwo.bloom.util

import android.os.Build
import com.frmewtwo.bloom.BuildConfig

object DeviceInfo {
    private val XIAOMI_TOKENS = setOf("xiaomi", "redmi", "poco")

    fun isXiaomiHyperOsOrMiui(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        hyperOsVersion: String? = readSystemProperty("ro.mi.os.version.name"),
        miuiVersion: String? = readSystemProperty("ro.miui.ui.version.name"),
    ): Boolean {
        val mfg = manufacturer.trim().lowercase()
        val br = brand.trim().lowercase()
        if (mfg in XIAOMI_TOKENS || br in XIAOMI_TOKENS) {
            return true
        }
        return !hyperOsVersion.isNullOrBlank() || !miuiVersion.isNullOrBlank()
    }

    fun hyperOsOrMiuiLabel(
        hyperOsVersion: String? = readSystemProperty("ro.mi.os.version.name"),
        miuiVersion: String? = readSystemProperty("ro.miui.ui.version.name"),
    ): String? {
        val hyper = hyperOsVersion?.trim().orEmpty()
        if (hyper.isNotEmpty()) return "HyperOS $hyper"
        val miui = miuiVersion?.trim().orEmpty()
        if (miui.isNotEmpty()) return "MIUI $miui"
        return null
    }

    fun diagnosticsLine(): String {
        val model = buildString {
            val mfg = Build.MANUFACTURER.orEmpty().trim()
            val mod = Build.MODEL.orEmpty().trim()
            if (mfg.isNotEmpty() && !mod.startsWith(mfg, ignoreCase = true)) {
                append(mfg).append(' ')
            }
            append(mod.ifEmpty { "Unknown" })
        }
        val osLabel = hyperOsOrMiuiLabel()
        val xiaomiStatus = when {
            osLabel != null -> osLabel
            isXiaomiHyperOsOrMiui() -> "Xiaomi/Redmi/POCO (version unavailable)"
            else -> "Standard Android"
        }
        return "Bloom v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | $model | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | $xiaomiStatus"
    }

    private fun readSystemProperty(key: String): String? = try {
        val sysProps = Class.forName("android.os.SystemProperties")
        val get = sysProps.getMethod("get", String::class.java, String::class.java)
        (get.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }
}
