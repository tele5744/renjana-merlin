# Merlin fork — Renjana + Virtual SIM + Proxy + Android 16

Fork of `josskixg/renjana` (v0.2.0, commit 14302a5, Apache-2.0).
Base already had: Pine hook engine, multi-instance containers,
fingerprint spoofing, GMS isolation, PlayIntegrity / SafetyNet bypass
stubs, XposedEntry. It did NOT have the three things asked for.

## What was checked in the base (verified by grep, 2026-12-05)

- `compileSdk 34 / targetSdk 34`, minSdk 29, AGP 8.5.0, Kotlin 1.9.20,
  Pine core 0.3.0 / xposed 0.2.0. No SDK 36 handling.
- Telephony: only `getDeviceId / getImei / getSubscriberId` hooked.
  No `getSimState`, no `getSimOperator`, no `SubscriptionManager`.
- `DeviceFingerprint.generateSubscriberId()` hard-coded MCC `310` / MNC `260` (US T-Mobile).
- `InstanceConfig.isolateNetwork` was a stub: comment says "hooks are not wired".
  No SOCKS5 / HTTP proxy code anywhere.
- `.github/workflows/android.yml` was `workflow_dispatch` only, no push trigger,
  no Android SDK 36 setup.

## What Merlin added

1. **Virtual SIM — `hooks/VirtualSimConfig.kt`, `hooks/VirtualSimHook.kt`**
   - Per-instance carrier / MCC / MNC / ISO. Default MPT `41401` (mm).
     Presets: MPT 41401, Ooredoo 41405, ATOM 41406, Jio 405861, Airtel 40445.
   - Hooks `getSimState` -> `SIM_STATE_READY (5)`,
     `getSimOperator / getSimOperatorNumeric / getNetworkOperator` -> MCC+MNC,
     `getSimOperatorName / getNetworkOperatorName` -> carrier,
     `getSimCountryIso` -> ISO.
   - Wired in `PineHookManager.hookFingerprintHooks()` + a
     `SubscriptionManager.getActiveSubscriptionInfoList` hook (logs, returns
     real list — building a synthetic SubscriptionInfo safely on SDK 36
     is not done yet).
   - `DeviceFingerprint.generateSubscriberId()` now uses `41401` defaults
     instead of hard-coded `310260`.
   - `InstanceConfig` fields: `enableVirtualSim`, `virtualSimCarrier`,
     `virtualSimMcc`, `virtualSimMnc`, `virtualSimIso`.

2. **Per-instance proxy — `proxy/ProxyConfig.kt`, `proxy/ProxyManager.kt`**
   - SOCKS5 / HTTP, host / port / user / pass, per instance.
   - Applied in `PineHookManager.installGuestHooks()` via
     `ProxyManager.applyToVirtualProcess()` — System properties +
     `ProxySelector`, virtual process only, host untouched.
   - `InstanceConfig` fields: `proxyType`, `proxyHost`, `proxyPort`,
     `proxyUser`, `proxyPass`. Use sticky/static, not rotating.
   - Limit: OkHttp / HttpURLConnection respect it; raw sockets / native
     code can bypass an HTTP proxy. Full per-app VPN (tun2socks) is not
     included.

3. **Android 16 — `compat/Android16Compat.kt`**
   - `app/build.gradle`: `compileSdk 34 -> 36`, `targetSdk 34 -> 36`.
   - `gradle.properties`: `suppressUnsupportedCompileSdk 34 -> 36`.
   - `RenjanaApplication.onCreate()`: `Android16Compat.apply()` before Pine init
     (hidden-API exemption + SDK/ABI logging).
   - Pine 0.3.0 is old — some hidden binder methods changed in Android 16,
     expect per-method fixes in `PineHookManager` from logcat.

4. **Cloud build — `.github/workflows/android.yml`**
   - Added `push: branches [main, master]` (was dispatch-only).
   - Added `android-actions/setup-android@v3` + `platforms;android-36`.
   - On push, builds debug APK and uploads artifact
     `renjana-merlin-debug-apk` (`app-debug.apk`, 30 days).

## How to build (no PC)

1. Create a new GitHub repo, push this folder (`renjana-merlin/`).
2. Actions -> Android CI runs on push. Download `renjana-merlin-debug-apk`.
3. Install on Redmi Note 14 5G (Android 16). Create an instance,
   set carrier MCC/MNC + proxy in InstanceConfig (UI wiring for those
   fields is still TODO — edit the config in code / DB for now, or add
   the two text fields in the Create Instance screen).
4. Launch a simple guest app first, check logcat for Pine hook errors.

## What is STILL not done / not tested — read this

- **Not tested on Android 16.** No on-device run, no GitHub Actions run
  was done here. The APK has not been produced yet. Do not call this done
  until Actions is green and the app launches a guest on the Redmi.
- **GMS:** Renjana's GMS isolation is claimed in its README, not verified
  here. Play Store / Play Integrity `MEETS_DEVICE_INTEGRITY` will almost
  certainly not pass in a container.
- **Xposed:** Renjana's Xposed support is root-only / in planning in its
  roadmap. Pine Xposed bridge is bundled, but system-framework modules
  will not load without root.
- **Play Integrity / SafetyNet bypass:** Renjana ships bypass stubs.
  They are not verified, and spoofing attestation to deceive an app is
  not supported — use test accounts only.
