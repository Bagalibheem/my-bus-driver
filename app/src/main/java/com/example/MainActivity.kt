package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.ChooseBusScreen
import com.example.ui.screens.ChooseTripScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.StartTripScreen
import com.example.ui.screens.TripPlanScreen
import com.example.ui.theme.KarnatakaGoldSecondary
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.DriverAppScreen
import com.example.ui.viewmodel.DriverAppViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: DriverAppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                DriverAppRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun DriverAppRoot(
    viewModel: DriverAppViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.restoreSession(context)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.systemBars,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isRestoringSession) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = com.example.ui.theme.KarnatakaRedPrimary)
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Loading...",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                when (uiState.currentScreen) {
                    DriverAppScreen.LOGIN -> {
                        LoginScreen(
                            driverIdInput = uiState.driverIdInput,
                            passwordInput = uiState.passwordInput,
                            errorMessage = uiState.loginErrorMessage,
                            isLoggingIn = uiState.isLoggingIn,
                            onDriverIdChange = viewModel::onDriverIdChange,
                            onPasswordChange = viewModel::onPasswordChange,
                            onLoginClick = { viewModel.attemptLogin(context) }
                        )
                    }

                    DriverAppScreen.CHOOSE_BUS -> {
                        val driver = uiState.loggedInDriver
                        if (driver != null) {
                            ChooseBusScreen(
                                driver = driver,
                                buses = uiState.activeBuses,
                                lastUsedBusId = uiState.lastUsedBusId,
                                isLoading = uiState.isLoadingBuses,
                                errorMessage = uiState.busesErrorMessage,
                                searchQuery = uiState.busSearchQuery,
                                onSearchChange = viewModel::onBusSearchChange,
                                onBusSelected = viewModel::selectBus,
                                onRefresh = viewModel::loadBusesFromFirestore,
                                onLogout = { viewModel.onRequestLogout(context) }
                            )
                        }
                    }

                    DriverAppScreen.CHOOSE_TRIP -> {
                        val bus = uiState.selectedBus
                        if (bus != null) {
                            ChooseTripScreen(
                                bus = bus,
                                tripOptions = uiState.tripOptions,
                                onTripSelected = viewModel::selectTripOption,
                                onBackToBusSelection = { viewModel.navigateBackTo(DriverAppScreen.CHOOSE_BUS) },
                                onLogout = { viewModel.onRequestLogout(context) }
                            )
                        }
                    }

                    DriverAppScreen.TRIP_PLAN -> {
                        val bus = uiState.selectedBus
                        if (bus != null) {
                            TripPlanScreen(
                                bus = bus,
                                route = uiState.selectedRoute,
                                departureTime = uiState.selectedTrip?.scheduledStartTime.orEmpty(),
                                isLoading = uiState.isLoadingTripPlan,
                                isCheckingStartLocation = uiState.isCheckingStartLocation,
                                routeErrorMessage = uiState.routeErrorMessage,
                                startLocationErrorMessage = uiState.startLocationErrorMessage,
                                showPermissionExplanationDialog = uiState.showPermissionExplanationDialog,
                                onRequestStartTrip = { viewModel.onRequestStartTripClicked(context) },
                                onDismissPermissionExplanation = viewModel::onDismissPermissionExplanation,
                                onPermissionResult = { granted -> viewModel.onLocationPermissionGranted(context, granted) },
                                onRetryLoadRoute = viewModel::retryLoadRoute,
                                onBack = viewModel::onBackFromTripPlan,
                                onLogout = { viewModel.onRequestLogout(context) }
                            )
                        }
                    }

                    DriverAppScreen.START_TRIP -> {
                        val bus = uiState.selectedBus
                        if (bus != null) {
                            StartTripScreen(
                                bus = bus,
                                isTripActive = uiState.isTripActive,
                                isSharingLocation = uiState.isSharingLocation,
                                stopDetection = uiState.stopDetection,
                                autoStopRemainingSeconds = uiState.autoStopRemainingSeconds,
                                networkError = uiState.locationNetworkError,
                                showEndTripConfirmation = uiState.showEndTripConfirmation,
                                showTripCompletedDialog = uiState.showTripCompletedDialog,
                                showLogoutWhileTripActiveDialog = uiState.showLogoutWhileTripActiveDialog,
                                onRequestEndTrip = viewModel::onRequestEndTrip,
                                onDismissEndTripDialog = viewModel::onDismissEndTripDialog,
                                onConfirmEndTrip = { viewModel.confirmEndTrip(context) },
                                onDismissTripCompleted = viewModel::dismissTripCompletedDialog,
                                onRequestLogout = { viewModel.onRequestLogout(context) },
                                onDismissLogoutBlockedDialog = viewModel::onDismissLogoutBlockedDialog
                            )
                        }
                    }
                }
            }

            // Top Status / Notification Pill
            AnimatedVisibility(
                visible = uiState.statusBannerMessage != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                uiState.statusBannerMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xFF1E293B),
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .testTag("status_banner")
                            .clickable { viewModel.clearBanner() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = KarnatakaGoldSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = msg,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = Color.LightGray,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
