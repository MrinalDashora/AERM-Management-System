package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AermFirebaseMessagingService
import com.example.core.AermNotificationManager
import com.example.core.MandatoryUpdateInfo
import com.example.core.OtaUpdateManager
import com.example.core.SessionPreferences
import com.example.core.configureAppCheck
import com.example.data.model.WorkspaceId
import com.example.data.remote.GeminiEmailDrafter
import com.example.data.remote.GoogleDriveUploader
import com.example.data.remote.SmtpMailer
import com.example.data.repository.AermRepository
import com.example.ui.auth.AuthGateScreen
import com.example.ui.auth.AuthGateViewModel
import com.example.ui.auth.BootSplashScreen
import com.example.ui.auth.GoogleSignInHelper
import com.example.ui.auth.GoogleSignInLandingScreen
import com.example.ui.components.MandatoryUpdateOverlay
import com.example.ui.theme.AermTheme
import com.example.ui.workspace.AermAppShell
import com.example.ui.workspace.WorkspaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val _pendingDeepLink = MutableStateFlow<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST be configured first before any Firebase calls or ViewModels
        configureAppCheck(this, intent)
        captureNotificationDeepLink(intent)
        enableEdgeToEdge()

        setContent {
            AermRootApp(
                pendingDeepLinkFlow = _pendingDeepLink.asStateFlow(),
                onConsumeDeepLink = { _pendingDeepLink.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationDeepLink(intent)
    }

    private fun captureNotificationDeepLink(intent: Intent?) {
        val type = intent?.getStringExtra(AermNotificationManager.EXTRA_NOTIF_TYPE)?.trim().orEmpty()
        val refId = intent?.getStringExtra(AermNotificationManager.EXTRA_REFERENCE_ID)?.trim().orEmpty()
        if (type.isNotBlank()) {
            _pendingDeepLink.value = type to refId
            intent?.removeExtra(AermNotificationManager.EXTRA_NOTIF_TYPE)
            intent?.removeExtra(AermNotificationManager.EXTRA_REFERENCE_ID)
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    trySend(currentUser)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun AermRootApp(
    pendingDeepLinkFlow: StateFlow<Pair<String, String>?>,
    onConsumeDeepLink: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val pendingDeepLink by pendingDeepLinkFlow.collectAsStateWithLifecycle()

    val authUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var showBootSplash by rememberSaveable { mutableStateOf(true) }
    var autoSignInAttempted by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }
    var sessionNonce by rememberSaveable { mutableStateOf(0) }
    var previousUid by remember { mutableStateOf(authUser?.uid) }

    LaunchedEffect(authUser) {
        val currentUid = authUser?.uid
        if (previousUid != null && currentUid == null) {
            sessionNonce += 1
        }
        previousUid = currentUid

        if (authUser == null && !autoSignInAttempted) {
            autoSignInAttempted = true
            isSigningIn = true
            GoogleSignInHelper.attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { isSigningIn = false },
                onUnauthenticated = { isSigningIn = false },
                scope = scope
            )
        }
    }

    Crossfade(
        targetState = showBootSplash,
        animationSpec = tween(durationMillis = 420),
        label = "boot_splash_transition"
    ) { isSplash ->
        if (isSplash) {
            BootSplashScreen(onSplashFinished = { showBootSplash = false })
            return@Crossfade
        }

        val currentUser = authUser
        if (currentUser == null) {
            AermTheme {
                GoogleSignInLandingScreen(
                    isSigningIn = isSigningIn,
                    errorMessage = signInError,
                    onSignInClick = {
                        signInError = null
                        isSigningIn = true
                        GoogleSignInHelper.onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            onAuthSuccess = { isSigningIn = false },
                            onAuthError = { err ->
                                isSigningIn = false
                                signInError = err
                            },
                            onAuthCancelled = { isSigningIn = false },
                            scope = scope
                        )
                    }
                )
            }
            return@Crossfade
        }

        val repository = remember(context) { AermRepository(context.applicationContext) }
        val sessionPreferences = remember(context) { SessionPreferences(context.applicationContext) }
        val geminiDrafter = remember { GeminiEmailDrafter() }
        val smtpMailer = remember { SmtpMailer() }
        val driveUploader = remember(context) { GoogleDriveUploader(context.applicationContext) }

        val uid = currentUser.uid
        val email = currentUser.email?.takeIf { it.isNotBlank() }
            ?: currentUser.providerData.firstNotNullOfOrNull { it.email?.takeIf(String::isNotBlank) }
            ?: ""
        val displayName = currentUser.displayName.orEmpty()

        val gateViewModel: AuthGateViewModel = viewModel(
            key = "gate_${uid}_$sessionNonce",
            factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AuthGateViewModel(
                        repository = repository,
                        geminiDrafter = geminiDrafter,
                        smtpMailer = smtpMailer,
                        currentUid = uid,
                        googleEmail = email,
                        googleName = displayName,
                        sessionPreferences = sessionPreferences
                    ) as T
                }
            }
        )

        val gateState by gateViewModel.uiState.collectAsStateWithLifecycle()

        // Launch-time OTA mandatory update check (applies even before passcode unlock)
        var launchMandatoryUpdate by remember(uid) { mutableStateOf<MandatoryUpdateInfo?>(null) }
        var launchCanAdminBypass by remember(uid) { mutableStateOf(false) }
        var launchOtaBypassed by remember(uid) { mutableStateOf(false) }
        LaunchedEffect(uid) {
            repository.observeSystemConfig().collect { sysCfg ->
                val updateInfo = OtaUpdateManager.checkForMandatoryUpdate(sysCfg)
                launchMandatoryUpdate = updateInfo
                if (updateInfo != null) {
                    val isOwnerUser = sysCfg?.ownerUid == uid ||
                        sysCfg?.ownerEmail.equals(email, ignoreCase = true) ||
                        email.equals(BuildConfig.OWNER_EMAIL.trim(), ignoreCase = true)
                    val membership = repository.getMyWorkspaceMembership(WorkspaceId.AERM_MAIN.id, uid).getOrNull()
                    launchCanAdminBypass = isOwnerUser || (membership?.isAdminOrOwner() == true)
                }
            }
        }

        if (launchMandatoryUpdate != null && !launchOtaBypassed) {
            AermTheme {
                MandatoryUpdateOverlay(
                    info = launchMandatoryUpdate!!,
                    onAdminBypass = if (launchCanAdminBypass) {
                        { launchOtaBypassed = true }
                    } else null
                )
            }
            return@Crossfade
        }

        if (!gateState.isUnlocked) {
            AermTheme {
                AuthGateScreen(
                    viewModel = gateViewModel,
                    onSignOutGoogle = {
                        AermNotificationManager.cancelAllBackgroundWork(context.applicationContext)
                        scope.launch {
                            AermFirebaseMessagingService.unregisterCurrentFcmToken(context.applicationContext)
                            sessionPreferences.clearSession()
                            sessionNonce += 1
                            GoogleSignInHelper.signOut(credentialManager, scope)
                        }
                    }
                )
            }
        } else {
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                key = "ws_${uid}_${WorkspaceId.AERM_MAIN.id}_$sessionNonce",
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return WorkspaceViewModel(
                            repository = repository,
                            geminiDrafter = geminiDrafter,
                            smtpMailer = smtpMailer,
                            driveUploader = driveUploader,
                            currentUserId = uid,
                            userEmail = email,
                            sessionPreferences = sessionPreferences,
                            appContext = context.applicationContext
                        ) as T
                    }
                }
            )
            AermTheme {
                AermAppShell(
                    viewModel = workspaceViewModel,
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = onConsumeDeepLink,
                    onSignOut = {
                        AermNotificationManager.cancelAllBackgroundWork(context.applicationContext)
                        scope.launch {
                            AermFirebaseMessagingService.unregisterCurrentFcmToken(context.applicationContext)
                            sessionPreferences.clearSession()
                            sessionNonce += 1
                            GoogleSignInHelper.signOut(credentialManager, scope)
                        }
                    }
                )
            }
        }
    }
}
