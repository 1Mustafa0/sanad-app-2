package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AppRole
import com.example.data.LocalAppConfig
import com.example.data.LocalPrefsRepository
import com.example.data.SanadPath
import com.example.remote.RemoteControlRepository
import com.example.security.PasswordManager
import com.example.security.StopDelayGate
import com.example.security.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutFromFamilyBlock
import com.example.ui.help.HelpNowScreen
import com.example.ui.main.LocalProtectionViewModel
import com.example.ui.main.ManagePasswordDialog
import com.example.ui.main.ProtectionScreen
import com.example.ui.main.RemoteControlScreen
import com.example.ui.main.RemoteControlViewModel
import com.example.ui.main.SecurityAndInfoScreen
import com.example.ui.main.VerifyPasswordToStopDialog
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.theme.SanadTheme
import com.example.vpn.AndroidProtectionGateway
import com.example.vpn.VpnController
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    private val openHelpIntentTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_HELP_NOW, false) == true) {
            openHelpIntentTrigger.intValue += 1
        }
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SanadTheme {
                    AppContent(openHelpSignal = openHelpIntentTrigger.intValue)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_HELP_NOW, false)) {
            openHelpIntentTrigger.intValue += 1
        }
    }

    companion object {
        const val EXTRA_OPEN_HELP_NOW = "extra_open_help_now"
    }
}

