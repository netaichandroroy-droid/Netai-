package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.MondayAutoCallScheduler
import com.example.ai.configureAppCheck
import com.example.auth.AppLockCredentialStore
import com.example.auth.AppSession
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.auth.handleLegacyGoogleSignInResult
import com.example.auth.onGoogleSignInClicked
import com.example.auth.safeFirebaseAuth
import com.example.auth.signOutFromGoogleCloud
import com.example.auth.switchGoogleCloudAccount
import com.example.data.AppAutoUpdateController
import com.example.data.CloudAutoSyncRepository
import com.example.data.CloudSyncPrefsStore
import com.example.data.LocalTransactionStore
import com.example.data.MemberAppLinkStore
import com.example.data.MemberLoginResult
import com.example.data.MemberStore
import com.example.data.MemberTakaJomaStore
import com.example.data.MonthlySalesStore
import com.example.data.OnlinePaymentStore
import com.example.ui.HisabMainApp
import com.example.ui.MemberMainApp
import com.example.ui.components.AppUpdateReadyBanner
import com.example.ui.screens.AppLoginScreen
import com.example.ui.screens.WebsitePortalScreen
import com.example.ui.theme.HisabKhataTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class MainActivity : ComponentActivity() {

    private var deepLinkLoginId by mutableStateOf("")
    private var openAiCallCenterSignal by mutableStateOf(0)
    private var autoStartMondayCallsSignal by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        deepLinkLoginId = extractLoginIdFromIntent(intent)
        if (intent?.getBooleanExtra(MondayAutoCallScheduler.EXTRA_OPEN_AI_CALL_CENTER, false) == true) {
            openAiCallCenterSignal++
        }
        if (intent?.getBooleanExtra(MondayAutoCallScheduler.EXTRA_AUTO_START_MONDAY_CALLS, false) == true) {
            autoStartMondayCallsSignal++
        }
        setContent {
            HisabKhataTheme {
                AppContent(
                    initialLoginId = deepLinkLoginId,
                    openAiCallCenterSignal = openAiCallCenterSignal,
                    autoStartMondayCallsSignal = autoStartMondayCallsSignal
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incomingId = extractLoginIdFromIntent(intent)
        if (incomingId.isNotBlank()) {
            deepLinkLoginId = incomingId
        }
        if (intent.getBooleanExtra(MondayAutoCallScheduler.EXTRA_OPEN_AI_CALL_CENTER, false)) {
            openAiCallCenterSignal++
        }
        if (intent.getBooleanExtra(MondayAutoCallScheduler.EXTRA_AUTO_START_MONDAY_CALLS, false)) {
            autoStartMondayCallsSignal++
        }
    }

    private fun extractLoginIdFromIntent(intent: Intent?): String {
        return runCatching {
            intent?.data?.getQueryParameter("member")?.trim().orEmpty()
        }.getOrDefault("")
    }
}

@Composable
fun AppContent(
    initialLoginId: String = "",
    openAiCallCenterSignal: Int = 0,
    autoStartMondayCallsSignal: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val credentialStore = remember(context) { AppLockCredentialStore(context) }
    val memberStore = remember(context) { MemberStore(context) }
    val cloudSyncPrefs = remember(context) { CloudSyncPrefsStore(context) }
    val firebaseAuth = remember(context) { safeFirebaseAuth(context) }
    val appUpdateController = remember(context) { AppAutoUpdateController(context) }
    val appUpdateState by appUpdateController.state.collectAsStateWithLifecycle()

    val appUpdateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        appUpdateController.handleUpdateFlowResult(result.resultCode)
    }

    var currentUser by remember(firebaseAuth) {
        mutableStateOf(runCatching { firebaseAuth?.currentUser }.getOrNull())
    }
    var isSigningIn by remember { mutableStateOf(false) }
    var isAutoRestoringAuth by remember { mutableStateOf(false) }
    var lastAutoRestoreAttemptMs by remember { mutableStateOf(0L) }
    var authError by remember { mutableStateOf<String?>(null) }
    var activeSession by remember { mutableStateOf(credentialStore.getActiveSession()) }
    var isWebsiteMode by remember { mutableStateOf(false) }
    var websiteUrlOverride by remember { mutableStateOf("") }
    var websiteMemberCode by remember { mutableStateOf<String?>(null) }

    val triggerSilentGoogleRestore: () -> Unit = {
        val auth = firebaseAuth
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val hasCurrentUser = runCatching { auth?.currentUser }.getOrNull() != null
        if (
            auth != null &&
            !hasCurrentUser &&
            !isAutoRestoringAuth &&
            !isSigningIn &&
            !cloudSyncPrefs.isExplicitGoogleSignOut() &&
            nowMs - lastAutoRestoreAttemptMs >= 4_000L
        ) {
            isAutoRestoringAuth = true
            lastAutoRestoreAttemptMs = nowMs
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isAutoRestoringAuth = false
                    currentUser = runCatching { auth.currentUser }.getOrNull()
                    authError = null
                },
                onUnauthenticated = {
                    isAutoRestoringAuth = false
                },
                scope = scope
            )
        }
    }

    LaunchedEffect(credentialStore, memberStore) {
        withContext(Dispatchers.IO) {
            runCatching {
                credentialStore.warmUp()
                memberStore.loadAll()
                LocalTransactionStore(context).loadAll()
                MemberTakaJomaStore(context).loadAll()
                MonthlySalesStore(context).loadAll()
                OnlinePaymentStore(context).load()
            }
        }
    }

    LaunchedEffect(appUpdateController) {
        delay(350)
        appUpdateController.checkForUpdates(
            activity = context.findActivity(),
            updateLauncher = appUpdateLauncher,
            userInitiated = false
        )
    }

    DisposableEffect(lifecycleOwner, appUpdateController, firebaseAuth) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appUpdateController.checkResumeState(
                    activity = context.findActivity(),
                    updateLauncher = appUpdateLauncher
                )
                if (firebaseAuth != null && runCatching { firebaseAuth.currentUser }.getOrNull() == null) {
                    triggerSilentGoogleRestore()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            appUpdateController.dispose()
        }
    }

    val handleToggleAutoUpdate: (Boolean) -> Unit = { enabled ->
        appUpdateController.setAutoUpdateEnabled(enabled)
        if (enabled) {
            appUpdateController.checkForUpdates(
                activity = context.findActivity(),
                updateLauncher = appUpdateLauncher,
                userInitiated = false
            )
        }
    }

    val handleCheckAppUpdate: () -> Unit = {
        appUpdateController.checkForUpdates(
            activity = context.findActivity(),
            updateLauncher = appUpdateLauncher,
            userInitiated = true
        )
    }

    val handleCompleteAppUpdate: () -> Unit = {
        appUpdateController.completeUpdate(activity = context.findActivity())
    }

    val handleOpenAppUpdateReleases: () -> Unit = {
        appUpdateController.openReleasePage(activity = context.findActivity())
    }

    LaunchedEffect(firebaseAuth) {
        firebaseAuth?.authStateFlow()?.collect { user ->
            currentUser = user
            if (user != null) {
                isSigningIn = false
                isAutoRestoringAuth = false
                authError = null
                cloudSyncPrefs.saveSignedInGoogleAccount(
                    email = user.email.orEmpty(),
                    displayName = user.displayName.orEmpty(),
                    uid = user.uid
                )
            } else if (!cloudSyncPrefs.isExplicitGoogleSignOut() && cloudSyncPrefs.hasSavedGoogleSession()) {
                triggerSilentGoogleRestore()
            }
        }
    }

    var remoteSyncTick by remember { mutableStateOf(0) }

    LaunchedEffect(firebaseAuth) {
        if (firebaseAuth != null && runCatching { firebaseAuth.currentUser }.getOrNull() == null) {
            delay(250)
            triggerSilentGoogleRestore()
        }
    }

    val uid = currentUser?.uid.orEmpty()
    val cloudSyncRepository = remember(context, uid) {
        if (uid.isNotBlank()) {
            runCatching { CloudAutoSyncRepository(context) }.getOrNull()
        } else {
            null
        }
    }

    LaunchedEffect(cloudSyncRepository) {
        cloudSyncRepository?.remoteUpdates?.collect {
            remoteSyncTick++
        }
    }

    DisposableEffect(uid, cloudSyncRepository) {
        if (uid.isNotBlank() && cloudSyncRepository != null) {
            runCatching { cloudSyncRepository.startAutoSync(uid) }
        }
        onDispose {
            runCatching { cloudSyncRepository?.stopAutoSync() }
        }
    }

    val legacyGoogleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        handleLegacyGoogleSignInResult(
            context = context,
            data = result.data,
            resultCode = result.resultCode,
            scope = scope,
            onAuthSuccess = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
                authError = null
            },
            onAuthError = { msg ->
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
                authError = msg
            },
            onAuthCancelled = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
            }
        )
    }

    val launchLegacySignIn: (Intent) -> Unit = { signInIntent ->
        runCatching {
            legacyGoogleSignInLauncher.launch(signInIntent)
        }.onFailure { err ->
            isSigningIn = false
            authError = err.localizedMessage ?: "Could not open Google Sign-In."
        }
    }

    val handleCloudSignIn: () -> Unit = {
        isSigningIn = true
        authError = null
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
                authError = null
            },
            onAuthError = { msg ->
                isSigningIn = false
                authError = msg
            },
            scope = scope,
            onAuthCancelled = {
                isSigningIn = false
            },
            onLaunchLegacyFallback = launchLegacySignIn
        )
    }

    val handleSwitchCloudAccount: () -> Unit = {
        isSigningIn = true
        authError = null
        switchGoogleCloudAccount(
            context = context,
            credentialManager = credentialManager,
            onBeforeSignOut = {
                cloudSyncRepository?.stopAutoSync()
            },
            onAuthSuccess = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
                authError = null
            },
            onAuthError = { msg ->
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
                authError = msg
            },
            scope = scope,
            onAuthCancelled = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                isSigningIn = false
            },
            onLaunchLegacyFallback = launchLegacySignIn
        )
    }

    val handleCloudSignOut: () -> Unit = {
        signOutFromGoogleCloud(
            credentialManager = credentialManager,
            scope = scope,
            context = context,
            onBeforeSignOut = {
                cloudSyncRepository?.stopAutoSync()
            },
            onSignOutComplete = {
                currentUser = runCatching { safeFirebaseAuth(context)?.currentUser }.getOrNull()
                authError = null
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isWebsiteMode && activeSession == AppSession.Admin) {
            WebsitePortalScreen(
                liveWebsiteUrl = websiteUrlOverride.ifBlank {
                    MemberAppLinkStore(context).getEffectiveMemberLink()
                },
                memberCode = websiteMemberCode,
                activeSession = activeSession,
                onSwitchToMobileMode = {
                    isWebsiteMode = false
                    websiteUrlOverride = ""
                },
                onOpenExternalBrowser = { url ->
                    MemberAppLinkStore.openUrlSafely(context, url)
                }
            )
        } else {
            when (val session = activeSession) {
                AppSession.LoggedOut -> {
                    AppLoginScreen(
                        initialLoginId = initialLoginId,
                        onOpenWebsite = null,
                        onLoginAttempt = { loginId, password ->
                            val loginOutcome = withContext(Dispatchers.IO) {
                                if (credentialStore.login(loginId, password)) {
                                    AppSession.Admin to null
                                } else {
                                    when (val memberResult = memberStore.verifyMemberLogin(loginId, password)) {
                                        is MemberLoginResult.Success -> {
                                            credentialStore.loginAsMember(memberResult.member.id)
                                            AppSession.MemberUser(memberResult.member.id) to null
                                        }

                                        is MemberLoginResult.Inactive -> {
                                            null to "Your member account is inactive. Please contact the admin."
                                        }

                                        MemberLoginResult.WrongPassword,
                                        MemberLoginResult.NotFound -> {
                                            null to "Invalid Login ID or password."
                                        }
                                    }
                                }
                            }
                            val newSession = loginOutcome.first
                            if (newSession != null) {
                                isWebsiteMode = false
                                activeSession = newSession
                            }
                            loginOutcome.second
                        }
                    )
                }

                AppSession.Admin -> {
                    val adminSyncOwnerKey = uid.ifBlank { "local" }
                    key("admin") {
                        HisabMainApp(
                            credentialStore = credentialStore,
                            onAppLogout = {
                                isWebsiteMode = false
                                credentialStore.logout()
                                activeSession = AppSession.LoggedOut
                            },
                            cloudSyncRepository = cloudSyncRepository,
                            syncOwnerUid = adminSyncOwnerKey,
                            onCloudSignOut = handleCloudSignOut,
                            isCloudSigningIn = isSigningIn,
                            cloudAuthError = authError,
                            onCloudSignIn = handleCloudSignIn,
                            onSwitchCloudAccount = handleSwitchCloudAccount,
                            appUpdateState = appUpdateState,
                            onToggleAutoUpdate = handleToggleAutoUpdate,
                            onCheckAppUpdate = handleCheckAppUpdate,
                            onCompleteAppUpdate = handleCompleteAppUpdate,
                            onOpenAppUpdateLink = handleOpenAppUpdateReleases,
                            onOpenWebsiteMode = { targetUrl ->
                                websiteUrlOverride = targetUrl.orEmpty().ifBlank {
                                    MemberAppLinkStore(context).getEffectiveMemberLink()
                                }
                                websiteMemberCode = null
                                isWebsiteMode = true
                            },
                            openAiCallCenterSignal = openAiCallCenterSignal,
                            autoStartMondayCallsSignal = autoStartMondayCallsSignal
                        )
                    }
                }

                is AppSession.MemberUser -> {
                    val member = remember(session.memberId, remoteSyncTick) {
                        memberStore.findById(session.memberId)?.takeIf { it.isActive }
                    }
                    if (member == null) {
                        LaunchedEffect(session.memberId) {
                            credentialStore.logout()
                            activeSession = AppSession.LoggedOut
                        }
                    } else {
                        val memberSyncOwnerKey = uid.ifBlank { "local" }
                        key("member_${session.memberId}") {
                            MemberMainApp(
                                initialMember = member,
                                credentialStore = credentialStore,
                                onMemberLogout = {
                                    isWebsiteMode = false
                                    credentialStore.logout()
                                    activeSession = AppSession.LoggedOut
                                },
                                cloudSyncRepository = cloudSyncRepository,
                                syncOwnerUid = memberSyncOwnerKey,
                                appUpdateState = appUpdateState,
                                onToggleAutoUpdate = handleToggleAutoUpdate,
                                onCheckAppUpdate = handleCheckAppUpdate,
                                onCompleteAppUpdate = handleCompleteAppUpdate,
                                onOpenAppUpdateLink = handleOpenAppUpdateReleases
                            )
                        }
                    }
                }
            }
        }

        AppUpdateReadyBanner(
            updateState = appUpdateState,
            onRestartToInstall = handleCompleteAppUpdate,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )
    }
}
