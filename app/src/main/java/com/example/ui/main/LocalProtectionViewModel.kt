package com.example.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppRole
import com.example.data.LocalAppConfig
import com.example.data.LocalPrefsRepository
import com.example.data.SanadPath
import com.example.security.PasswordManager
import com.example.security.StopDelayGate
import com.example.vpn.FamilyBlockVpnService
import com.example.vpn.ProtectionGateway
import com.example.vpn.VpnServiceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Local-only ViewModel for VPN DNS blocking, PBKDF2 password lock, and local preferences.
 * Has zero dependency on Firebase Auth or Firestore.
 */
class LocalProtectionViewModel(
    private val prefsRepository: LocalPrefsRepository,
    private val passwordManager: PasswordManager,
    private val protectionGateway: ProtectionGateway,
    /** Cooling-off delay before stopping blocking when no manager is linked. */
    val stopGate: StopDelayGate,
) : ViewModel() {

    val vpnState: StateFlow<VpnServiceState> = FamilyBlockVpnService.state

    val localConfig: StateFlow<LocalAppConfig> = prefsRepository.configFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = LocalAppConfig(
                deviceId = "",
                appRole = AppRole.PROTECTED_DEVICE,
                blockingDesiredLocal = false,
                pairedDeviceDocId = null,
                pairedManagerUid = null,
                pairedManagerName = null,
                pairedDeviceName = null,
                blockedQueriesCount = 0L,
                lastExecutedCommandSeq = 0L,
                onboardingCompleted = true,
                sanadPath = SanadPath.RECOVERY_PERSONAL,
            ),
        )

    private val _isPasswordSet = MutableStateFlow(passwordManager.isPasswordSet())
    val isPasswordSet: StateFlow<Boolean> = _isPasswordSet.asStateFlow()

    private val _isEmergencyPasswordSet = MutableStateFlow(passwordManager.isEmergencyPasswordSet())
    val isEmergencyPasswordSet: StateFlow<Boolean> = _isEmergencyPasswordSet.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setAppRole(role: AppRole) {
        viewModelScope.launch {
            val snapshot = prefsRepository.getSnapshot()
            if (snapshot.isPairedAsProtectedDevice && role != AppRole.PROTECTED_DEVICE) {
                _statusMessage.value = "لا يمكن تغيير الدور بينما الجهاز مرتبط دون موافقة المدير."
                return@launch
            }
            prefsRepository.setAppRole(role)
        }
    }

    fun setOnboardingPath(path: SanadPath) {
        viewModelScope.launch {
            prefsRepository.setOnboardingPath(path)
        }
    }

    fun completeOnboarding(
        path: SanadPath,
        notificationsRefused: Boolean,
        vpnRefused: Boolean,
        waqfaRefused: Boolean,
        waqfaConsentAccepted: Boolean,
    ) {
        viewModelScope.launch {
            prefsRepository.completeOnboardingWithPermissions(
                path = path,
                notificationsRefused = notificationsRefused,
                vpnRefused = vpnRefused,
                waqfaRefused = waqfaRefused,
                waqfaConsentAccepted = waqfaConsentAccepted,
            )
        }
    }

    fun onNotificationsGrantedManually() {
        viewModelScope.launch {
            prefsRepository.clearNotificationsRefusal()
            _statusMessage.value = "تم تفعيل صلاحية الإشعارات بنجاح."
        }
    }

    fun reopenOnboarding() {
        viewModelScope.launch {
            if (prefsRepository.getSnapshot().isPairedAsProtectedDevice) {
                _statusMessage.value = "تغيير المسار غير متاح بعد الربط دون موافقة المدير."
                return@launch
            }
            prefsRepository.reopenOnboarding()
        }
    }

    fun saveSelfHelpNote(note: String) {
        viewModelScope.launch {
            prefsRepository.saveSelfHelpNote(note)
            _statusMessage.value = "تم حفظ الرسالة على الجهاز."
        }
    }

    fun saveCompanionPhone(name: String, phone: String) {
        viewModelScope.launch {
            prefsRepository.saveCompanionPhone(name, phone)
            _statusMessage.value = "تم حفظ بيانات الاتصال محلياً."
        }
    }

    fun markUrgeResisted() {
        viewModelScope.launch {
            prefsRepository.incrementResistedUrges(1L)
            _statusMessage.value = "تم تسجيل إتمام التحدي في رصيدك."
        }
    }

    fun completeMandatoryWaqfa() {
        viewModelScope.launch {
            prefsRepository.completeMandatoryWaqfa()
            _statusMessage.value = "أتممت التهدئة بنجاح — عوداً آمناً."
        }
    }

    fun setWaqfaConsent(accepted: Boolean) {
        viewModelScope.launch {
            val snapshot = prefsRepository.getSnapshot()
            if (snapshot.isPairedAsProtectedDevice && !accepted) {
                _statusMessage.value = "إيقاف ميزة «وقفة» بعد الربط يتطلب موافقة المدير."
                return@launch
            }
            prefsRepository.setWaqfaConsent(accepted)
            _statusMessage.value = if (accepted) {
                "تم تسجيل موافقتك على ميزة «وقفة» — يمكنك الآن تفعيل الكيبورد من الإعدادات."
            } else {
                "تم إيقاف فحص «وقفة» في الكيبورد بناءً على رغبتك."
            }
        }
    }

    fun onStartBlockingAuthorized() {
        viewModelScope.launch {
            prefsRepository.clearVpnRefusal()
            prefsRepository.setBlockingDesiredLocal(true)
            val started = protectionGateway.startBlocking()
            _statusMessage.value = if (!started) {
                "يرجى منح صلاحية VPN من النظام لتشغيل الحجب."
            } else {
                "تم تشغيل الحجب عبر DNS العائلي (1.1.1.3 / 1.0.0.3)."
            }
        }
    }

    /**
     * When paired as a protected device, local user password authority is REVOKED:
     * only the offline PBKDF2 Manager Emergency Password is accepted.
     */
    fun verifyAndStopBlocking(passwordChars: CharArray): Boolean {
        val paired = localConfig.value.isPairedAsProtectedDevice
        // Solo mode: the wait must be over before the password is even considered.
        if (!paired && !stopGate.state().canConfirm) {
            passwordChars.fill('\u0000')
            return false
        }
        val valid = if (paired) {
            passwordManager.verifyEmergencyPassword(passwordChars)
        } else {
            passwordManager.verifyPassword(passwordChars)
        }
        if (valid) {
            stopGate.cancel()
            viewModelScope.launch {
                prefsRepository.setBlockingDesiredLocal(false)
                protectionGateway.stopBlocking()
                _statusMessage.value = if (paired) {
                    "تم إيقاف الحجب مؤقتاً بكلمة مرور الطوارئ للمدير."
                } else {
                    "تم إيقاف الحجب بعد التحقق من كلمة المرور المحلية."
                }
            }
        }
        return valid
    }

    fun verifyEmergencyPasswordOffline(passwordChars: CharArray): Boolean {
        return passwordManager.verifyEmergencyPassword(passwordChars)
    }

    fun setInitialPassword(newPassword: CharArray): Result<Unit> {
        if (localConfig.value.isPairedAsProtectedDevice) {
            newPassword.fill('\u0000')
            return Result.failure(IllegalStateException("صلاحية كلمة المرور المحلية مُلغاة بعد الربط؛ التحكم بيد المدير."))
        }
        val result = passwordManager.setPassword(newPassword)
        if (result.isSuccess) {
            _isPasswordSet.value = true
            _statusMessage.value = "تم حفظ كلمة المرور المحلية بنجاح (PBKDF2 + Salt)."
        }
        return result
    }

    fun changePassword(currentPassword: CharArray, newPassword: CharArray): Result<Unit> {
        if (localConfig.value.isPairedAsProtectedDevice) {
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
            return Result.failure(IllegalStateException("لا يمكن تغيير كلمة المرور المحلية بعد الربط."))
        }
        if (!passwordManager.verifyPassword(currentPassword)) {
            newPassword.fill('\u0000')
            return Result.failure(IllegalArgumentException("كلمة المرور الحالية غير صحيحة"))
        }
        val result = passwordManager.setPassword(newPassword)
        if (result.isSuccess) {
            _isPasswordSet.value = true
            _statusMessage.value = "تم تحديث كلمة المرور المحلية بنجاح."
        }
        return result
    }

    fun setInitialEmergencyPassword(newPassword: CharArray): Result<Unit> {
        if (passwordManager.isEmergencyPasswordSet()) {
            newPassword.fill('\u0000')
            return Result.failure(IllegalStateException("كلمة مرور الطوارئ معيّنة بالفعل."))
        }
        val result = passwordManager.setEmergencyPassword(newPassword)
        if (result.isSuccess) {
            _isEmergencyPasswordSet.value = true
            _statusMessage.value = "تم حفظ كلمة مرور الطوارئ للمدير بنجاح (تعمل بدون إنترنت)."
        }
        return result
    }

    fun changeEmergencyPassword(currentEmergency: CharArray, newEmergency: CharArray): Result<Unit> {
        if (!passwordManager.verifyEmergencyPassword(currentEmergency)) {
            newEmergency.fill('\u0000')
            return Result.failure(IllegalArgumentException("كلمة مرور الطوارئ الحالية غير صحيحة"))
        }
        val result = passwordManager.setEmergencyPassword(newEmergency)
        if (result.isSuccess) {
            _isEmergencyPasswordSet.value = true
            _statusMessage.value = "تم تحديث كلمة مرور الطوارئ للمدير بنجاح."
        }
        return result
    }

    fun getPasswordMetadata(): PasswordManager.PasswordHashMetadata? {
        return passwordManager.getMetadataSummary()
    }

    fun getEmergencyPasswordMetadata(): PasswordManager.PasswordHashMetadata? {
        return passwordManager.getEmergencyMetadataSummary()
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