@Composable
fun AppContent(openHelpSignal: Int = 0) {
    val context = LocalContext.current
    val localViewModel: LocalProtectionViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                LocalProtectionViewModel(
                    prefsRepository = LocalPrefsRepository(app),
                    passwordManager = PasswordManager(app),
                    protectionGateway = AndroidProtectionGateway(app),
                    stopGate = StopDelayGate(app, "stop"),
                )
            }
        },
    )
    val prefsRepository = remember(context) { LocalPrefsRepository(context.applicationContext) }
    val loadedConfig by prefsRepository.configFlow.collectAsStateWithLifecycle(initialValue = null)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var useLocalModeWithoutSignIn by rememberSaveable { mutableStateOf(true) }
    var showHelpNowScreen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openHelpSignal) {
        if (openHelpSignal > 0) {
            showHelpNowScreen = true
        }
    }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val config = loadedConfig
    if (config == null) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_sanad_logo),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.size(84.dp),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
            }
        }
        return
    }

    val mandatoryWaqfaLocked = config.waqfaConsentAccepted && config.mandatoryWaqfaActive
    if (mandatoryWaqfaLocked || showHelpNowScreen) {
        HelpNowScreen(
            localConfig = config,
            mandatoryWaqfaMode = mandatoryWaqfaLocked,
            onSaveSelfHelpNote = localViewModel::saveSelfHelpNote,
            onSaveCompanionPhone = localViewModel::saveCompanionPhone,
            onMarkUrgeResisted = localViewModel::markUrgeResisted,
            onCompleteMandatoryWaqfa = {
                localViewModel.completeMandatoryWaqfa()
                showHelpNowScreen = false
            },
            onClose = {
                if (!mandatoryWaqfaLocked) {
                    showHelpNowScreen = false
                }
            },
        )
        return
    }

    if (!config.onboardingCompleted) {
        OnboardingScreen(
            initialPath = config.sanadPath,
            onCompleteOnboarding = { decision ->
                localViewModel.completeOnboarding(
                    path = decision.path,
                    notificationsRefused = decision.notificationsRefused,
                    vpnRefused = decision.vpnRefused,
                    waqfaRefused = decision.waqfaRefused,
                    waqfaConsentAccepted = decision.waqfaConsentAccepted,
                )
                useLocalModeWithoutSignIn = true
            },
        )
        return
    }

    val user = currentUser
    if (user == null && !useLocalModeWithoutSignIn) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
                useLocalModeWithoutSignIn = false
            },
            onContinueLocalOnly = {
                useLocalModeWithoutSignIn = true
            },
        )
    } else {
        SanadMainScaffold(
            currentUser = user,
            localViewModel = localViewModel,
            onOpenHelpNow = { showHelpNowScreen = true },
            onRequestSignIn = { useLocalModeWithoutSignIn = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SanadMainScaffold(
    currentUser: FirebaseUser?,
    localViewModel: LocalProtectionViewModel,
    onOpenHelpNow: () -> Unit,
    onRequestSignIn: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vpnState by localViewModel.vpnState.collectAsStateWithLifecycle()
    val localConfig by localViewModel.localConfig.collectAsStateWithLifecycle()
    val isPasswordSet by localViewModel.isPasswordSet.collectAsStateWithLifecycle()
    val isEmergencyPasswordSet by localViewModel.isEmergencyPasswordSet.collectAsStateWithLifecycle()
    val localStatusMessage by localViewModel.statusMessage.collectAsStateWithLifecycle()
    val isChildPath = false

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showVerifyStopDialog by rememberSaveable { mutableStateOf(false) }
    var showManagePasswordDialog by rememberSaveable { mutableStateOf(false) }
    var showManageEmergencyPasswordDialog by rememberSaveable { mutableStateOf(false) }
    var startAfterPasswordSetup by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(localStatusMessage) {
        val msg = localStatusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            localViewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(localConfig.isPairedAsProtectedDevice, currentUser?.uid) {
        if (localConfig.isPairedAsProtectedDevice && currentUser != null) {
            VpnController.ensureRemoteControlServiceRunning(context)
        }
    }

    var isNotificationsGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        isNotificationsGranted = granted
        if (granted) {
            localViewModel.onNotificationsGrantedManually()
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            localViewModel.onStartBlockingAuthorized()
        }
    }

    fun launchStartBlockingFlow() {
        if (!localConfig.isPairedAsProtectedDevice && !isPasswordSet) {
            startAfterPasswordSetup = true
            showManagePasswordDialog = true
            return
        }
        val prepareIntent = VpnController.prepareVpnIntent(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            localViewModel.onStartBlockingAuthorized()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            0 -> "حماية سَنَد"
                            1 -> "المتابعة والمدير"
                            else -> "الأمان والخصوصية"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onOpenHelpNow,
                icon = { Icon(Icons.Filled.SelfImprovement, contentDescription = null) },
                text = { Text("محتاج مساعدة") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("need_help_fab"),
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Filled.Shield, contentDescription = "الحماية") },
                    label = { Text("الحماية") },
                    modifier = Modifier.testTag("nav_protection_tab"),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(
                            Icons.Filled.Devices,
                            contentDescription = "المتابعة والمدير",
                        )
                    },
                    label = { Text("المتابعة والمدير") },
                    modifier = Modifier.testTag("nav_remote_tab"),
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.Security, contentDescription = "الأمان") },
                    label = { Text("الأمان") },
                    modifier = Modifier.testTag("nav_security_tab"),
                )
            }
        },
    ) { innerPadding ->
        when (selectedTab) {
            0 -> ProtectionScreen(
                vpnState = vpnState,
                localConfig = localConfig,
                isPasswordSet = isPasswordSet,
                isEmergencyPasswordSet = isEmergencyPasswordSet,
                isVpnPermissionGranted = VpnController.isVpnPermissionGranted(context),
                onRequestStartBlocking = { launchStartBlockingFlow() },
                onRequestStopBlocking = {
                    if (localConfig.isPairedAsProtectedDevice || isPasswordSet) {
                        showVerifyStopDialog = true
                    } else {
                        showManagePasswordDialog = true
                    }
                },
                onOpenPasswordSetup = {
                    startAfterPasswordSetup = false
                    showManagePasswordDialog = true
                },
                onOpenEmergencyPasswordSetup = {
                    showManageEmergencyPasswordDialog = true
                },
                onSetWaqfaConsent = localViewModel::setWaqfaConsent,
                onRequestNotificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isNotificationsGranted) {
                    { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                } else {
                    null
                },
                modifier = Modifier.padding(innerPadding),
            )
            1 -> {
                // Strictly gate all Firestore repositories/ViewModels behind authenticated Google Sign-In
                if (currentUser == null) {
                    AuthScreen(
                        onAuthSuccess = { },
                        onContinueLocalOnly = null,
                        embeddedInTab = true,
                        modifier = Modifier.padding(innerPadding),
                    )
                } else {
                    val uid = currentUser.uid
                    key(uid) {
                        RemoteControlTabHost(
                            currentUserId = uid,
                            currentUserDisplayName = currentUser.displayName ?: "",
                            currentUserEmail = currentUser.email ?: "",
                            localConfig = localConfig,
                            isEmergencyPasswordSet = isEmergencyPasswordSet,
                            onRoleSelected = localViewModel::setAppRole,
                            snackbarHostState = snackbarHostState,
                            modifier = Modifier.padding(innerPadding),
                        )
                    }
                }
            }
            else -> SecurityAndInfoScreen(
                sanadPath = localConfig.sanadPath,
                isPairedAsProtectedDevice = localConfig.isPairedAsProtectedDevice,
                isSignedIn = currentUser != null,
                userEmail = currentUser?.email ?: "",
                isPasswordSet = isPasswordSet,
                isEmergencyPasswordSet = isEmergencyPasswordSet,
                isBlockingActive = vpnState.isRunning,
                passwordMetadata = localViewModel.getPasswordMetadata(),
                emergencyPasswordMetadata = localViewModel.getEmergencyPasswordMetadata(),
                onOpenManagePassword = {
                    startAfterPasswordSetup = false
                    showManagePasswordDialog = true
                },
                onOpenManageEmergencyPassword = {
                    showManageEmergencyPasswordDialog = true
                },
                onVerifyEmergencyPassword = localViewModel::verifyEmergencyPasswordOffline,
                onChangePath = { localViewModel.reopenOnboarding() },
                onRequestSignIn = onRequestSignIn,
                onSignOut = {
                    signOutFromFamilyBlock(credentialManager, scope)
                },
                modifier = Modifier.padding(innerPadding),
            )
        }
    }

    if (showVerifyStopDialog) {
        VerifyPasswordToStopDialog(
            isPairedAsProtectedDevice = localConfig.isPairedAsProtectedDevice,
            isEmergencyPasswordSet = isEmergencyPasswordSet,
            onDismiss = { showVerifyStopDialog = false },
            onVerifyAndStop = localViewModel::verifyAndStopBlocking,
            gate = if (localConfig.isPairedAsProtectedDevice) null else localViewModel.stopGate,
        )
    }

    if (showManagePasswordDialog) {
        ManagePasswordDialog(
            isPasswordAlreadySet = isPasswordSet,
            onDismiss = {
                showManagePasswordDialog = false
                startAfterPasswordSetup = false
            },
            onSetInitialPassword = { newChars ->
                val res = localViewModel.setInitialPassword(newChars)
                if (res.isSuccess && startAfterPasswordSetup) {
                    startAfterPasswordSetup = false
                    val prepareIntent = VpnController.prepareVpnIntent(context)
                    if (prepareIntent != null) {
                        vpnPermissionLauncher.launch(prepareIntent)
                    } else {
                        localViewModel.onStartBlockingAuthorized()
                    }
                }
                res
            },
            onChangePassword = localViewModel::changePassword,
        )
    }

    if (showManageEmergencyPasswordDialog) {
        ManagePasswordDialog(
            isPasswordAlreadySet = isEmergencyPasswordSet,
            isManagerEmergencyMode = true,
            onDismiss = { showManageEmergencyPasswordDialog = false },
            onSetInitialPassword = localViewModel::setInitialEmergencyPassword,
            onChangePassword = localViewModel::changeEmergencyPassword,
        )
    }
}

