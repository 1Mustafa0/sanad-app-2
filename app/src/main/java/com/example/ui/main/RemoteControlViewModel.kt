package com.example.ui.main

import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalPrefsRepository
import com.example.remote.ManagedDevice
import com.example.remote.PairingCode
import com.example.remote.PairingStatus
import com.example.remote.RemoteControlRepository
import com.example.remote.UiState
import com.example.security.PasswordManager
import com.example.vpn.FamilyBlockVpnService
import com.example.vpn.ProtectionGateway
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Authenticated-only ViewModel for Firestore remote control, single-code pairing, and live telemetry.
 * Instantiated ONLY inside `key(currentUserId)` when a Firebase Google user is signed in.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemoteControlViewModel(
    private val currentUserId: String,
    private val currentUserDisplayName: String,
    private val currentUserEmail: String,
    private val prefsRepository: LocalPrefsRepository,
    private val remoteRepository: RemoteControlRepository,
    private val protectionGateway: ProtectionGateway,
    private val passwordManager: PasswordManager,
) : ViewModel() {

    val managedDevicesState: StateFlow<UiState<List<ManagedDevice>>> =
        remoteRepository.observeManagedDevices(currentUserId)
            .map<List<ManagedDevice>, UiState<List<ManagedDevice>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing managed devices", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "تعذر تحميل الأجهزة المرتبطة"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    /**
     * Observes ONLY the manager's most recently created pairing code by exact document ID
     * (pairingCodes collection listing is completely forbidden by Firestore Rules).
     */
    val activePairingCodeState: StateFlow<UiState<PairingCode?>> =
        prefsRepository.configFlow
            .map { it.activeManagerPairingCode }
            .distinctUntilChanged()
            .flatMapLatest { activeCode ->
                if (activeCode.isNullOrBlank()) {
                    flowOf(UiState.Success(null))
                } else {
                    remoteRepository.observePairingCode(activeCode)
                        .map<PairingCode?, UiState<PairingCode?>> { code ->
                            if (code != null && code.deviceUid == currentUserId) {
                                UiState.Success(code)
                            } else {
                                UiState.Success(null)
                            }
                        }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing active pairing code", rootError)
                            emit(UiState.Success(null))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Success(null),
            )

    val linkedDeviceState: StateFlow<UiState<ManagedDevice?>> =
        prefsRepository.configFlow
            .map { it.pairedDeviceDocId }
            .distinctUntilChanged()
            .flatMapLatest { docId ->
                if (docId.isNullOrBlank()) {
                    flowOf(UiState.Success(null))
                } else {
                    remoteRepository.observeDeviceDocument(docId)
                        .map<ManagedDevice?, UiState<ManagedDevice?>> { UiState.Success(it) }
                        .catch { error ->
                            val firestoreError = generateSequence(error) { it.cause }
                                .filterIsInstance<FirebaseFirestoreException>()
                                .firstOrNull()
                            if (firestoreError == null && error is CancellationException) throw error
                            val rootError = firestoreError ?: error
                            Log.w(TAG, "Error observing linked device", rootError)
                            emit(UiState.Error(rootError.localizedMessage ?: "تعذر مزامنة حالة الجهاز"))
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading,
            )

    private val _pendingConsentCode = MutableStateFlow<PairingCode?>(null)
    val pendingConsentCode: StateFlow<PairingCode?> = _pendingConsentCode.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var failedLookupAttempts = 0
    private var lookupCooldownUntilMs = 0L

    init {
        viewModelScope.launch {
            val snapshot = prefsRepository.getSnapshot()
            if (snapshot.isPairedAsProtectedDevice) {
                protectionGateway.ensureRemoteControlServiceRunning()
            }
        }
        // The owner's own code: when a friend claims it, this phone becomes managed by that friend.
        viewModelScope.launch {
            prefsRepository.configFlow
                .map { it.activeManagerPairingCode }
                .distinctUntilChanged()
                .flatMapLatest { activeCode ->
                    if (activeCode.isNullOrBlank()) {
                        emptyFlow()
                    } else {
                        remoteRepository.observePairingCode(activeCode).catch { emit(null) }
                    }
                }
                .collect { code -> onOwnPairingCodeChanged(code) }
        }
    }

    private suspend fun onOwnPairingCodeChanged(code: PairingCode?) {
        if (code == null || code.deviceUid != currentUserId) return
        if (code.parsedStatus() != PairingStatus.CLAIMED) return
        val managerUid = code.claimedByUid?.takeIf { it.isNotBlank() } ?: return
        val snapshot = prefsRepository.getSnapshot()
        if (snapshot.isPairedAsProtectedDevice) return
        val localDeviceId = prefsRepository.getOrCreateDeviceId()
        if (code.deviceId != localDeviceId) return

        val managerName = code.claimedByName?.takeIf { it.isNotBlank() } ?: "المدير"
        prefsRepository.savePairingState(
            deviceDocId = localDeviceId,
            managerUid = managerUid,
            managerName = managerName,
            deviceName = code.deviceLabel,
        )
        prefsRepository.setActiveManagerPairingCode(null)
        protectionGateway.ensureRemoteControlServiceRunning()
        _statusMessage.value = "قَبِل $managerName أن يكون مديرك. أصبح الحجب خاضعاً لتحكمه، وخدمة استقبال الأوامر تعمل الآن."
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun createPairingCode(deviceLabel: String) {
        viewModelScope.launch {
            _isBusy.value = true
            if (prefsRepository.getSnapshot().isPairedAsProtectedDevice) {
                _isBusy.value = false
                _statusMessage.value = "هذا الجهاز مرتبط بمدير بالفعل."
                return@launch
            }
            val deviceId = prefsRepository.getOrCreateDeviceId()
            val fallbackName = currentUserDisplayName.ifBlank { "${Build.MANUFACTURER} ${Build.MODEL}".trim() }
                .ifBlank { "جهاز أندرويد" }
            val result = remoteRepository.createPairingCode(
                deviceId = deviceId,
                deviceLabel = deviceLabel.trim().ifBlank { fallbackName },
            )
            _isBusy.value = false
            result.onSuccess { code ->
                prefsRepository.setActiveManagerPairingCode(code)
                _statusMessage.value = "تم إنشاء الكود: $code. أرسله لصديقك خلال 10 دقائق (يُستخدم مرة واحدة)."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "تعذر إنشاء كود الربط"
            }
        }
    }

    fun revokePairingCode(code: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = remoteRepository.revokePairingCode(code)
            _isBusy.value = false
            result.onSuccess {
                prefsRepository.setActiveManagerPairingCode(null)
                _statusMessage.value = "تم إلغاء كود الربط بنجاح."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "تعذر إلغاء الكود"
            }
        }
    }

    fun sendRemoteCommand(device: ManagedDevice, desiredBlocking: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = remoteRepository.sendRemoteCommand(
                deviceId = device.id,
                desiredBlocking = desiredBlocking,
                currentSeq = device.commandSeq,
            )
            _isBusy.value = false
            result.onSuccess {
                _statusMessage.value = if (desiredBlocking) {
                    "تم إرسال أمر تشغيل الحجب إلى ${device.deviceName} (بانتظار التأكيد)"
                } else {
                    "تم إرسال أمر إيقاف الحجب إلى ${device.deviceName} (بانتظار التأكيد)"
                }
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "فشل إرسال الأمر عن بُعد"
            }
        }
    }

    fun removeManagedDevice(deviceId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = remoteRepository.removeDevice(deviceId)
            _isBusy.value = false
            result.onSuccess {
                _statusMessage.value = "تم فك ارتباط الجهاز بنجاح."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "تعذر إزالة الجهاز"
            }
        }
    }

    fun lookupPairingCodeForConsent(rawCode: String) {
        val now = System.currentTimeMillis()
        if (now < lookupCooldownUntilMs) {
            val secs = ((lookupCooldownUntilMs - now) / 1000L).coerceAtLeast(1L)
            _statusMessage.value = "محاولات متعددة خاطئة. يرجى الانتظار $secs ثوانٍ قبل المحاولة مجدداً."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = remoteRepository.lookupPendingPairingCode(rawCode)
            _isBusy.value = false
            result.onSuccess { code ->
                failedLookupAttempts = 0
                lookupCooldownUntilMs = 0L
                _pendingConsentCode.value = code
            }.onFailure { err ->
                failedLookupAttempts++
                if (failedLookupAttempts >= 3) {
                    lookupCooldownUntilMs = System.currentTimeMillis() + 10_000L
                }
                _statusMessage.value = err.localizedMessage ?: "تعذر التحقق من الكود"
            }
        }
    }

    fun dismissConsentDialog() {
        _pendingConsentCode.value = null
    }

    /** The friend confirmed in the dialog that they accept to be the manager. */
    fun approvePairingWithConsent() {
        val code = _pendingConsentCode.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val managerName = currentUserDisplayName.ifBlank { currentUserEmail.ifBlank { "المدير" } }
            val result = remoteRepository.acceptPairingAsManager(
                pairingCode = code,
                managerName = managerName,
            )
            _isBusy.value = false
            result.onSuccess {
                _pendingConsentCode.value = null
                _statusMessage.value = "تم. أصبحت مديراً لـ«${code.deviceLabel.ifBlank { "جهاز صديقك" }}». تجده في قائمة الأجهزة المرتبطة بك."
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "فشل إتمام الربط"
            }
        }
    }

    fun unpairThisDeviceWithEmergencyPassword(passwordChars: CharArray): Boolean {
        if (!passwordManager.isEmergencyPasswordSet() ||
            !passwordManager.verifyEmergencyPassword(passwordChars)
        ) {
            return false
        }
        viewModelScope.launch {
            _isBusy.value = true
            val docId = prefsRepository.getSnapshot().pairedDeviceDocId
            if (!docId.isNullOrBlank()) {
                remoteRepository.removeDevice(docId)
            }
            prefsRepository.clearPairingState()
            _isBusy.value = false
            _statusMessage.value = "تم إلغاء الربط عن بُعد بعد التحقق من كلمة مرور الطوارئ للمدير."
        }
        return true
    }

    companion object {
        private const val TAG = "RemoteControlVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
