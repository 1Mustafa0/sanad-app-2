package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.familyBlockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "familyblock_settings"
)

enum class AppRole(val wireValue: String) {
    PROTECTED_DEVICE("PROTECTED_DEVICE"),
    MANAGER("MANAGER");

    companion object {
        fun fromWire(value: String?): AppRole {
            return entries.firstOrNull { it.wireValue == value } ?: PROTECTED_DEVICE
        }
    }
}

enum class SanadPath(
    val wireValue: String,
    val titleAr: String,
    val subtitleAr: String,
) {
    RECOVERY_PERSONAL(
        wireValue = "RECOVERY_PERSONAL",
        titleAr = "المسار الموحّد (تعافي شخصي وإدارة عن بُعد)",
        subtitleAr = "حماية وتهدئة فردية على جهازك مع إمكانية متابعة الأجهزة المرتبطة أو الاستعانة بصديق رحلة عن بُعد.",
    ),
    PARENTAL_CHILD(
        wireValue = "PARENTAL_CHILD",
        titleAr = "رقابة أبوية على هذا الجهاز",
        subtitleAr = "جهاز الابن أو الأسرة تحت متابعة شفافة وموافقة معلنة من ولي الأمر.",
    ),
    MANAGER_PARTNER(
        wireValue = "MANAGER_PARTNER",
        titleAr = "جهاز صديق / صديقة الرحلة (المدير)",
        subtitleAr = "صديق موثوق أو صديقة موثوقة أو ولي أمر يتابع الأجهزة المرتبطة ويوافق على طلبات الفتح.",
    );

    companion object {
        fun fromWire(value: String?): SanadPath {
            return entries.firstOrNull { it.wireValue == value } ?: RECOVERY_PERSONAL
        }
    }
}

data class LocalAppConfig(
    val deviceId: String,
    val appRole: AppRole,
    val blockingDesiredLocal: Boolean,
    val pairedDeviceDocId: String?,
    val pairedManagerUid: String?,
    val pairedManagerName: String?,
    val pairedDeviceName: String?,
    val blockedQueriesCount: Long,
    val lastExecutedCommandSeq: Long,
    val activeManagerPairingCode: String? = null,
    val onboardingCompleted: Boolean = false,
    val sanadPath: SanadPath = SanadPath.RECOVERY_PERSONAL,
    val selfHelpNote: String = "",
    val companionPhoneName: String = "",
    val companionPhoneNumber: String = "",
    val resistedUrgesCount: Long = 0L,
    val mandatoryWaqfaActive: Boolean = false,
    val mandatoryWaqfaTriggeredAtMs: Long = 0L,
    val waqfaConsentAccepted: Boolean = false,
    val waqfaConsentAtMs: Long = 0L,
    val startupPermissionsReviewed: Boolean = false,
    val notificationsRefused: Boolean = false,
    val vpnRefused: Boolean = false,
    val waqfaRefused: Boolean = false,
    val dailyDnsStats: List<DailyDnsStat> = emptyList(),
) {
    val isPairedAsProtectedDevice: Boolean
        get() = !pairedDeviceDocId.isNullOrBlank() && !pairedManagerUid.isNullOrBlank()
}

class LocalPrefsRepository(private val context: Context) {

    private val dataStore = context.applicationContext.familyBlockDataStore

