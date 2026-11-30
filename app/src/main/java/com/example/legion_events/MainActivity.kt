/*
 * MainActivity.kt
 *
 * Purpose: Starts the app, applies the theme, and hosts the Compose navigation.
 * Role: Android entry point; creates the controllers AppNavigation needs, shows new Inbox items as phone
 *   notifications while the app runs, and handles notification taps.
 * Outstanding issues: None.
 */
package com.example.legion_events

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.legion_events.controller.AppNavigation
import com.example.legion_events.controller.InboxAlertWatcher
import com.example.legion_events.controller.OnboardingController
import com.example.legion_events.controller.OnboardingState
import com.example.legion_events.controller.ThemeController
import com.example.legion_events.controller.LocalLotteryDrawController
import com.example.legion_events.data.FirebaseLocalLotteryDrawRepository
import com.example.legion_events.data.FirebaseNotificationRepository
import com.example.legion_events.data.FirebaseOwnerNoticeRepository
import com.example.legion_events.data.FirebaseRepository
import com.example.legion_events.data.LOTTERY_INBOX_RECIPIENT
import com.example.legion_events.data.PreferencesAlertCursor
import com.example.legion_events.data.observeNotificationsEnabled
import com.example.legion_events.data.showInboxAlert
import com.example.legion_events.data.ThemePreferences
import com.example.legion_events.data.WelcomePreferences
import com.example.legion_events.data.registerLotteryPushToken
import com.example.legion_events.ui.theme.DarkForest
import com.example.legion_events.ui.theme.LegioneventsTheme
import com.example.legion_events.ui.theme.LightBackground
import com.example.legion_events.view.ThemeToggle
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Starts the app and hosts its Compose screens. */
class MainActivity : ComponentActivity() {
    private var inboxRecipient by mutableStateOf<String?>(null)
    private var showPushPermission by mutableStateOf(false)
    /**
     * Gets the retained controllers and displays navigation inside the selected app theme.
     * @param savedInstanceState Saved Android state when recreating this activity, or null on a new launch.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inboxRecipient = intent.getStringExtra(LOTTERY_INBOX_RECIPIENT)
        val controller = ViewModelProvider(
            this,
            OnboardingController.Factory(FirebaseRepository.instance),
        )[OnboardingController::class.java]
        val theme = ViewModelProvider(this, viewModelFactory {
            initializer { ThemeController(ThemePreferences(getSharedPreferences("appearance", MODE_PRIVATE))) }
        })[ThemeController::class.java]
        val welcome = WelcomePreferences(getSharedPreferences("onboarding", MODE_PRIVATE))
        val localDraws = ViewModelProvider(this, viewModelFactory {
            initializer { LocalLotteryDrawController(FirebaseLocalLotteryDrawRepository.instance) }
        })[LocalLotteryDrawController::class.java]
        val localBookings = ViewModelProvider(this, viewModelFactory {
            initializer { com.example.legion_events.controller.LocalBookingController(
                com.example.legion_events.data.FirebaseLocalBookingRepository.instance) }
        })[com.example.legion_events.controller.LocalBookingController::class.java]
        // Shows new Inbox items as phone notifications while the app is open or in the background.
        val inboxAlerts = InboxAlertWatcher(
            results = FirebaseNotificationRepository.instance::observe,
            notices = FirebaseOwnerNoticeRepository.instance::observeReceived,
            enabled = { observeNotificationsEnabled(FirebaseFirestore.getInstance(), it) },
            cursor = PreferencesAlertCursor(getSharedPreferences("inbox_alerts", MODE_PRIVATE)),
            post = { userId, alert -> showInboxAlert(applicationContext, userId, alert) },
        )
        enableEdgeToEdge()
        setContent {
            val pushPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                refreshPushPermission()
            }
            val account by controller.state.collectAsStateWithLifecycle()
            val profile = (account as? OnboardingState.Ready)?.profile
            LifecycleStartEffect(profile?.uid) {
                if (LocalLotteryDrawController.ENABLED && profile != null) localDraws.start(profile.uid)
                if (profile != null) localBookings.start(profile.uid)
                onStopOrDispose { localDraws.stop(); localBookings.stop() }
            }
            val bookingError by localBookings.error.collectAsStateWithLifecycle()
            val bookingRevision by localBookings.revision.collectAsStateWithLifecycle()
            val drawError by localDraws.error.collectAsStateWithLifecycle()
            val completedDraws by localDraws.completedDraws.collectAsStateWithLifecycle()
            val snackbar = remember { SnackbarHostState() }
            LaunchedEffect(drawError, bookingError) {
                val error = drawError ?: bookingError ?: return@LaunchedEffect
                when (snackbar.showSnackbar(error, "Retry", withDismissAction = true, duration = SnackbarDuration.Indefinite)) {
                    SnackbarResult.ActionPerformed -> if (drawError != null) localDraws.retry() else localBookings.retry()
                    SnackbarResult.Dismissed -> if (drawError != null) localDraws.dismiss() else localBookings.dismiss()
                }
            }
            LaunchedEffect(profile?.uid) {
                if (profile != null) inboxAlerts.watch(profile.uid)
            }
            LaunchedEffect(profile?.uid) {
                if (profile == null) return@LaunchedEffect
                try {
                    val token = FirebaseMessaging.getInstance().token.await()
                    if (token != profile.fcmToken) registerLotteryPushToken(profile.uid, token).await()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Log.w("LotteryPush", "Could not save the push registration.")
                }
            }
            val darkTheme by theme.darkTheme.collectAsStateWithLifecycle()
            val accessibility by theme.accessibility.collectAsStateWithLifecycle()
            // Keep system bar icons readable even when the app choice differs from the device mode.
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LightBackground.toArgb(), DarkForest.toArgb()) { darkTheme },
                )
            }
            LegioneventsTheme(darkTheme = darkTheme, accessibility = accessibility) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = { ThemeToggle(darkTheme, theme::setDarkTheme) },
                    snackbarHost = { SnackbarHost(snackbar) },
                ) { innerPadding ->
                    Box(Modifier.padding(innerPadding)) {
                        AppNavigation(
                            controller,
                            welcome = welcome,
                            localDrawRevision = completedDraws,
                            localBookingRevision = bookingRevision,
                            inboxRecipient = inboxRecipient,
                            onInboxRequestConsumed = {
                                inboxRecipient = null
                                intent.removeExtra(LOTTERY_INBOX_RECIPIENT)
                            },
                            onEnablePush = if (showPushPermission) {
                                { pushPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            } else null,
                            darkTheme = darkTheme,
                            accessibility = accessibility,
                            onSaveAccessibility = theme::setAccessibility,
                        )
                    }
                }
            }
        }
    }

    /** Receives a push tap when the activity already exists. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        inboxRecipient = intent.getStringExtra(LOTTERY_INBOX_RECIPIENT)
    }

    /** Refreshes the permission affordance after returning from system settings. */
    override fun onResume() {
        super.onResume()
        refreshPushPermission()
    }

    /** Offers the runtime permission on Android versions that require it. */
    private fun refreshPushPermission() {
        showPushPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    }
}
