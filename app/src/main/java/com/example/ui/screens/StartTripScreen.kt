package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.location.StopDetectionResult
import com.example.location.StopDetector
import com.example.model.Bus
import com.example.ui.components.DriverAccountMenu
import com.example.ui.components.DriverButton
import com.example.ui.components.DriverButtonVariant
import com.example.ui.components.LogoutBlockedDuringTripDialog
import com.example.ui.theme.KarnatakaGoldSecondary
import com.example.ui.theme.KarnatakaRedPrimary
import com.example.ui.theme.TransitGreenTertiary

@Composable
fun StartTripScreen(
    bus: Bus,
    isTripActive: Boolean,
    isSharingLocation: Boolean,
    stopDetection: StopDetectionResult?,
    autoStopRemainingSeconds: Long?,
    networkError: String?,
    showEndTripConfirmation: Boolean,
    showTripCompletedDialog: Boolean,
    showLogoutWhileTripActiveDialog: Boolean,
    onRequestEndTrip: () -> Unit,
    onDismissEndTripDialog: () -> Unit,
    onConfirmEndTrip: () -> Unit,
    onDismissTripCompleted: () -> Unit,
    onRequestLogout: () -> Unit,
    onDismissLogoutBlockedDialog: () -> Unit
) {
    BackHandler(enabled = isTripActive) {
        onRequestEndTrip()
    }

    if (showEndTripConfirmation) {
        AlertDialog(
            onDismissRequest = onDismissEndTripDialog,
            title = {
                Text(
                    text = "End trip?",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = "This will stop sharing your live location.",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                DriverButton(
                    text = "Yes, End trip",
                    icon = Icons.Default.Stop,
                    onClick = onConfirmEndTrip,
                    variant = DriverButtonVariant.PRIMARY_RED,
                    testTag = "confirm_end_trip_button"
                )
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissEndTripDialog,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Keep driving", fontSize = 16.sp)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showTripCompletedDialog) {
        AlertDialog(
            onDismissRequest = onDismissTripCompleted,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = TransitGreenTertiary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Trip complete",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            },
            text = {
                Text(
                    text = "Location sharing is stopped for Bus ${bus.busNumber}.",
                    fontSize = 16.sp
                )
            },
            confirmButton = {
                DriverButton(
                    text = "Back to buses",
                    icon = Icons.Default.DirectionsBus,
                    onClick = onDismissTripCompleted,
                    variant = DriverButtonVariant.PRIMARY_RED,
                    testTag = "return_to_buses_button"
                )
            },
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showLogoutWhileTripActiveDialog) {
        LogoutBlockedDuringTripDialog(onDismiss = onDismissLogoutBlockedDialog)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. Bus Number + Small Menu ("Log out")
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsBus,
                        contentDescription = "Bus",
                        tint = KarnatakaRedPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = bus.busNumber,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("active_bus_number")
                    )
                }

                DriverAccountMenu(
                    onLogoutClick = onRequestLogout,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 2. "Sharing location" Indicator
            if (isSharingLocation || isTripActive) {
                SharingLocationBadge()
            }

            // Visible error banner if location write or internet fails
            if (networkError != null && isTripActive) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("location_write_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (networkError.contains("internet", ignoreCase = true)) {
                                Icons.Default.WifiOff
                            } else {
                                Icons.Default.LocationOff
                            },
                            contentDescription = "Location write error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = networkError,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 20.sp
                        )
                    }
                }
            }
        }

        // 3. Current Stop Name ("At: Stop 2", "Next: Stop 3", or "Trip complete")
        CurrentStopCard(
            stopDetection = stopDetection,
            autoStopRemainingSeconds = autoStopRemainingSeconds
        )

        // 4. Big "End trip" Button
        DriverButton(
            text = "End trip",
            icon = Icons.Default.Stop,
            onClick = onRequestEndTrip,
            variant = DriverButtonVariant.PRIMARY_RED,
            testTag = "end_trip_button"
        )
    }
}

@Composable
private fun SharingLocationBadge() {
    val infiniteTransition = rememberInfiniteTransition(label = "SharingPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseScale"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sharing_location_indicator"),
        shape = RoundedCornerShape(18.dp),
        color = TransitGreenTertiary.copy(alpha = 0.14f),
        border = BorderStroke(2.dp, TransitGreenTertiary)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(TransitGreenTertiary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.GpsFixed,
                    contentDescription = "Sharing location",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = "Sharing location",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TransitGreenTertiary
            )
        }
    }
}

@Composable
private fun CurrentStopCard(
    stopDetection: StopDetectionResult?,
    autoStopRemainingSeconds: Long?
) {
    val isComplete = stopDetection?.isTripComplete == true
    val isAtStop = stopDetection?.status == StopDetector.STATUS_AT_STOP

    val stopText = when {
        stopDetection == null -> "Finding your stop..."
        isComplete -> "Trip complete"
        isAtStop -> "At: ${stopDetection.currentStopName}"
        stopDetection.nextStopName.isNotBlank() -> "Next: ${stopDetection.nextStopName}"
        else -> "At: ${stopDetection.currentStopName}"
    }

    val accentColor = when {
        isComplete -> TransitGreenTertiary
        isAtStop -> TransitGreenTertiary
        stopDetection != null -> KarnatakaGoldSecondary
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("current_stop_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, accentColor.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (isComplete) Icons.Default.CheckCircle else Icons.Default.LocationOn,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stopText,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                lineHeight = 34.sp,
                modifier = Modifier.testTag("current_stop_text")
            )

            if (isComplete && autoStopRemainingSeconds != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Stopping automatically in ${formatCountdown(autoStopRemainingSeconds)}",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TransitGreenTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("auto_stop_countdown_text")
                )
            }
        }
    }
}

private fun formatCountdown(totalSeconds: Long): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0L)
    val minutes = safeSeconds / 60L
    val seconds = safeSeconds % 60L
    return String.format("%02d:%02d", minutes, seconds)
}
