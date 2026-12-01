package com.disastermesh.app.data.local

enum class UserRole(val displayName: String, val apiValue: String) {
    EMERGENCY_USER("Emergency User", "EMERGENCY_USER"),
    AREA_ADMIN("Area Admin", "AREA_ADMIN"),
    MAIN_ADMIN("Main Admin", "MAIN_ADMIN");

    companion object {
        fun fromApi(value: String?): UserRole {
            return entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: EMERGENCY_USER
        }
    }
}

enum class DeliveryStatus(val label: String) {
    QUEUED("Queued Offline"),
    MESH_FORWARDED("Relayed via BLE Mesh"),
    SENT_ONLINE("Sending Online"),
    DELIVERED("Delivered to Server"),
    ACKNOWLEDGED("Acknowledged"),
    EXPIRED("Expired");

    companion object {
        fun fromApi(value: String?): DeliveryStatus {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: QUEUED
        }
    }
}

enum class AcknowledgementStatus(val label: String) {
    PENDING("Pending"),
    ACKNOWLEDGED("Acknowledged"),
    RESOLVED("Resolved");

    companion object {
        fun fromApi(value: String?): AcknowledgementStatus {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: PENDING
        }
    }
}

enum class BluetoothConnectionState(val label: String) {
    CONNECTED("Connected"),
    DISCOVERING("Discovering"),
    NOT_CONNECTED("Not connected")
}

enum class LocationAvailability(val label: String) {
    AVAILABLE("Available"),
    UNAVAILABLE("Unavailable")
}

enum class ServerAvailability(val label: String) {
    ONLINE("Online"),
    OFFLINE("Offline")
}

enum class RelayServiceState(val label: String) {
    ACTIVE("Active"),
    INACTIVE("Inactive")
}

enum class InternetAvailability(val label: String) {
    CONNECTED("Connected"),
    DISCONNECTED("Disconnected")
}
