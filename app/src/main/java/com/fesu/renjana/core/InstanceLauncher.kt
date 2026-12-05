package com.fesu.renjana.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import com.fesu.renjana.RenjanaApplication
import com.fesu.renjana.models.Instance
import com.fesu.renjana.utils.RenjanaLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Carries all per-launch app data needed by [InstanceLauncher] internally.
 * Decouples the launch path from the single-app [Instance] model so that
 * any app in the instance's InstanceApp table can be launched independently.
 */
data class InstanceLaunchData(
    val instance: Instance,
    val packageName: String,
    val apkPath: String,
    val appName: String
)

internal fun launchInstanceGateFailure(appCount: Int): LaunchResult.Failure? = when {
    appCount == 0 -> LaunchResult.Failure("No apps added to this instance. Add an app first.")
    appCount > 1 -> LaunchResult.Failure("Multiple apps in this instance. Choose an app to launch.")
    else -> null
}

/**
 * InstanceLauncher — Launches a container instance.
 *
 * Strategy (priority order):
 * 1. StubActivity path (WITH isolation) — DEFAULT
 *    Uses Pine hooks + VirtualClassLoader + StubActivity delegation.
 *    Provides storage isolation, GMS account virtualization, and hook-based
 *    interception. This is the primary launch path for virtualized instances.
 *
 * 2. No direct-launch fallback (2026-12-05 correction):
 *    getLaunchIntentForPackage() opens the REAL app on the real phone —
 *    that is not virtualization and is never used. If the stub launch
 *    fails, launch fails with a clear message instead.
 *
 * WrapperActivity (the old Strategy 2) is deprecated and no longer used.
 */
class InstanceLauncher(private val context: Context) {
    companion object {
        private const val TAG = "InstanceLauncher"
    }

    /**
     * Backward-compatible entry point. Picks the single app from the instance's
     * InstanceApp table and delegates to [launchApp].
     *
     * - 0 apps  → Failure (prompt user to add an app first)
     * - 1 app   → delegates to launchApp
     * - 2+ apps → Failure (caller should show an app-picker UI and call launchApp directly)
     */
    suspend fun launchInstance(instanceId: String): LaunchResult {
        val apps = withContext(Dispatchers.IO) {
            RenjanaApplication.get().database.instanceAppDao()
                .getAppsForInstanceOnce(instanceId)
        }
        if (apps.isEmpty()) {
            val instance = withContext(Dispatchers.IO) {
                RenjanaApplication.get().instanceManager.getInstanceById(instanceId)
            }
            if (instance != null && instance.packageName.isNotBlank()) {
                return launchApp(instanceId, instance.packageName)
            }
        }
        launchInstanceGateFailure(apps.size)?.let { failure ->
            if (apps.isEmpty()) {
                RenjanaLog.e(TAG, "No apps in instance $instanceId")
            } else {
                RenjanaLog.w(TAG, "Multiple apps in instance $instanceId — caller must choose an app")
            }
            return failure
        }
        return launchApp(instanceId, apps.first().packageName)
    }

