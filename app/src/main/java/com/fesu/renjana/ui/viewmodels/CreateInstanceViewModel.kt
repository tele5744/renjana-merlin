package com.fesu.renjana.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fesu.renjana.RenjanaApplication
import com.fesu.renjana.core.AppManager
import com.fesu.renjana.core.DeviceDatabase
import com.fesu.renjana.hooks.VirtualSimConfig
import com.fesu.renjana.models.InstanceConfig
import com.fesu.renjana.utils.RenjanaLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CreateInstanceViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "CreateInstanceViewModel"

        /** Carrier presets shown in the Create Instance dropdown. */
        val CARRIER_PRESETS: List<VirtualSimConfig> = listOf(
            VirtualSimConfig.MPT,
            VirtualSimConfig.OOREDOO_MM,
            VirtualSimConfig.ATOM_MM,
            VirtualSimConfig.JIO_IN,
            VirtualSimConfig.AIRTEL_IN
        )

        /** Label shown in the dropdown, e.g. "MPT 41401". */
        fun presetLabel(config: VirtualSimConfig): String =
            "${config.carrierName} ${config.mcc}${config.mnc}"
    }

    private val instanceManager = RenjanaApplication.get().instanceManager

    private val _packageName = MutableStateFlow("")
    val packageName: StateFlow<String> = _packageName.asStateFlow()

    private val _apkPath = MutableStateFlow("")
    val apkPath: StateFlow<String> = _apkPath.asStateFlow()

    private val _appName = MutableStateFlow("")
    val appName: StateFlow<String> = _appName.asStateFlow()

    private val _isCreating = MutableStateFlow(false)
    val isCreating: StateFlow<Boolean> = _isCreating.asStateFlow()

    private val _creationSuccess = MutableStateFlow(false)
    val creationSuccess: StateFlow<Boolean> = _creationSuccess.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Config toggles
    private val _enableGms = MutableStateFlow(false)
    val enableGms: StateFlow<Boolean> = _enableGms.asStateFlow()

    private val _enableFingerprint = MutableStateFlow(true) // default true for better spoofing
    val enableFingerprint: StateFlow<Boolean> = _enableFingerprint.asStateFlow()

    private val _spoofSignature = MutableStateFlow(true)
    val spoofSignature: StateFlow<Boolean> = _spoofSignature.asStateFlow()

    private val _enableAntiDetection = MutableStateFlow(true)
    val enableAntiDetection: StateFlow<Boolean> = _enableAntiDetection.asStateFlow()

    // Device spoof (auto-randomized on prefill)
    private val _spoofModel = MutableStateFlow<String?>(null)
    val spoofModel: StateFlow<String?> = _spoofModel.asStateFlow()

    private val _spoofBrand = MutableStateFlow<String?>(null)
    val spoofBrand: StateFlow<String?> = _spoofBrand.asStateFlow()

    private val _spoofManufacturer = MutableStateFlow<String?>(null)
    val spoofManufacturer: StateFlow<String?> = _spoofManufacturer.asStateFlow()

    private val _spoofAndroidVersion = MutableStateFlow<String?>(null)
    val spoofAndroidVersion: StateFlow<String?> = _spoofAndroidVersion.asStateFlow()

    private val _spoofAndroidId = MutableStateFlow<String?>(null)
    val spoofAndroidId: StateFlow<String?> = _spoofAndroidId.asStateFlow()

    private val _spoofSerial = MutableStateFlow<String?>(null)
    val spoofSerial: StateFlow<String?> = _spoofSerial.asStateFlow()

    // ── Merlin: Virtual SIM ─────────────────────────────────────────────
    private val _enableVirtualSim = MutableStateFlow(true)
    val enableVirtualSim: StateFlow<Boolean> = _enableVirtualSim.asStateFlow()

    /** Currently selected preset, or null = Custom (user-edited MCC/MNC). */
    private val _carrierPreset = MutableStateFlow<VirtualSimConfig>(VirtualSimConfig.MPT)
    val carrierPreset: StateFlow<VirtualSimConfig> = _carrierPreset.asStateFlow()

    private val _isCustomCarrier = MutableStateFlow(false)
    val isCustomCarrier: StateFlow<Boolean> = _isCustomCarrier.asStateFlow()

    private val _virtualSimCarrier = MutableStateFlow(VirtualSimConfig.DEFAULT_CARRIER)
    val virtualSimCarrier: StateFlow<String> = _virtualSimCarrier.asStateFlow()

    private val _virtualSimMcc = MutableStateFlow(VirtualSimConfig.DEFAULT_MCC)
    val virtualSimMcc: StateFlow<String> = _virtualSimMcc.asStateFlow()

    private val _virtualSimMnc = MutableStateFlow(VirtualSimConfig.DEFAULT_MNC)
    val virtualSimMnc: StateFlow<String> = _virtualSimMnc.asStateFlow()

    private val _virtualSimIso = MutableStateFlow(VirtualSimConfig.DEFAULT_ISO)
    val virtualSimIso: StateFlow<String> = _virtualSimIso.asStateFlow()

    /** "MPT 41401" — derived from carrier + MCC + MNC for the UI preview. */
    val operatorNumeric: String
        get() = _virtualSimMcc.value + _virtualSimMnc.value

    // ── Merlin: Per-instance proxy ──────────────────────────────────────
    /** "NONE" (Direct) | "SOCKS5" | "HTTP" */
    private val _proxyType = MutableStateFlow("NONE")
    val proxyType: StateFlow<String> = _proxyType.asStateFlow()

    private val _proxyHost = MutableStateFlow("")
    val proxyHost: StateFlow<String> = _proxyHost.asStateFlow()

    /** Kept as String for the text field; parsed to Int on create. */
    private val _proxyPort = MutableStateFlow("")
    val proxyPort: StateFlow<String> = _proxyPort.asStateFlow()

    private val _proxyUser = MutableStateFlow("")
    val proxyUser: StateFlow<String> = _proxyUser.asStateFlow()

    private val _proxyPass = MutableStateFlow("")
    val proxyPass: StateFlow<String> = _proxyPass.asStateFlow()

    fun prefill(packageName: String, apkPath: String) {
        _packageName.value = packageName
        _apkPath.value = apkPath
        viewModelScope.launch {
            // Extract app name
            val appInfo = AppManager(getApplication()).extractAppInfo(apkPath)
            _appName.value = appInfo?.appName ?: packageName

            // Auto-randomize device identity via Tadiphone (cache-first, local fallback)
            try {
                val repo = RenjanaApplication.get().deviceRepository
                val seed = System.currentTimeMillis()
                val profile = repo.getRandomProfile()
                _spoofModel.value = profile.model
                _spoofBrand.value = profile.brand
                _spoofManufacturer.value = profile.manufacturer
                _spoofAndroidVersion.value = profile.androidVersion
                _spoofAndroidId.value = DeviceDatabase.generateAndroidId(seed)
                _spoofSerial.value = DeviceDatabase.generateSerial(profile.brand, seed)
                RenjanaLog.i(TAG, "Auto-randomized device: ${profile.brand} ${profile.model}")
            } catch (e: Exception) {
                RenjanaLog.w(TAG, "Device randomization failed (non-fatal): ${e.message}")
            }
        }
    }

    fun updateEnableGms(value: Boolean) { _enableGms.value = value }
    fun updateEnableFingerprint(value: Boolean) { _enableFingerprint.value = value }
    fun updateSpoofSignature(value: Boolean) { _spoofSignature.value = value }
    fun updateEnableAntiDetection(value: Boolean) { _enableAntiDetection.value = value }

    // ── Merlin: Virtual SIM updaters ────────────────────────────────────
    fun updateEnableVirtualSim(value: Boolean) { _enableVirtualSim.value = value }

    fun selectCarrierPreset(preset: VirtualSimConfig) {
        _carrierPreset.value = preset
        _isCustomCarrier.value = false
        _virtualSimCarrier.value = preset.carrierName
        _virtualSimMcc.value = preset.mcc
        _virtualSimMnc.value = preset.mnc
        _virtualSimIso.value = preset.isoCountry
    }

    fun selectCustomCarrier() { _isCustomCarrier.value = true }

    fun updateVirtualSimCarrier(value: String) {
        _virtualSimCarrier.value = value
        _isCustomCarrier.value = true
    }

    fun updateVirtualSimMcc(value: String) {
        // Digits only, max 3.
        _virtualSimMcc.value = value.filter { it.isDigit() }.take(3)
        _isCustomCarrier.value = true
    }

    fun updateVirtualSimMnc(value: String) {
        // Digits only, max 3.
        _virtualSimMnc.value = value.filter { it.isDigit() }.take(3)
        _isCustomCarrier.value = true
    }

    // ── Merlin: Proxy updaters ──────────────────────────────────────────
    fun updateProxyType(value: String) {
        _proxyType.value = value.uppercase()
        if (_proxyType.value == "NONE") {
            // Keep the values so switching back restores them, but they
            // are ignored on create when type is NONE.
        }
    }

    fun updateProxyHost(value: String) { _proxyHost.value = value.trim() }
    fun updateProxyPort(value: String) { _proxyPort.value = value.filter { it.isDigit() }.take(5) }
    fun updateProxyUser(value: String) { _proxyUser.value = value }
    fun updateProxyPass(value: String) { _proxyPass.value = value }

    fun createInstance() {
        // ── Merlin: validate SIM + proxy BEFORE creating ──
        if (_enableVirtualSim.value) {
            if (_virtualSimCarrier.value.isBlank()) {
                _error.value = "Carrier name is required when Virtual SIM is on"
                return
            }
            if (_virtualSimMcc.value.length != 3) {
                _error.value = "MCC must be 3 digits (e.g. 414)"
                return
            }
            if (_virtualSimMnc.value.length !in 2..3) {
                _error.value = "MNC must be 2-3 digits (e.g. 01)"
                return
            }
        }
        val proxyPortInt: Int = if (_proxyType.value == "NONE") {
            0
        } else {
            val parsed = _proxyPort.value.toIntOrNull()
            if (_proxyHost.value.isBlank()) {
                _error.value = "Proxy host is required"
                return
            }
            if (parsed == null || parsed !in 1..65535) {
                _error.value = "Proxy port must be 1-65535"
                return
            }
            parsed
        }

        viewModelScope.launch {
            _isCreating.value = true
            try {
                val apkPath = _apkPath.value
                val packageName = _packageName.value

                val appInfo = AppManager(getApplication()).extractAppInfo(apkPath)
                val appName = appInfo?.appName ?: _appName.value.ifBlank { packageName }
                val versionName = appInfo?.versionName ?: "1.0"
                val versionCode = appInfo?.versionCode ?: 1

                RenjanaLog.i(TAG, "Creating instance for $packageName")

                val config = InstanceConfig(
                    enableGms = _enableGms.value,
                    enableFingerprint = _enableFingerprint.value,
                    spoofSignature = _spoofSignature.value,
                    enableAntiDetection = _enableAntiDetection.value,
                    spoofModel = _spoofModel.value,
                    spoofBrand = _spoofBrand.value,
                    spoofManufacturer = _spoofManufacturer.value,
                    spoofAndroidVersion = _spoofAndroidVersion.value,
                    spoofAndroidId = _spoofAndroidId.value,
                    spoofSerial = _spoofSerial.value,
                    // ── Merlin: Virtual SIM + proxy, wired from the UI ──
                    enableVirtualSim = _enableVirtualSim.value,
                    virtualSimCarrier = _virtualSimCarrier.value.ifBlank { VirtualSimConfig.DEFAULT_CARRIER },
                    virtualSimMcc = _virtualSimMcc.value.ifBlank { VirtualSimConfig.DEFAULT_MCC },
                    virtualSimMnc = _virtualSimMnc.value.ifBlank { VirtualSimConfig.DEFAULT_MNC },
                    virtualSimIso = _virtualSimIso.value.ifBlank { VirtualSimConfig.DEFAULT_ISO },
                    proxyType = _proxyType.value,
                    proxyHost = _proxyHost.value,
                    proxyPort = proxyPortInt,
                    proxyUser = _proxyUser.value,
                    proxyPass = _proxyPass.value
                )

                val result = instanceManager.createInstance(
                    packageName = packageName,
                    appName = appName,
                    versionName = versionName,
                    versionCode = versionCode,
                    apkPath = apkPath,
                    accountId = null,
                    config = config
                )

                result.fold(
                    onSuccess = { instance ->
                        val addAppResult = instanceManager.addAppToInstance(
                            instanceId = instance.id,
                            packageName = packageName,
                            appName = appName,
                            versionName = versionName,
                            versionCode = versionCode,
                            apkPath = apkPath
                        )

                        addAppResult.fold(
                            onSuccess = { _creationSuccess.value = true },
                            onFailure = { e -> _error.value = e.message ?: "Failed to add app to instance" }
                        )
                    },
                    onFailure = { e -> _error.value = e.message ?: "Failed to create instance" }
                )
            } catch (e: Exception) {
                RenjanaLog.e(TAG, "Error creating instance: ${e.message}")
                _error.value = e.message ?: "Failed to create instance"
            } finally {
                _isCreating.value = false
            }
        }
    }

    fun clearError() { _error.value = null }
    fun resetSuccess() { _creationSuccess.value = false }
}
