// Inset pattern: Use Scaffold + TopAppBar, apply only `.padding(padding)` from Scaffold to content.
// Do NOT add manual statusBarsPadding — Scaffold+TopAppBar already handles status bar inset.

package com.fesu.renjana.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fesu.renjana.hooks.VirtualSimConfig
import com.fesu.renjana.ui.components.AppIcon
import com.fesu.renjana.ui.viewmodels.CreateInstanceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateInstanceScreen(
    onNavigateBack: () -> Unit,
    packageName: String = "",
    apkPath: String = "",
    viewModel: CreateInstanceViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val pkg by viewModel.packageName.collectAsState()
    val path by viewModel.apkPath.collectAsState()
    val appName by viewModel.appName.collectAsState()
    val isCreating by viewModel.isCreating.collectAsState()
    val creationSuccess by viewModel.creationSuccess.collectAsState()
    val error by viewModel.error.collectAsState()

    val enableGms by viewModel.enableGms.collectAsState()
    val enableFingerprint by viewModel.enableFingerprint.collectAsState()
    val spoofSignature by viewModel.spoofSignature.collectAsState()
    val enableAntiDetection by viewModel.enableAntiDetection.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(packageName, apkPath) {
        if (packageName.isNotBlank() && apkPath.isNotBlank()) {
            viewModel.prefill(packageName, apkPath)
        }
    }

    LaunchedEffect(creationSuccess) {
        if (creationSuccess) {
            viewModel.resetSuccess()
            onNavigateBack()
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Create Instance") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // App summary card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pkg.isNotBlank()) {
                        AppIcon(packageName = pkg, size = 56.dp)
                    } else {
                        Icon(
                            Icons.Filled.PhoneAndroid,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = appName.ifBlank { "Unknown App" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pkg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = path,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Text(
                text = "Configuration",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Config toggles
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column {
                    ConfigToggleRow(
                        title = "Google services (GMS)",
                        subtitle = "Support Google Sign-In, Firebase, and Play Billing",
                        checked = enableGms,
                        onCheckedChange = { viewModel.updateEnableGms(it) }
                    )
                    Divider()
                    ConfigToggleRow(
                        title = "Spoof Signature",
                        subtitle = "Hide the original APK signature",
                        checked = spoofSignature,
                        onCheckedChange = { viewModel.updateSpoofSignature(it) }
                    )
                    Divider()
                    ConfigToggleRow(
                        title = "Anti-Detection",
                        subtitle = "Prevent detection by target app",
                        checked = enableAntiDetection,
                        onCheckedChange = { viewModel.updateEnableAntiDetection(it) }
                    )
                    Divider()
                    ConfigToggleRow(
                        title = "Device fingerprint spoofing",
                        subtitle = "Randomize device identity signals",
                        checked = enableFingerprint,
                        onCheckedChange = { viewModel.updateEnableFingerprint(it) }
                    )
                }
            }

            // Merlin: Virtual SIM + per-instance proxy (was TODO in MERLIN_CHANGES.md)
            VirtualSimSection(viewModel = viewModel)
            ProxySection(viewModel = viewModel)

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = { viewModel.createInstance() },
                modifier = Modifier.fillMaxWidth(),
                enabled = pkg.isNotBlank() && path.isNotBlank() && !isCreating,
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isCreating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Creating…")
                } else {
                    Text("Create Instance")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateInstanceSheetContent(
    packageName: String,
    apkPath: String,
    onDismiss: () -> Unit,
    viewModel: CreateInstanceViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val pkg by viewModel.packageName.collectAsState()
    val path by viewModel.apkPath.collectAsState()
    val appName by viewModel.appName.collectAsState()
    val isCreating by viewModel.isCreating.collectAsState()
    val creationSuccess by viewModel.creationSuccess.collectAsState()
    val error by viewModel.error.collectAsState()

    val enableGms by viewModel.enableGms.collectAsState()
    val enableFingerprint by viewModel.enableFingerprint.collectAsState()
    val spoofSignature by viewModel.spoofSignature.collectAsState()
    val enableAntiDetection by viewModel.enableAntiDetection.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(packageName, apkPath) {
        if (packageName.isNotBlank() && apkPath.isNotBlank()) {
            viewModel.prefill(packageName, apkPath)
        }
    }

    LaunchedEffect(creationSuccess) {
        if (creationSuccess) {
            viewModel.resetSuccess()
            onDismiss()
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Sheet drag handle label
        Text(
            text = "Create Instance",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        // App summary card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pkg.isNotBlank()) {
                    AppIcon(packageName = pkg, size = 56.dp)
                } else {
                    Icon(
                        Icons.Filled.PhoneAndroid,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = appName.ifBlank { "Unknown App" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pkg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = path,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Config toggles
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column {
                ConfigToggleRow(
                    title = "Google Mobile Services (GMS)",
                    subtitle = "Support Google Sign-In, Firebase, and Play Billing",
                    checked = enableGms,
                    onCheckedChange = { viewModel.updateEnableGms(it) }
                )
                Divider()
                ConfigToggleRow(
                    title = "Spoof Signature",
                    subtitle = "Spoof app signature for compatibility",
                    checked = spoofSignature,
                    onCheckedChange = { viewModel.updateSpoofSignature(it) }
                )
                Divider()
                ConfigToggleRow(
                    title = "Anti-Detection",
                    subtitle = "Hide cloned app from detection",
                    checked = enableAntiDetection,
                    onCheckedChange = { viewModel.updateEnableAntiDetection(it) }
                )
                Divider()
                ConfigToggleRow(
                    title = "Device Fingerprint Spoofing",
                    subtitle = "Randomize device identity signals",
                    checked = enableFingerprint,
                    onCheckedChange = { viewModel.updateEnableFingerprint(it) }
                )
            }
        }

        // Merlin: Virtual SIM + per-instance proxy (same sections as the full screen)
        VirtualSimSection(viewModel = viewModel)
        ProxySection(viewModel = viewModel)

        Button(
            onClick = { viewModel.createInstance() },
            modifier = Modifier.fillMaxWidth(),
            enabled = pkg.isNotBlank() && path.isNotBlank() && !isCreating,
            shape = RoundedCornerShape(12.dp)
        ) {
            if (isCreating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Create Instance")
            }
        }

        // Bottom spacing for navigation bar
        Spacer(modifier = Modifier.height(24.dp))
        Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

// ── Merlin: Virtual SIM section ──────────────────────────────────────────
// Toggle + carrier preset dropdown (MPT 41401, Ooredoo 41405, ATOM 41406,
// Jio 405861, Airtel 40445, Custom) + editable Carrier / MCC / MNC.
// Picking a preset fills the fields; editing a field switches to Custom.
// Values flow: UI -> CreateInstanceViewModel -> InstanceConfig -> Room (v7)
// -> InstanceLauncher -> StubActivity extras -> PineHookManager / VirtualSimHook.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VirtualSimSection(viewModel: CreateInstanceViewModel) {
    val enableVirtualSim by viewModel.enableVirtualSim.collectAsState()
    val carrierPreset by viewModel.carrierPreset.collectAsState()
    val isCustom by viewModel.isCustomCarrier.collectAsState()
    val carrier by viewModel.virtualSimCarrier.collectAsState()
    val mcc by viewModel.virtualSimMcc.collectAsState()
    val mnc by viewModel.virtualSimMnc.collectAsState()
    val iso by viewModel.virtualSimIso.collectAsState()

    var dropdownExpanded by remember { mutableStateOf(false) }
    val dropdownLabel = if (isCustom) "Custom" else CreateInstanceViewModel.presetLabel(carrierPreset)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Virtual SIM", style = MaterialTheme.typography.titleSmall)

            ConfigToggleRow(
                title = "Enable Virtual SIM",
                subtitle = "Guest app sees SIM_STATE_READY (no real SIM)",
                checked = enableVirtualSim,
                onCheckedChange = { viewModel.updateEnableVirtualSim(it) }
            )

            if (enableVirtualSim) {
                // Carrier preset dropdown
                ExposedDropdownMenuBox(
                    expanded = dropdownExpanded,
                    onExpandedChange = { dropdownExpanded = !dropdownExpanded }
                ) {
                    OutlinedTextField(
                        value = dropdownLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Carrier") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                        singleLine = true
                    )
                    ExposedDropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        for (preset in CreateInstanceViewModel.CARRIER_PRESETS) {
                            DropdownMenuItem(
                                text = { Text(CreateInstanceViewModel.presetLabel(preset)) },
                                onClick = {
                                    viewModel.selectCarrierPreset(preset)
                                    dropdownExpanded = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Custom…") },
                            onClick = {
                                viewModel.selectCustomCarrier()
                                dropdownExpanded = false
                            }
                        )
                    }
                }

                // Custom Carrier / MCC / MNC — editable, preset fills them
                OutlinedTextField(
                    value = carrier,
                    onValueChange = { viewModel.updateVirtualSimCarrier(it) },
                    label = { Text("Carrier name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = mcc,
                        onValueChange = { viewModel.updateVirtualSimMcc(it) },
                        label = { Text("MCC (3 digits)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = mnc,
                        onValueChange = { viewModel.updateVirtualSimMnc(it) },
                        label = { Text("MNC (2-3 digits)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
                Text(
                    text = "Operator: ${mcc}${mnc} • $carrier (${iso.lowercase()})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Test values only — there is no modem. Never enter a real SIM / IMEI here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ── Merlin: Per-instance proxy section ────────────────────────────────────
// Type: Direct / SOCKS5 / HTTP + Host / Port / Username / Password.
// Direct = no proxy (fields hidden). Values flow the same way as Virtual SIM:
// UI -> ViewModel -> InstanceConfig -> Room (v7) -> launch -> ProxyManager.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProxySection(viewModel: CreateInstanceViewModel) {
    val proxyType by viewModel.proxyType.collectAsState()
    val proxyHost by viewModel.proxyHost.collectAsState()
    val proxyPort by viewModel.proxyPort.collectAsState()
    val proxyUser by viewModel.proxyUser.collectAsState()
    val proxyPass by viewModel.proxyPass.collectAsState()

    var dropdownExpanded by remember { mutableStateOf(false) }
    val typeLabel = when (proxyType) {
        "SOCKS5" -> "SOCKS5"
        "HTTP" -> "HTTP"
        else -> "Direct (no proxy)"
    }
    val proxyEnabled = proxyType != "NONE"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Proxy (per-instance)", style = MaterialTheme.typography.titleSmall)

            ExposedDropdownMenuBox(
                expanded = dropdownExpanded,
                onExpandedChange = { dropdownExpanded = !dropdownExpanded }
            ) {
                OutlinedTextField(
                    value = typeLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Proxy type") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(),
                    singleLine = true
                )
                ExposedDropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Direct (no proxy)") },
                        onClick = { viewModel.updateProxyType("NONE"); dropdownExpanded = false }
                    )
                    DropdownMenuItem(
                        text = { Text("SOCKS5") },
                        onClick = { viewModel.updateProxyType("SOCKS5"); dropdownExpanded = false }
                    )
                    DropdownMenuItem(
                        text = { Text("HTTP") },
                        onClick = { viewModel.updateProxyType("HTTP"); dropdownExpanded = false }
                    )
                }
            }

            if (proxyEnabled) {
                OutlinedTextField(
                    value = proxyHost,
                    onValueChange = { viewModel.updateProxyHost(it) },
                    label = { Text("Host") },
                    placeholder = { Text("e.g. 185.10.20.30") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                OutlinedTextField(
                    value = proxyPort,
                    onValueChange = { viewModel.updateProxyPort(it) },
                    label = { Text("Port") },
                    placeholder = { Text("e.g. 1080") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = proxyUser,
                    onValueChange = { viewModel.updateProxyUser(it) },
                    label = { Text("Username (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = proxyPass,
                    onValueChange = { viewModel.updateProxyPass(it) },
                    label = { Text("Password (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Text(
                    text = "Applies only inside this instance. Host traffic is untouched. Use a sticky/static proxy, not rotating.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ConfigToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