- **Test identifiers only.** IMEI / IMSI / Android ID here are randomly
  generated test values (Renjana's DeviceFingerprint + VirtualSim).
  Never copy a real phone's IMEI, fingerprint, or SIM identity.
- **UI:** done 2026-12-05 — see section 5 below. Create Instance now has
  Virtual SIM + proxy fields, saved to Room and applied on launch.

## 5. Create Instance UI wiring (done 2026-12-05)

The SIM / proxy fields existed in `InstanceConfig` but had no UI and, worse,
no persistence — `InstanceEntity` / `entityToInstance` / `instanceToEntity`
did not copy them, so a relaunch from Room would have reverted to defaults.
Fixed end-to-end:

- **UI — `ui/screens/CreateInstanceScreen.kt`**
  Both the full screen and the bottom-sheet (`CreateInstanceSheetContent`)
  now show the same two new sections, via shared `VirtualSimSection` /
  `ProxySection` composables:
  - Virtual SIM: "Enable Virtual SIM" toggle, carrier dropdown
    (MPT 41401, Ooredoo 41405, ATOM 41406, Jio 405861, Airtel 40445, Custom…),
    editable Carrier / MCC (3 digits) / MNC (2-3 digits) fields, and an
    operator preview (`41401 • MPT (mm)`). Picking a preset fills the fields;
    editing a field switches to Custom.
  - Proxy: Type dropdown (Direct / SOCKS5 / HTTP), Host, Port, Username,
    Password (masked). Fields hidden when Direct.
- **ViewModel — `ui/viewmodels/CreateInstanceViewModel.kt`**
  New StateFlows + updaters for all of the above, `CARRIER_PRESETS` list,
  validation before create (MCC 3 digits, MNC 2-3 digits, proxy host +
  port 1-65535 when enabled, error shown via Snackbar), and the
  `InstanceConfig(...)` built in `createInstance()` now carries
  `enableVirtualSim / virtualSimCarrier / Mcc / Mnc / Iso` and
  `proxyType / Host / Port / User / Pass`.
- **Persistence — Room v6 -> v7**
  `database/Entities.kt`: 10 new columns on `InstanceEntity` (defaults
  MPT 41401 / Direct). `database/RenjanaDatabase.kt`: `MIGRATION_6_7`
  (`ALTER TABLE … ADD COLUMN …` for each, registered in `getInstance`).
  `database/Daos.kt`: new `updateVirtualSimAndProxy()`.
  `core/InstanceManager.kt`: `entityToInstance` / `instanceToEntity` copy
  all 10 fields, and `updateInstanceConfig()` also persists them (so the
  Instance Detail screen's `config.copy(...)` edits do not wipe them).
- **Launch — so the UI choice actually reaches the guest**
  `core/ActivityStubManager.kt`: `buildStubIntent()` now puts 10 new
  `StubActivity.EXTRA_*` extras (SIM + proxy). `core/StubActivity.kt`:
  new EXTRA constants, reads them in `onCreate`, and the fallback
  `InstanceConfig` (used when the cached instance is gone after a process
  restart) now includes them — previously it only carried GMS / fingerprint /
  signature / anti-detection. `core/IntentRouter.kt`: the 4-arg
  `registerVirtualPackage()` now passes the cached instance to
  `installGuestHooks()` instead of null, so proxy + SIM apply there too.
- **Hook gating fix — `hooks/PineHookManager.kt`**
  Virtual SIM hooks were inside `hookFingerprintHooks()`, which only runs
  when fingerprint spoofing is on — turning fingerprint off silently
  disabled the SIM. They are now a separate `hookVirtualSimHooks()`,
  gated on `enableVirtualSim` only, called from `installGuestHooks()`.

  Full flow, verified by reading the code (not yet run on device):
  Create screen -> ViewModel -> InstanceConfig -> InstanceManager ->
  Room v7 -> InstanceLauncher.getInstanceById -> ActivityStubManager.cacheInstance
  + buildStubIntent extras -> StubActivity -> PineHookManager.installGuestHooks
  -> registerInstanceConfig + ProxyManager.applyToVirtualProcess +
  hookVirtualSimHooks.

## Files changed (Merlin)

- Added: `hooks/VirtualSimConfig.kt`, `hooks/VirtualSimHook.kt`,
  `proxy/ProxyConfig.kt`, `proxy/ProxyManager.kt`,
  `compat/Android16Compat.kt`, `MERLIN_CHANGES.md`
- Edited: `models/Instance.kt`, `hooks/PineHookManager.kt`,
  `hooks/DeviceFingerprint.kt`, `RenjanaApplication.kt`,
  `app/build.gradle`, `gradle.properties`,
  `.github/workflows/android.yml`
- Edited for UI wiring: `ui/screens/CreateInstanceScreen.kt`,
  `ui/viewmodels/CreateInstanceViewModel.kt`,
  `database/Entities.kt`, `database/Daos.kt`, `database/RenjanaDatabase.kt`,
  `core/InstanceManager.kt`, `core/ActivityStubManager.kt`,
  `core/StubActivity.kt`, `core/IntentRouter.kt`
- Base files otherwise untouched. Original LICENSE (Apache-2.0) kept.