@Composable
private fun RemoteControlTabHost(
    currentUserId: String,
    currentUserDisplayName: String,
    currentUserEmail: String,
    localConfig: LocalAppConfig,
    isEmergencyPasswordSet: Boolean,
    onRoleSelected: (AppRole) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val remoteViewModel: RemoteControlViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                RemoteControlViewModel(
                    currentUserId = currentUserId,
                    currentUserDisplayName = currentUserDisplayName,
                    currentUserEmail = currentUserEmail,
                    prefsRepository = LocalPrefsRepository(app),
                    remoteRepository = RemoteControlRepository(db),
                    protectionGateway = AndroidProtectionGateway(app),
                    passwordManager = PasswordManager(app),
                )
            }
        },
    )

    val managedDevicesState by remoteViewModel.managedDevicesState.collectAsStateWithLifecycle()
    val activePairingCodeState by remoteViewModel.activePairingCodeState.collectAsStateWithLifecycle()
    val linkedDeviceState by remoteViewModel.linkedDeviceState.collectAsStateWithLifecycle()
    val pendingConsentCode by remoteViewModel.pendingConsentCode.collectAsStateWithLifecycle()
    val statusMessage by remoteViewModel.statusMessage.collectAsStateWithLifecycle()
    val isBusy by remoteViewModel.isBusy.collectAsStateWithLifecycle()

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            remoteViewModel.clearStatusMessage()
        }
    }

    RemoteControlScreen(
        localConfig = localConfig,
        managedDevicesState = managedDevicesState,
        activePairingCodeState = activePairingCodeState,
        linkedDeviceState = linkedDeviceState,
        pendingConsentCode = pendingConsentCode,
        isBusy = isBusy,
        isEmergencyPasswordSet = isEmergencyPasswordSet,
        onRoleSelected = onRoleSelected,
        onCreatePairingCode = remoteViewModel::createPairingCode,
        onRevokePairingCode = remoteViewModel::revokePairingCode,
        onSendRemoteCommand = remoteViewModel::sendRemoteCommand,
        onRemoveManagedDevice = remoteViewModel::removeManagedDevice,
        onLookupPairingCode = remoteViewModel::lookupPairingCodeForConsent,
        onApprovePairingConsent = remoteViewModel::approvePairingWithConsent,
        onDismissConsent = remoteViewModel::dismissConsentDialog,
        onUnpairWithEmergencyPassword = remoteViewModel::unpairThisDeviceWithEmergencyPassword,
        modifier = modifier,
    )
}
