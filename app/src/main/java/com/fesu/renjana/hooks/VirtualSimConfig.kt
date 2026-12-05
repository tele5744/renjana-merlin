package com.fesu.renjana.hooks

/**
 * Merlin addition — Virtual SIM config, per instance.
 *
 * Renjana's original DeviceFingerprint hard-coded MCC 310 / MNC 260 (US T-Mobile)
 * for the IMSI. That is wrong for Myanmar / India users and cannot be changed
 * from the UI. This config makes carrier, MCC, MNC and ISO country per-instance.
 *
 * Defaults are MPT Myanmar (41401) — change them in InstanceConfig, not here.
 * These are TEST values for the virtual container only. There is no real SIM,
 * no modem, no phone number. Do not put a real IMEI / IMSI here.
 */
data class VirtualSimConfig(
    val carrierName: String = DEFAULT_CARRIER,
    val mcc: String = DEFAULT_MCC,
    val mnc: String = DEFAULT_MNC,
    val isoCountry: String = DEFAULT_ISO,
    val enabled: Boolean = true
) {
    val operatorNumeric: String get() = mcc + mnc

    companion object {
        const val DEFAULT_CARRIER = "MPT"
        const val DEFAULT_MCC = "414"
        const val DEFAULT_MNC = "01"
        const val DEFAULT_ISO = "mm"

        // Presets — MCC MNC
        val MPT = VirtualSimConfig("MPT", "414", "01", "mm")
        val OOREDOO_MM = VirtualSimConfig("Ooredoo", "414", "05", "mm")
        val ATOM_MM = VirtualSimConfig("ATOM", "414", "06", "mm")
        val JIO_IN = VirtualSimConfig("Jio", "405", "861", "in")
        val AIRTEL_IN = VirtualSimConfig("Airtel", "404", "45", "in")
    }
}
