package com.disastermesh.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.disastermesh.app.data.local.AcknowledgementStatus
import com.disastermesh.app.data.local.BluetoothConnectionState
import com.disastermesh.app.data.local.DeliveryStatus
import com.disastermesh.app.data.local.InternetAvailability
import com.disastermesh.app.data.local.LocationAvailability
import com.disastermesh.app.data.local.RelayServiceState
import com.disastermesh.app.data.local.ServerAvailability
import com.disastermesh.app.data.local.SosAlertEntity
import com.disastermesh.app.data.local.UserRole
import com.disastermesh.app.ui.theme.AmberWarn
import com.disastermesh.app.ui.theme.EmergencyRed
import com.disastermesh.app.ui.theme.EmeraldOk
import com.disastermesh.app.ui.theme.SkyInfo
import com.disastermesh.app.ui.theme.SlateBg
import com.disastermesh.app.ui.theme.SlateCard
import com.disastermesh.app.ui.theme.SlateSurface
import com.disastermesh.app.util.SosValidator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: MainUiState,
    alerts: List<SosAlertEntity>,
    onRequestLocationWithPermissions: () -> Unit,
    onRequestBleRelayToggle: (Boolean) -> Unit,
    onMessageChange: (String) -> Unit,
    onSendSos: () -> Unit,
    onManualSync: () -> Unit,
    onAdminLogin: (String, String, (Boolean, String?) -> Unit) -> Unit,
    onSwitchToEmergencyUser: () -> Unit,
    onAcknowledgeAlert: (String) -> Unit,
    onUpdateConfig: (String, String) -> Unit
) {
    var showRoleDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = SlateBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SlateSurface),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(EmergencyRed.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = EmergencyRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "DisasterMesh",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                            Text(
                                text = "Node: ${state.deviceId}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onManualSync) {
                        Icon(Icons.Default.Refresh, contentDescription = "Sync now")
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Server Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            if (state.statusBanner != null) {
                item {
                    val bannerColor = if (state.isErrorBanner) EmergencyRed else EmeraldOk
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = bannerColor.copy(alpha = 0.14f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, bannerColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = state.statusBanner,
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Dynamic Connectivity & Mesh Status Panel
            item {
                NetworkStatusCard(state = state)
            }

            // User Role & Relay Service Control
            item {
                RoleAndRelayCard(
                    state = state,
                    onOpenRoleDialog = { showRoleDialog = true },
                    onToggleRelay = onRequestBleRelayToggle
                )
            }

            // Emergency Assistance SOS Section
            item {
                EmergencyAssistanceCard(
                    state = state,
                    onGetGps = onRequestLocationWithPermissions,
                    onMessageChange = onMessageChange,
                    onSendSos = onSendSos
                )
            }

            // Recent SOS History Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.currentRole == UserRole.EMERGENCY_USER) {
                            "My SOS History (${alerts.size})"
                        } else {
                            "Area / Command SOS Feed (${alerts.size})"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Queue: ${state.storedPacketCount} stored",
                        fontSize = 12.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            if (alerts.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SlateSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No SOS alerts recorded yet. Offline alerts will remain stored here until synced and acknowledged.",
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(alerts, key = { it.alertId }) { alert ->
                    SosHistoryItem(
                        alert = alert,
                        canAcknowledge = state.currentRole != UserRole.EMERGENCY_USER &&
                            alert.acknowledgementStatus == AcknowledgementStatus.PENDING,
                        onAcknowledge = { onAcknowledgeAlert(alert.alertId) }
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showRoleDialog) {
        RoleSwitchDialog(
            currentRole = state.currentRole,
            userName = state.userName,
            onDismiss = { showRoleDialog = false },
            onLogin = onAdminLogin,
            onSwitchEmergency = {
                onSwitchToEmergencyUser()
                showRoleDialog = false
            }
        )
    }

    if (showSettingsDialog) {
        ServerConfigDialog(
            currentUrl = state.apiBaseUrl,
            currentAreaCode = state.areaCode ?: "",
            onDismiss = { showSettingsDialog = false },
            onSave = { url, area ->
                onUpdateConfig(url, area)
                showSettingsDialog = false
            }
        )
    }
}

@Composable
private fun NetworkStatusCard(state: MainUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SYSTEM & MESH TELEMETRY",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF94A3B8),
                letterSpacing = 1.sp
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.Bluetooth,
                    label = "Bluetooth",
                    value = if (state.blePeerCount > 0) {
                        "${state.bluetoothState.label} (${state.blePeerCount})"
                    } else {
                        state.bluetoothState.label
                    },
                    dotColor = when (state.bluetoothState) {
                        BluetoothConnectionState.CONNECTED -> EmeraldOk
                        BluetoothConnectionState.DISCOVERING -> AmberWarn
                        BluetoothConnectionState.NOT_CONNECTED -> EmergencyRed
                    }
                )
                StatusPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.GpsFixed,
                    label = "GPS",
                    value = state.gpsState.label,
                    dotColor = if (state.gpsState == LocationAvailability.AVAILABLE) EmeraldOk else EmergencyRed
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.CloudDone,
                    label = "Main Admin Server",
                    value = state.serverState.label,
                    dotColor = if (state.serverState == ServerAvailability.ONLINE) EmeraldOk else EmergencyRed
                )
                StatusPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Default.Wifi,
                    label = "Internet",
                    value = state.internetState.label,
                    dotColor = if (state.internetState == InternetAvailability.CONNECTED) EmeraldOk else AmberWarn
                )
            }

            StatusPill(
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Default.Shield,
                label = "Relay Service",
                value = state.relayServiceState.label,
                dotColor = if (state.relayServiceState == RelayServiceState.ACTIVE) EmeraldOk else Color(0xFF64748B)
            )
        }
    }
}

