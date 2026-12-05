package com.fesu.renjana.compat

import android.os.Build
import com.fesu.renjana.utils.RenjanaLog

/**
 * Merlin addition — Android 16 (SDK 36) compatibility.
 *
 * Renjana was compileSdk / targetSdk 34, with no SDK 36 handling
 * except a logcat note. This file:
 *  1. Exempts hidden APIs via VMRuntime.setHiddenApiExemptions(["L"])
 *     — Pine already unseals, but this is the explicit fallback and
 *     must run before Pine init in RenjanaApplication.onCreate().
 *  2. Logs SDK / ABI so a crash report shows at once whether the
 *     device is Android 16 arm64-v8a (the target phone).
 *  3. Documents what still needs SDK 36 work: Pine 0.3.0 is old,
 *     AGP 8.5.0 + compileSdk 36 needs suppressUnsupportedCompileSdk=36
 *     (set in gradle.properties), and some hidden binder methods
 *     changed in Android 16 — expect per-method fixes in PineHookManager.
 */
object Android16Compat {
    private const val TAG = "Android16Compat"

    fun apply(): Boolean {
        logEnvironment()
        return exemptHiddenApis()
    }

    fun exemptHiddenApis(): Boolean {
        return try {
            val runtimeClass = Class.forName("dalvik.system.VMRuntime")
            val getRuntime = runtimeClass.getDeclaredMethod("getRuntime")
            val runtime = getRuntime.invoke(null)
            val setExemptions = runtime.javaClass
                .getDeclaredMethod("setHiddenApiExemptions", Array<String>::class.java)
            setExemptions.invoke(runtime, arrayOf("L"))
            RenjanaLog.i(TAG, "Hidden-API exemption applied")
            true
        } catch (t: Throwable) {
            RenjanaLog.w(TAG, "Hidden-API exemption failed (Pine may still unseal): $t")
            false
        }
    }

    fun logEnvironment() {
        RenjanaLog.i(TAG, "SDK=${Build.VERSION.SDK_INT} RELEASE=${Build.VERSION.RELEASE} " +
            "ABI=${Build.SUPPORTED_ABIS.firstOrNull()} 64-bit=${is64Bit()}")
    }

    fun is64Bit(): Boolean = Build.SUPPORTED_ABIS.contains("arm64-v8a")
    fun isAndroid16OrAbove(): Boolean = Build.VERSION.SDK_INT >= 36
}