    val configFlow: Flow<LocalAppConfig> = dataStore.data.map { prefs ->
        val existingId = prefs[KEY_DEVICE_ID]
        LocalAppConfig(
            deviceId = existingId ?: "",
            appRole = AppRole.fromWire(prefs[KEY_APP_ROLE]),
            blockingDesiredLocal = prefs[KEY_BLOCKING_DESIRED] ?: false,
            pairedDeviceDocId = prefs[KEY_PAIRED_DEVICE_DOC_ID],
            pairedManagerUid = prefs[KEY_PAIRED_MANAGER_UID],
            pairedManagerName = prefs[KEY_PAIRED_MANAGER_NAME],
            pairedDeviceName = prefs[KEY_PAIRED_DEVICE_NAME],
            blockedQueriesCount = prefs[KEY_BLOCKED_COUNT] ?: 0L,
            lastExecutedCommandSeq = prefs[KEY_LAST_EXECUTED_SEQ] ?: 0L,
            activeManagerPairingCode = prefs[KEY_ACTIVE_MANAGER_PAIRING_CODE],
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            sanadPath = SanadPath.fromWire(prefs[KEY_SANAD_PATH]),
            selfHelpNote = prefs[KEY_SELF_HELP_NOTE] ?: "",
            companionPhoneName = prefs[KEY_COMPANION_PHONE_NAME] ?: "",
            companionPhoneNumber = prefs[KEY_COMPANION_PHONE_NUMBER] ?: "",
            resistedUrgesCount = prefs[KEY_RESISTED_URGES_COUNT] ?: 0L,
            mandatoryWaqfaActive = prefs[KEY_MANDATORY_WAQFA_ACTIVE] ?: false,
            mandatoryWaqfaTriggeredAtMs = prefs[KEY_MANDATORY_WAQFA_AT_MS] ?: 0L,
            waqfaConsentAccepted = prefs[KEY_WAQFA_CONSENT_ACCEPTED] ?: false,
            waqfaConsentAtMs = prefs[KEY_WAQFA_CONSENT_AT_MS] ?: 0L,
            startupPermissionsReviewed = prefs[KEY_STARTUP_PERMS_REVIEWED] ?: false,
            notificationsRefused = prefs[KEY_NOTIFICATIONS_REFUSED] ?: false,
            vpnRefused = prefs[KEY_VPN_REFUSED] ?: false,
            waqfaRefused = prefs[KEY_WAQFA_REFUSED] ?: false,
            dailyDnsStats = DailyDnsStatsHelper.buildLast7Days(prefs[KEY_DAILY_DNS_STATS].orEmpty()),
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = dataStore.data.first()[KEY_DEVICE_ID]
        if (!current.isNullOrBlank()) return current
        val generated = "dev_" + UUID.randomUUID().toString().replace("-", "").take(20)
        dataStore.edit { prefs ->
            prefs[KEY_DEVICE_ID] = generated
        }
        return generated
    }

    suspend fun getSnapshot(): LocalAppConfig {
        val id = getOrCreateDeviceId()
        return configFlow.first().copy(deviceId = id)
    }

    suspend fun setOnboardingPath(path: SanadPath) {
        val defaultRole = if (path == SanadPath.MANAGER_PARTNER) {
            AppRole.MANAGER
        } else {
            AppRole.PROTECTED_DEVICE
        }
        dataStore.edit { prefs ->
            prefs[KEY_SANAD_PATH] = path.wireValue
            prefs[KEY_APP_ROLE] = defaultRole.wireValue
            prefs[KEY_ONBOARDING_COMPLETED] = true
        }
    }

    suspend fun completeOnboardingWithPermissions(
        path: SanadPath,
        notificationsRefused: Boolean,
        vpnRefused: Boolean,
        waqfaRefused: Boolean,
        waqfaConsentAccepted: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val defaultRole = if (path == SanadPath.MANAGER_PARTNER) {
            AppRole.MANAGER
        } else {
            AppRole.PROTECTED_DEVICE
        }
        dataStore.edit { prefs ->
            prefs[KEY_SANAD_PATH] = path.wireValue
            prefs[KEY_APP_ROLE] = defaultRole.wireValue
            prefs[KEY_ONBOARDING_COMPLETED] = true
            prefs[KEY_STARTUP_PERMS_REVIEWED] = true
            prefs[KEY_NOTIFICATIONS_REFUSED] = notificationsRefused
            prefs[KEY_VPN_REFUSED] = vpnRefused
            prefs[KEY_WAQFA_REFUSED] = waqfaRefused
            prefs[KEY_WAQFA_CONSENT_ACCEPTED] = waqfaConsentAccepted
            if (waqfaConsentAccepted) {
                prefs[KEY_WAQFA_CONSENT_AT_MS] = nowMs
            } else {
                prefs[KEY_MANDATORY_WAQFA_ACTIVE] = false
                prefs.remove(KEY_WAQFA_CONSENT_AT_MS)
            }
        }
    }

    suspend fun clearVpnRefusal() {
        dataStore.edit { prefs ->
            prefs[KEY_VPN_REFUSED] = false
        }
    }

    suspend fun clearNotificationsRefusal() {
        dataStore.edit { prefs ->
            prefs[KEY_NOTIFICATIONS_REFUSED] = false
        }
    }

    suspend fun reopenOnboarding() {
        dataStore.edit { prefs ->
            prefs[KEY_ONBOARDING_COMPLETED] = false
        }
    }

    suspend fun setAppRole(role: AppRole) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_ROLE] = role.wireValue
        }
    }

    suspend fun setBlockingDesiredLocal(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BLOCKING_DESIRED] = enabled
        }
    }

    suspend fun setActiveManagerPairingCode(code: String?) {
        dataStore.edit { prefs ->
            if (code.isNullOrBlank()) {
                prefs.remove(KEY_ACTIVE_MANAGER_PAIRING_CODE)
            } else {
                prefs[KEY_ACTIVE_MANAGER_PAIRING_CODE] = code
            }
        }
    }

    suspend fun savePairingState(
        deviceDocId: String,
        managerUid: String,
        managerName: String,
        deviceName: String,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_PAIRED_DEVICE_DOC_ID] = deviceDocId
            prefs[KEY_PAIRED_MANAGER_UID] = managerUid
            prefs[KEY_PAIRED_MANAGER_NAME] = managerName
            prefs[KEY_PAIRED_DEVICE_NAME] = deviceName
            prefs[KEY_LAST_EXECUTED_SEQ] = 0L
        }
    }

    suspend fun clearPairingState() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PAIRED_DEVICE_DOC_ID)
            prefs.remove(KEY_PAIRED_MANAGER_UID)
            prefs.remove(KEY_PAIRED_MANAGER_NAME)
            prefs.remove(KEY_PAIRED_DEVICE_NAME)
            prefs[KEY_LAST_EXECUTED_SEQ] = 0L
        }
    }

    suspend fun setLastExecutedCommandSeq(seq: Long) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_EXECUTED_SEQ] = seq
        }
    }

    suspend fun incrementBlockedCount(delta: Long = 1L) {
        if (delta <= 0L) return
        recordDnsStats(totalDelta = delta, blockedDelta = delta)
    }

    suspend fun recordDnsStats(
        totalDelta: Long,
        blockedDelta: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val safeBlocked = blockedDelta.coerceAtLeast(0L)
        val safeTotal = maxOf(totalDelta.coerceAtLeast(0L), safeBlocked)
        if (safeTotal <= 0L && safeBlocked <= 0L) return

        val dateKey = DailyDnsStatsHelper.formatDateKey(nowMs)
        dataStore.edit { prefs ->
            if (safeBlocked > 0L) {
                val current = prefs[KEY_BLOCKED_COUNT] ?: 0L
                prefs[KEY_BLOCKED_COUNT] = current + safeBlocked
            }
            val currentWire = prefs[KEY_DAILY_DNS_STATS].orEmpty()
            prefs[KEY_DAILY_DNS_STATS] = DailyDnsStatsHelper.mergeDailyDelta(
                rawWire = currentWire,
                dateKey = dateKey,
                totalDelta = safeTotal,
                blockedDelta = safeBlocked,
                referenceTimeMs = nowMs,
            )
        }
    }

    suspend fun saveSelfHelpNote(note: String) {
        val clean = note.trim().take(1000)
        dataStore.edit { prefs ->
            prefs[KEY_SELF_HELP_NOTE] = clean
        }
    }

    suspend fun saveCompanionPhone(name: String, phone: String) {
        val cleanName = name.trim().take(60)
        val cleanPhone = phone.trim().take(24)
        dataStore.edit { prefs ->
            prefs[KEY_COMPANION_PHONE_NAME] = cleanName
            prefs[KEY_COMPANION_PHONE_NUMBER] = cleanPhone
        }
    }

    suspend fun incrementResistedUrges(delta: Long = 1L) {
        if (delta <= 0L) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_RESISTED_URGES_COUNT] ?: 0L
            prefs[KEY_RESISTED_URGES_COUNT] = current + delta
        }
    }

    suspend fun activateMandatoryWaqfa(nowMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[KEY_MANDATORY_WAQFA_ACTIVE] = true
            prefs[KEY_MANDATORY_WAQFA_AT_MS] = nowMs
        }
    }

    suspend fun completeMandatoryWaqfa() {
        dataStore.edit { prefs ->
            prefs[KEY_MANDATORY_WAQFA_ACTIVE] = false
            val current = prefs[KEY_RESISTED_URGES_COUNT] ?: 0L
            prefs[KEY_RESISTED_URGES_COUNT] = current + 1L
        }
    }

    suspend fun setWaqfaConsent(accepted: Boolean, nowMs: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[KEY_WAQFA_CONSENT_ACCEPTED] = accepted
            prefs[KEY_WAQFA_REFUSED] = !accepted
            if (accepted) {
                prefs[KEY_WAQFA_CONSENT_AT_MS] = nowMs
            } else {
                prefs[KEY_MANDATORY_WAQFA_ACTIVE] = false
                prefs.remove(KEY_WAQFA_CONSENT_AT_MS)
            }
        }
    }

    companion object {
        private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        private val KEY_APP_ROLE = stringPreferencesKey("app_role")
        private val KEY_BLOCKING_DESIRED = booleanPreferencesKey("blocking_desired")
        private val KEY_PAIRED_DEVICE_DOC_ID = stringPreferencesKey("paired_device_doc_id")
        private val KEY_PAIRED_MANAGER_UID = stringPreferencesKey("paired_manager_uid")
        private val KEY_PAIRED_MANAGER_NAME = stringPreferencesKey("paired_manager_name")
        private val KEY_PAIRED_DEVICE_NAME = stringPreferencesKey("paired_device_name")
        private val KEY_BLOCKED_COUNT = longPreferencesKey("blocked_queries_count")
        private val KEY_LAST_EXECUTED_SEQ = longPreferencesKey("last_executed_command_seq")
        private val KEY_ACTIVE_MANAGER_PAIRING_CODE = stringPreferencesKey("active_manager_pairing_code")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_SANAD_PATH = stringPreferencesKey("sanad_path")
        private val KEY_SELF_HELP_NOTE = stringPreferencesKey("self_help_note")
        private val KEY_COMPANION_PHONE_NAME = stringPreferencesKey("companion_phone_name")
        private val KEY_COMPANION_PHONE_NUMBER = stringPreferencesKey("companion_phone_number")
        private val KEY_RESISTED_URGES_COUNT = longPreferencesKey("resisted_urges_count")
        private val KEY_MANDATORY_WAQFA_ACTIVE = booleanPreferencesKey("mandatory_waqfa_active")
        private val KEY_MANDATORY_WAQFA_AT_MS = longPreferencesKey("mandatory_waqfa_triggered_at_ms")
        private val KEY_WAQFA_CONSENT_ACCEPTED = booleanPreferencesKey("waqfa_consent_accepted")
        private val KEY_WAQFA_CONSENT_AT_MS = longPreferencesKey("waqfa_consent_at_ms")
        private val KEY_STARTUP_PERMS_REVIEWED = booleanPreferencesKey("startup_permissions_reviewed")
        private val KEY_NOTIFICATIONS_REFUSED = booleanPreferencesKey("notifications_refused")
        private val KEY_VPN_REFUSED = booleanPreferencesKey("vpn_refused")
        private val KEY_WAQFA_REFUSED = booleanPreferencesKey("waqfa_refused")
        private val KEY_DAILY_DNS_STATS = stringPreferencesKey("daily_dns_stats")
    }
}