    /**
     * Primary launch method for multi-app instances.
     * Resolves the [Instance] and the specific [InstanceAppEntity] for [packageName],
     * then drives the full stub-launch / direct-launch strategy.
     */
    suspend fun launchApp(instanceId: String, packageName: String): LaunchResult {
        return withContext(Dispatchers.Main) {
            try {
                val instanceManager = RenjanaApplication.get().instanceManager
                val instance = withContext(Dispatchers.IO) {
                    instanceManager.getInstanceById(instanceId)
                } ?: return@withContext LaunchResult.Failure("Instance not found: $instanceId")

                val appEntry = withContext(Dispatchers.IO) {
                    RenjanaApplication.get().database.instanceAppDao()
                        .getApp(instanceId, packageName)
                }

                val targetApkPath = appEntry?.apkPath?.ifBlank { null }
                    ?: instance.apkPath.ifBlank { null }
                    ?: try {
                        context.packageManager.getApplicationInfo(packageName, 0).sourceDir
                    } catch (_: Exception) { null }

                if (targetApkPath.isNullOrBlank()) {
                    RenjanaLog.e(TAG, "App $packageName has empty apkPath in instance $instanceId — cannot launch")
                    return@withContext LaunchResult.Failure("App APK path not found. Try removing and re-adding the app.")
                }

                // Crash fix (2026-12-05, vivo V2254): MIUI system apps
                // (e.g. com.miui.gallery) crash on non-MIUI devices with
                // NoClassDefFoundError: miui.cloud.os.SystemProperties —
                // the MIUI framework jars do not exist on vivo / other
                // non-Xiaomi phones. Block the launch with a clear
                // message instead of letting the guest crash.
                if (packageName.startsWith("com.miui.") &&
                    !Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
                ) {
                    RenjanaLog.e(TAG, "MIUI app $packageName cannot run on ${Build.MANUFACTURER} — MIUI framework missing")
                    return@withContext LaunchResult.Failure(
                        "This is a MIUI system app and needs Xiaomi/MIUI framework, which is not on this ${Build.MANUFACTURER} phone. Try a non-MIUI app instead."
                    )
                }

                // Black-screen fix (2026-12-05): Gmail is a GMS-first app —
                // with GMS virtualization OFF (the default) the container
                // reports Play Services as missing and blocks the GMS
                // broker bind, so Gmail has no account/auth and its window
                // never renders. Warn instead of leaving a black screen;
                // launch still proceeds (the guest may show its sign-in UI).
                if (packageName == "com.google.android.gm" && !instance.config.enableGms) {
                    RenjanaLog.w(TAG, "Launching Gmail with GMS disabled — Play Services will appear missing")
                    try {
                        Toast.makeText(
                            context,
                            "Gmail needs Google Play Services: enable GMS in this instance's Config and assign a Google account, or it may stay blank.",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (_: Throwable) {}
                }

                // Import into the virtual phone (2026-12-05): copy the
                // installed app's APKs (base + ALL split APKs) into the
                // instance's own storage, and launch from that copy.
                // Loading the guest from /data/app directly left
                // Gmail's launcher class unfound (ClassNotFoundException)
                // because its code split was not in the dex path.
                // The virtual phone must own its imported copy — never
                // open the real app on the real phone.
                val importedApkPath = importGuestApks(packageName, instance.dataPath)
                val launchData = InstanceLaunchData(
                    instance = instance,
                    packageName = packageName,
                    apkPath = importedApkPath ?: targetApkPath,
                    appName = appEntry?.appName ?: instance.appName
                )

                RenjanaLog.i(TAG, "Launching app $packageName in instance $instanceId")

                // Cache the instance so StubActivity can resolve dataPath/packageName
                // synchronously in attachBaseContext/onCreate without runBlocking on the main thread.
                ActivityStubManager.cacheInstance(instance)

                // Start foreground service so container stays alive when minimized
                InstanceLifecycleService.startForInstance(context, instanceId)

                // Strategy 1: StubActivity path (WITH isolation) — DEFAULT
                val launched = tryStubLaunch(launchData)

                if (launched) {
                    RenjanaLog.i(TAG, "StubActivity launch succeeded for ${launchData.packageName}")
                } else {
                    // Correction (2026-12-05): NO direct-launch fallback.
                    // Renjana is a virtual phone — opening the real app
                    // on the real phone is not a fallback, it is the
                    // wrong product. Fail with a clear message instead.
                    RenjanaLog.e(TAG, "StubActivity launch failed for ${launchData.packageName} — not opening the real app")
                    return@withContext LaunchResult.Failure(
                        "Could not start ${launchData.packageName} inside the virtual phone. Try removing and re-adding the app to the instance."
                    )
                }

                // Update lastUsed in background
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        instanceManager.updateInstanceUsage(
                            instanceId,
                            System.currentTimeMillis(),
                            true
                        )
                    } catch (e: Exception) {
                        RenjanaLog.e(TAG, "Failed to update usage: ${e.message}")
                    }
                }
                LaunchResult.Success
            } catch (e: Exception) {
                RenjanaLog.e(TAG, "launchApp failed: ${e.message}")
                LaunchResult.Failure(e.message ?: "Unknown error")
            }
        }
    }

