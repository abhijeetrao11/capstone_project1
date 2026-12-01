package com.disastermesh.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val EmergencyRed = Color(0xFFE11D48)
val SlateBg = Color(0xFF090D16)
val SlateSurface = Color(0xFF111827)
val SlateCard = Color(0xFF1E293B)
val EmeraldOk = Color(0xFF10B981)
val AmberWarn = Color(0xFFF59E0B)
val SkyInfo = Color(0xFF38BDF8)

private val DisasterDarkScheme = darkColorScheme(
    primary = EmergencyRed,
    onPrimary = Color.White,
    secondary = SkyInfo,
    onSecondary = Color(0xFF082F49),
    background = SlateBg,
    onBackground = Color(0xFFF8FAFC),
    surface = SlateSurface,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = SlateCard,
    onSurfaceVariant = Color(0xFFCBD5E1),
    error = Color(0xFFF43F5E)
)

@Composable
fun DisasterMeshTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DisasterDarkScheme,
        content = content
    )
}
