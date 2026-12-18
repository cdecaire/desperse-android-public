package app.desperse

import android.content.Intent
import android.os.Bundle
import android.os.Trace
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.compose.rememberNavController
import com.google.firebase.analytics.FirebaseAnalytics
import dagger.hilt.android.AndroidEntryPoint
import app.desperse.core.preferences.AppPreferences
import app.desperse.core.preferences.ThemeMode
import app.desperse.core.preferences.ThemePreferences
import app.desperse.core.push.DesperseFirebaseMessagingService
import app.desperse.core.wallet.DeeplinkWalletManager
import app.desperse.core.wallet.MwaManager
import app.desperse.ui.navigation.AuthGateViewModel
import app.desperse.ui.navigation.DesperseNavGraph
import app.desperse.ui.theme.DesperseTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var themePreferences: ThemePreferences

    @Inject
    lateinit var deeplinkWalletManager: DeeplinkWalletManager

    @Inject
    lateinit var mwaManager: MwaManager

    @Inject
    lateinit var remoteConfigRepository: app.desperse.data.repository.RemoteConfigRepository

    /** Activity-scoped ViewModel - survives recomposition and prevents duplicate instances */
    private val authGateViewModel: AuthGateViewModel by viewModels()

    private val firebaseAnalytics by lazy { FirebaseAnalytics.getInstance(this) }

    /** Incremented on each new intent to re-trigger deep link handling */
    private var deepLinkTrigger = mutableIntStateOf(0)

    private val _walletCallbacks = MutableSharedFlow<android.net.Uri>(replay = 1, extraBufferCapacity = 1)

    /**
     * ActivityResultLauncher for MWA wallet intents. Registered before super.onCreate()
     * (before STARTED state) as required by the Activity Result API.
     * Uses startActivityForResult like the official MWA SDK for better lifecycle handling.
     */
    private val mwaLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        Log.d("MainActivity", "MWA activity result: resultCode=${result.resultCode}")
        // Result is informational only — MWA communication happens via WebSocket.
        // The launcher provides better window/lifecycle management than startActivity().
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Trace.beginSection("MainActivity.onCreate")

        // Set night mode BEFORE super.onCreate() so the Activity's configuration
        // and XML theme resources (windowBackground, etc.) resolve correctly
        // based on the user's app preference, not the device setting.
        val themeMode = AppPreferences.getThemeModeSync(this)
        delegate.localNightMode = when (themeMode) {
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        // Wire the ActivityResultLauncher to MwaManager for proper MWA intent launching
        mwaManager.setActivityResultLauncher(mwaLauncher)

        // Track notification open if launched from a notification tap
        trackNotificationOpenIfNeeded(intent)

        // Check if this activity was launched with a wallet callback intent
        // (happens when activity is recreated instead of receiving onNewIntent)
        intent?.data?.let { uri ->
            if (uri.scheme == "desperse" && uri.host == "wallet-callback") {
                Log.d("MainActivity", "Wallet callback in onCreate: $uri")
                _walletCallbacks.tryEmit(uri)
                deeplinkWalletManager.onWalletCallback(uri)
            }
        }

        Trace.endSection() // MainActivity.onCreate (pre-setContent)

        Trace.beginSection("MainActivity.setContent")
        setContent {
            // Use sync-read value as initial state to avoid flash before DataStore emits
            val initialThemeMode = remember { AppPreferences.getThemeModeSync(this@MainActivity) }
            val themeMode by themePreferences.themeMode.collectAsState(initial = initialThemeMode)
            val systemDark = isSystemInDarkTheme()

            val isDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            val platformConfig by remoteConfigRepository.config.collectAsState()

            DesperseTheme(darkTheme = isDarkTheme) {
              app.desperse.ui.components.ProvidePlatformConfig(platformConfig) {
                val navController = rememberNavController()

                // Handle deep links — re-triggers on new intents and when auth/bootstrap finish.
                // The nav graph is only set once NavHost composes (behind auth + bootstrap gates),
                // so we also key on those states to retry after the graph becomes available.
                val trigger by deepLinkTrigger
                val authState by authGateViewModel.authState.collectAsState()
                val bootstrapState by authGateViewModel.bootstrapState.collectAsState()
                LaunchedEffect(trigger, authState, bootstrapState) {
                    handleDeepLink(intent, navController)
                }

                DesperseNavGraph(
                    navController = navController,
                    walletCallbacks = _walletCallbacks.asSharedFlow(),
                    authGateViewModel = authGateViewModel
                )
              }
            }
        }
        Trace.endSection() // MainActivity.setContent
    }

    override fun onResume() {
        super.onResume()
        // Feature flags + platform-closing notice; failures are ignored (defaults = all enabled)
        remoteConfigRepository.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        // Track notification open if activity resumed from a notification tap
        trackNotificationOpenIfNeeded(intent)

        // Check if this is a wallet deeplink callback
        val uri = intent.data
        if (uri != null && uri.scheme == "desperse" && uri.host == "wallet-callback") {
            Log.d("MainActivity", "Wallet callback received: $uri")
            _walletCallbacks.tryEmit(uri)
            deeplinkWalletManager.onWalletCallback(uri)
            return // Don't trigger normal deep link handling
        }

        deepLinkTrigger.intValue++
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clear the launcher reference so MwaManager doesn't hold a stale launcher
        mwaManager.setActivityResultLauncher(null)
    }

    /**
     * Log notification_open event when the activity is opened from a notification tap.
     * Covers both our custom-built notifications (from_notification extra) and
     * FCM SDK auto-displayed campaign notifications (google.c.a.* extras).
     */
    private fun trackNotificationOpenIfNeeded(intent: Intent?) {
        if (intent == null) return
        val extras = intent.extras ?: return

        val fromCustomNotification = extras.getBoolean(
            DesperseFirebaseMessagingService.EXTRA_FROM_NOTIFICATION, false
        )
        val fromCampaign = extras.keySet().any { it.startsWith("google.c.a.") }

        if (fromCustomNotification || fromCampaign) {
            Log.d("MainActivity", "Opened from notification, logging analytics event")
            val params = Bundle().apply {
                // Include campaign ID if present (for Firebase campaign attribution)
                extras.getString("google.c.a.c_id")?.let {
                    putString(FirebaseAnalytics.Param.CAMPAIGN, it)
                }
                extras.getString("google.c.a.c_l")?.let {
                    putString("message_label", it)
                }
            }
            firebaseAnalytics.logEvent("notification_open", params)
        }
    }

    private fun handleDeepLink(intent: Intent?, navController: androidx.navigation.NavController) {
        val uri = intent?.data ?: return

        // Skip wallet callbacks - they're handled separately
        if (uri.scheme == "desperse" && uri.host == "wallet-callback") return

        // Don't navigate if the NavHost hasn't composed yet (auth gate may return early)
        try {
            navController.graph
        } catch (_: IllegalStateException) {
            Log.d("MainActivity", "Deep link deferred — nav graph not yet set: $uri")
            return
        }

        when {
            // Post: desperse.com/post/{postId} or desperse.com/p/{postId} (legacy)
            uri.pathSegments.getOrNull(0) == "post" || uri.pathSegments.getOrNull(0) == "p" -> {
                val postId = uri.pathSegments.getOrNull(1)
                if (postId != null) {
                    navController.navigate("post/$postId")
                    // Clear intent data so we don't re-navigate on auth/bootstrap state changes
                    intent.data = null
                }
            }
            // Profile: desperse.com/{slug}
            uri.pathSegments.size == 1 -> {
                val slug = uri.pathSegments[0]
                navController.navigate("profile/$slug")
                intent.data = null
            }
        }
    }
}