@Composable
private fun StatusPill(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    dotColor: Color
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SlateCard)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = SkyInfo, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, fontSize = 10.sp, color = Color(0xFF94A3B8))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = value,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun RoleAndRelayCard(
    state: MainUiState,
    onOpenRoleDialog: () -> Unit,
    onToggleRelay: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CURRENT USER ROLE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF94A3B8)
                    )
                    Text(
                        text = buildString {
                            append(state.currentRole.displayName)
                            if (!state.areaCode.isNullOrBlank()) append(" • ${state.areaCode}")
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SkyInfo
                    )
                    if (!state.userName.isNullOrBlank()) {
                        Text(text = state.userName, fontSize = 12.sp, color = Color(0xFFCBD5E1))
                    }
                }
                OutlinedButton(onClick = onOpenRoleDialog) {
                    Text("Switch / Auth", fontSize = 12.sp)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SlateCard)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BLE Mesh Multi-Hop Relay",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    Text(
                        text = "Scans, advertises & forwards encrypted SOS alerts. Note: Android OS stops relays if app is force-stopped.",
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = state.relayServiceState == RelayServiceState.ACTIVE,
                    onCheckedChange = onToggleRelay
                )
            }
        }
    }
}

@Composable
private fun EmergencyAssistanceCard(
    state: MainUiState,
    onGetGps: () -> Unit,
    onMessageChange: (String) -> Unit,
    onSendSos: () -> Unit
) {
    val overLimit = state.wordCount > SosValidator.MAX_WORDS
    val canSend = !state.isSubmittingSos &&
        state.messageInput.trim().isNotEmpty() &&
        !overLimit

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, EmergencyRed.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Emergency Assistance",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "AES-256-GCM Encrypted",
                    tint = EmeraldOk,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("AES-GCM", fontSize = 11.sp, color = EmeraldOk, fontWeight = FontWeight.SemiBold)
            }

            // GPS Capture Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val coords = state.capturedGps
                    if (coords != null) {
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.5f, %.5f",
                                coords.latitude,
                                coords.longitude
                            ),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldOk
                        )
                    } else {
                        Text(
                            text = "No coordinates captured",
                            fontSize = 13.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    if (state.gpsFeedback != null) {
                        Text(
                            text = state.gpsFeedback,
                            fontSize = 11.sp,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onGetGps,
                    enabled = !state.isFetchingGps
                ) {
                    Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isFetchingGps) "Locating..." else "Get GPS Location", fontSize = 12.sp)
                }
            }

            // Message Input
            OutlinedTextField(
                value = state.messageInput,
                onValueChange = onMessageChange,
                label = { Text("Emergency Message (max 20 words)") },
                placeholder = { Text("Emergency! I need immediate medical assistance.") },
                isError = overLimit,
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (overLimit) "Exceeds 20-word limit" else "Encrypted end-to-end for Admin",
                    fontSize = 11.sp,
                    color = if (overLimit) EmergencyRed else Color(0xFF94A3B8)
                )
                Text(
                    text = "${state.wordCount} / ${SosValidator.MAX_WORDS} words",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (overLimit) EmergencyRed else Color(0xFFCBD5E1)
                )
            }

            Button(
                onClick = onSendSos,
                enabled = canSend,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmergencyRed,
                    disabledContainerColor = EmergencyRed.copy(alpha = 0.35f)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = if (state.isSubmittingSos) "ENCRYPTING & DISPATCHING..." else "SEND SOS",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun SosHistoryItem(
    alert: SosAlertEntity,
    canAcknowledge: Boolean,
    onAcknowledge: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault()) }
    val statusColor = when (alert.acknowledgementStatus) {
        AcknowledgementStatus.ACKNOWLEDGED, AcknowledgementStatus.RESOLVED -> EmeraldOk
        AcknowledgementStatus.PENDING -> when (alert.deliveryStatus) {
            DeliveryStatus.DELIVERED -> SkyInfo
            DeliveryStatus.EXPIRED -> Color(0xFF64748B)
            else -> AmberWarn
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SlateSurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${alert.deliveryStatus.label} • ${alert.acknowledgementStatus.label}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
                Text(
                    text = if (alert.hopCount == 0) "Direct" else "${alert.hopCount} hops",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFCBD5E1)
                )
            }

            Text(
                text = alert.messagePreview,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (alert.latitude != 0.0 || alert.longitude != 0.0) {
                        String.format(Locale.US, "GPS: %.4f, %.4f", alert.latitude, alert.longitude)
                    } else {
                        "GPS: Encrypted in payload"
                    },
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFF94A3B8)
                )
                Text(
                    text = formatter.format(Date(alert.createdTimestamp)),
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }

            if (!alert.acknowledgementNotes.isNullOrBlank()) {
                Text(
                    text = "Admin Note: ${alert.acknowledgementNotes}",
                    fontSize = 12.sp,
                    color = EmeraldOk
                )
            }

            if (canAcknowledge) {
                Button(
                    onClick = onAcknowledge,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Acknowledge SOS", fontSize = 12.sp, color = Color(0xFF064E3B), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun RoleSwitchDialog(
    currentRole: UserRole,
    userName: String?,
    onDismiss: () -> Unit,
    onLogin: (String, String, (Boolean, String?) -> Unit) -> Unit,
    onSwitchEmergency: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Role & Admin Authentication") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Active Role: ${currentRole.displayName}" +
                        (userName?.let { " ($it)" } ?: ""),
                    fontSize = 13.sp
                )
                if (currentRole != UserRole.EMERGENCY_USER) {
                    OutlinedButton(onClick = onSwitchEmergency, modifier = Modifier.fillMaxWidth()) {
                        Text("Switch Back to Emergency User")
                    }
                }
                Text(
                    text = "Sign in as Area Admin or Main Admin to decrypt local area BLE alerts and acknowledge SOS records:",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Admin Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(text = error!!, color = EmergencyRed, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                onClick = {
                    loading = true
                    error = null
                    onLogin(email, password) { ok, errMsg ->
                        loading = false
                        if (ok) {
                            onDismiss()
                        } else {
                            error = errMsg
                        }
                    }
                }
            ) {
                Text(if (loading) "Signing in..." else "Sign In")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ServerConfigDialog(
    currentUrl: String,
    currentAreaCode: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var apiUrl by remember { mutableStateOf(currentUrl) }
    var areaCode by remember { mutableStateOf(currentAreaCode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DisasterMesh Endpoint Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Configure the HTTPS DisasterMesh backend API URL and optional Sector/Area Code.",
                    fontSize = 12.sp,
                    color = Color(0xFF94A3B8)
                )
                OutlinedTextField(
                    value = apiUrl,
                    onValueChange = { apiUrl = it },
                    label = { Text("API Base URL (HTTPS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = areaCode,
                    onValueChange = { areaCode = it },
                    label = { Text("Area / Sector Code (optional)") },
                    placeholder = { Text("SECTOR-NORTH") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(apiUrl, areaCode) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