    /**
     * Import a guest app into the virtual phone: copy the installed app's
     * APK files (base + every split APK from PackageManager) into the
     * instance's own storage under `<instanceDataPath>/packages/<pkg>/apk/`.
     *
     * The virtual phone owns this copy — the guest classloader loads from
     * it, so all of the app's code splits are present in the dex path
     * (this is what was missing for Gmail: its launcher class was not in
     * base.apk + config splits alone). Returns the copied base.apk path,
     * or null if the copy failed (caller falls back to the installed path).
     */
    private fun importGuestApks(packageName: String, instanceDataPath: String): String? {
        return try {
            val ai = context.packageManager.getApplicationInfo(packageName, 0)
            val sources = (listOfNotNull(ai.sourceDir, ai.publicSourceDir) +
                (ai.splitSourceDirs?.toList().orEmpty()) +
                (ai.splitPublicSourceDirs?.toList().orEmpty()))
                .distinct().filter { java.io.File(it).exists() }
            if (sources.isEmpty()) return null
            val destDir = java.io.File(instanceDataPath, "packages/$packageName/apk").apply { mkdirs() }
            var copiedBase: String? = null
            for (src in sources) {
                val srcFile = java.io.File(src)
                val dest = java.io.File(destDir, srcFile.name)
                // Copy only when missing or size changed (idempotent).
                if (!dest.exists() || dest.length() != srcFile.length()) {
                    srcFile.copyTo(dest, overwrite = true)
                }
                if (srcFile.name == "base.apk") copiedBase = dest.absolutePath
            }
            if (copiedBase == null) {
                // No base.apk among sources (unusual) — use the first copy.
                copiedBase = java.io.File(destDir, java.io.File(sources.first()).name).absolutePath
            }
            RenjanaLog.i(TAG, "Imported ${sources.size} APK(s) for $packageName into virtual phone: $destDir")
            copiedBase
        } catch (e: Throwable) {
            RenjanaLog.w(TAG, "Failed to import APKs for $packageName into virtual phone: ${e.message}")
            null
        }
    }

    /**
     * StubActivity launch path — the DEFAULT strategy with full isolation.
     *
     * Steps:
     * 1. Register deep link schemes from the guest APK manifest
     * 2. Resolve the guest's launcher Activity class name
     * 3. Allocate a StubActivity slot via ActivityStubManager and build the launch Intent
     * 4. Start the stub Activity
     *
     * Everything else — the guest VirtualClassLoader, Pine hooks, GMS account
     * assignment, fingerprint spoofing, guest Application and ContentProviders —
     * is set up by StubActivity.onCreate INSIDE the stub process (:p0-:p9), which
     * is where the guest code actually runs. Setting it up here would only hook
     * Renjana's own main process and leak process-global hooks into the host UI.
     *
     * @return true if the stub was launched successfully, false on any failure
     */
    private suspend fun tryStubLaunch(launchData: InstanceLaunchData): Boolean {
        val instance = launchData.instance
        return try {
            // Register deep link schemes from the guest APK manifest
            try {
                RenjanaApplication.get().intentRouter.filterManager
                    .registerSchemesFromApk(launchData.apkPath, instance.id)
            } catch (e: Throwable) {
                RenjanaLog.w(TAG, "Failed to register deep link schemes for ${launchData.packageName}: ${e.message}")
            }

            // Resolve the guest's launcher Activity class name
            val apkLoader = ApkLoader(context)
            val guestClassName = apkLoader.getLauncherActivity(launchData.apkPath, launchData.packageName)
            if (guestClassName.isNullOrEmpty()) {
                RenjanaLog.e(TAG, "No launcher activity found in ${launchData.apkPath}")
                return false
            }
            RenjanaLog.i(TAG, "Guest launcher activity: $guestClassName")

            // Allocate a StubActivity slot and build the launch Intent
            val stubIntent = ActivityStubManager.buildStubIntent(
                context = context,
                instanceId = instance.id,
                guestClass = guestClassName,
                guestIntent = null,
                apkPath = launchData.apkPath,
                launchMode = ActivityStubManager.LAUNCH_STANDARD,
                instance = instance,
                targetPackageName = launchData.packageName,
                targetAppName = launchData.appName
            )
            if (stubIntent == null) {
                RenjanaLog.e(TAG, "No free StubActivity slots available for ${launchData.packageName}")
                return false
            }

            stubIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(stubIntent)

            // Register per-app runtime state (the stub's report-to-service is the
            // authoritative registration; this covers the window until it fires).
            val stubIndex = stubIntent.getIntExtra(StubActivity.EXTRA_STUB_INDEX, -1)
            if (stubIndex >= 0) {
                AppRuntimeRegistry.register(
                    instanceId = instance.id,
                    packageName = launchData.packageName,
                    appName = launchData.appName,
                    stubIndex = stubIndex
                )
            }
            true
        } catch (e: Throwable) {
            RenjanaLog.e(TAG, "tryStubLaunch failed for ${launchData.packageName}: ${e.message}")
            false
        }
    }

    // tryDirectLaunch removed (2026-12-05): opening the real app via
    // getLaunchIntentForPackage() is not virtualization — Renjana is a
    // virtual phone, the guest must run inside it from its imported copy.
}
