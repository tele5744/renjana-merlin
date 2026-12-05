package com.fesu.renjana.hooks

import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.fesu.renjana.models.InstanceConfig
import com.fesu.renjana.utils.RenjanaLog
import de.robv.android.xposed.XC_MethodHook

/**
 * Merlin addition — Virtual SIM hook (Pine / Xposed style).
 *
 * Renjana already hooked getDeviceId / getImei / getSubscriberId.
 * It did NOT hook the SIM-state / operator methods, so a guest app
 * calling getSimState() still saw SIM_STATE_ABSENT, and
 * getSimOperator() still returned the host / empty value.
 *
 * This factory returns SIM_STATE_READY (5), the per-instance
 * carrier name, and MCC+MNC from InstanceConfig (via VirtualSimConfig),
 * instead of Renjana's hard-coded US 310260.
 *
 * How it is wired: PineHookManager.hookFingerprintHooks() now also hooks
 * getSimState, getSimOperator, getSimOperatorName, getNetworkOperator,
 * getNetworkOperatorName, getSimOperatorNumeric, and
 * SubscriptionManager.getActiveSubscriptionInfoList with this factory.
 *
 * LIMIT: this intercepts the Java TelephonyManager / SubscriptionManager
 * path. Apps that talk to the RIL / modem directly, or that check
 * Play Integrity, will still see no real SIM. No container can fake
 * a modem without root.
 */
object VirtualSimHook {
    private const val TAG = "VirtualSimHook"

    fun configFor(instanceConfig: InstanceConfig?): VirtualSimConfig {
        if (instanceConfig == null) return VirtualSimConfig()
        return VirtualSimConfig(
            carrierName = instanceConfig.virtualSimCarrier.ifBlank { VirtualSimConfig.DEFAULT_CARRIER },
            mcc = instanceConfig.virtualSimMcc.ifBlank { VirtualSimConfig.DEFAULT_MCC },
            mnc = instanceConfig.virtualSimMnc.ifBlank { VirtualSimConfig.DEFAULT_MNC },
            isoCountry = instanceConfig.virtualSimIso.ifBlank { VirtualSimConfig.DEFAULT_ISO },
            enabled = instanceConfig.enableVirtualSim
        )
    }

    fun createSimStateHook(): XC_MethodHook {
        return object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val instanceId = CoreHooks.getCurrentInstanceId(
                        param.thisObject?.javaClass?.classLoader
                            ?: param.method.declaringClass?.classLoader
                    ) ?: return
                    val config = CoreHooks.instanceConfigs[instanceId]
                    val sim = configFor(config)
                    if (!sim.enabled) return
                    when (param.method.name) {
                        "getSimState", "getSimStateForSlotIndex" ->
                            param.result = TelephonyManager.SIM_STATE_READY // 5
                        "getSimOperator", "getSimOperatorNumeric", "getNetworkOperator" ->
                            param.result = sim.operatorNumeric
                        "getSimOperatorName", "getNetworkOperatorName" ->
                            param.result = sim.carrierName
                        "getSimCountryIso", "getNetworkCountryIso" ->
                            param.result = sim.isoCountry
                    }
                } catch (e: Exception) {
                    RenjanaLog.e(TAG, "VirtualSim hook error: ${e.message}")
                }
            }
        }
    }

    /** SubscriptionManager hook — return an empty list safely if construction fails. */
    fun createSubscriptionHook(): XC_MethodHook {
        return object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                // Renjana has no synthetic SubscriptionInfo builder that is
                // safe on SDK 36. Returning the real list (usually empty in
                // a container) is safer than crashing the guest with a
                // badly-constructed SubscriptionInfo. The TelephonyManager
                // hooks above are the primary SIM signal.
                RenjanaLog.v(TAG, "SubscriptionManager.${param.method.name} called in container")
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun installForInstance(subscriptionManager: SubscriptionManager) {
        // Kept for API symmetry — actual hooking is done by PineHookManager.
    }
}
