package com.example.policy

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.UserManager
import android.util.Log

/**
 * Applies and releases the "strong protection" layer that only a Device Owner can enforce:
 * blocking uninstall, pinning Sanad as the always-on VPN, and locking the phone settings
 * that would let someone bypass the DNS filter.
 *
 * Design rules:
 *  - Nothing is applied automatically when the app becomes Device Owner. The person must
 *    explicitly enable it from the in-app card, and only after an emergency password exists
 *    (the emergency password is the only way back out).
 *  - Every step is independent and wrapped in try/catch: one unsupported policy on a given
 *    Android version / OEM must not stop the others. [status] reads the real system state,
 *    never a remembered flag, so the UI shows what is actually enforced.
 *  - Nothing here touches telephony, so emergency calls are not affected.
 *
 * NOT TESTED ON A DEVICE. See docs/DEVICE_OWNER_SETUP.md for the test plan.
 */
object DevicePolicyController {

    private const val TAG = "DevicePolicyController"
    private const val PREFS_NAME = "sanad_policy"
    private const val KEY_LOCKDOWN_REQUESTED = "lockdown_requested"
    private const val KEY_RELEASE_FAILURES = "release_failures"
    private const val KEY_RELEASE_LOCKED_UNTIL = "release_locked_until"

    /** Wrong emergency-password tries allowed before the release dialog starts locking out. */
    private const val FREE_RELEASE_ATTEMPTS = 3
    private const val BASE_LOCKOUT_MILLIS = 5 * 60_000L
    private const val MAX_LOCKOUT_MILLIS = 24 * 60 * 60_000L

    /**
     * If true, the network is cut whenever the VPN is down (strongest guarantee, but a bug in
     * the VPN service would leave the phone without internet). Kept false until the release
     * path and the VPN service have been verified on a test device.
     */
    private const val ALWAYS_ON_LOCKDOWN = false

    /**
     * If true, USB debugging is disabled so `adb` cannot be used to bypass the restrictions.
     * Kept false while testing, because it also removes your own ability to use adb.
     */
    private const val BLOCK_DEBUGGING_FEATURES = false

    private const val USER_CONTROL_MIN_SDK = 30
    private const val USER_CONTROL_LABEL = "منع إيقاف سَنَد إجبارياً أو مسح بياناته من الإعدادات (سَنَد فقط)"

    data class PolicyLine(
        val label: String,
        val active: Boolean,
        val supported: Boolean = true,
        val note: String? = null,
    )

    data class LockdownStatus(
        val isDeviceOwner: Boolean,
        val lockdownRequested: Boolean,
        val lines: List<PolicyLine>,
    ) {
        /** True only when Device Owner, the person asked for it, and every supported line is enforced. */
        val fullyActive: Boolean
            get() = isDeviceOwner && lockdownRequested &&
                lines.filter { it.supported }.let { supported ->
                    supported.isNotEmpty() && supported.all { it.active }
                }
    }

    private data class RestrictionSpec(
        val key: String,
        val label: String,
        val minSdk: Int,
    )

    private val restrictions: List<RestrictionSpec> = buildList {
        add(RestrictionSpec(UserManager.DISALLOW_CONFIG_VPN, "منع تعديل أو فصل الـ VPN من إعدادات الموبايل", 24))
        add(RestrictionSpec(UserManager.DISALLOW_CONFIG_PRIVATE_DNS, "منع تغيير Private DNS", 29))
        add(RestrictionSpec(UserManager.DISALLOW_FACTORY_RESET, "منع إعادة ضبط المصنع من الإعدادات", 24))
        add(RestrictionSpec(UserManager.DISALLOW_SAFE_BOOT, "منع الإقلاع في الوضع الآمن", 24))
        add(RestrictionSpec(UserManager.DISALLOW_ADD_USER, "منع إضافة مستخدمين جدد (لتفادي تجاوز الحجب)", 24))
        add(RestrictionSpec(UserManager.DISALLOW_USER_SWITCH, "منع التبديل بين المستخدمين", 28))
        if (BLOCK_DEBUGGING_FEATURES) {
            add(RestrictionSpec(UserManager.DISALLOW_DEBUGGING_FEATURES, "منع تصحيح USB (adb)", 24))
        }
    }

    /** Always cleared on release, even if [BLOCK_DEBUGGING_FEATURES] was flipped between builds. */
    private val keysClearedOnRelease: List<String> =
        (restrictions.map { it.key } + UserManager.DISALLOW_DEBUGGING_FEATURES).distinct()

    fun adminComponent(context: Context): ComponentName =
        ComponentName(context.applicationContext, SanadDeviceAdminReceiver::class.java)

    /** The exact command the person runs from a computer (phone must have no accounts / one user). */
    fun adbProvisioningCommand(context: Context): String =
        "adb shell dpm set-device-owner ${context.packageName}/${SanadDeviceAdminReceiver::class.java.name}"

    /** Human-readable list of everything that will be enforced on this Android version. */
    fun plannedPolicyLabels(): List<String> = buildList {
        add("منع حذف التطبيق")
        add("تثبيت سَنَد كـ VPN دائم (Always-on) ومنع تغييره")
        if (Build.VERSION.SDK_INT >= USER_CONTROL_MIN_SDK) add(USER_CONTROL_LABEL)
        restrictions.filter { Build.VERSION.SDK_INT >= it.minSdk }.forEach { add(it.label) }
    }

    fun isDeviceOwner(context: Context): Boolean =
        dpm(context)?.isDeviceOwnerApp(context.packageName) == true

    fun isLockdownRequested(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOCKDOWN_REQUESTED, false)

    /** True when the person enabled the lockdown and this app is actually Device Owner. */
    fun isLockdownActive(context: Context): Boolean =
        isLockdownRequested(context) && isDeviceOwner(context)

    /**
     * Brute-force guard for the release dialog. After [FREE_RELEASE_ATTEMPTS] wrong tries the
     * dialog is locked for 5 minutes, doubling on each further failure, capped at 24 hours.
     * Limit: it uses the wall clock, so it is only as strong as the phone's date/time setting.
     */
    fun releaseLockoutRemainingMillis(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long {
        val until = prefs(context).getLong(KEY_RELEASE_LOCKED_UNTIL, 0L)
        return (until - nowMillis).coerceAtLeast(0L)
    }

    fun recordReleaseFailure(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val prefs = prefs(context)
        val failures = prefs.getInt(KEY_RELEASE_FAILURES, 0) + 1
        val editor = prefs.edit().putInt(KEY_RELEASE_FAILURES, failures)
        if (failures >= FREE_RELEASE_ATTEMPTS) {
            val exponent = (failures - FREE_RELEASE_ATTEMPTS).coerceAtMost(16)
            val lockout = (BASE_LOCKOUT_MILLIS shl exponent).coerceAtMost(MAX_LOCKOUT_MILLIS)
            editor.putLong(KEY_RELEASE_LOCKED_UNTIL, nowMillis + lockout)
        }
        editor.apply()
    }

    fun recordReleaseSuccess(context: Context) {
        prefs(context).edit()
            .remove(KEY_RELEASE_FAILURES)
            .remove(KEY_RELEASE_LOCKED_UNTIL)
            .apply()
    }

    /** Called when the admin is removed by the system, so a stale "requested" flag cannot linger. */
    fun clearLockdownFlag(context: Context) {
        prefs(context).edit().putBoolean(KEY_LOCKDOWN_REQUESTED, false).apply()
    }

    /**
     * Turns the lockdown on. Refuses unless this app is Device Owner and an emergency password
     * already exists, otherwise the person could lock themselves in with no way out.
     */
    fun enableLockdown(context: Context, isEmergencyPasswordSet: Boolean): Result<LockdownStatus> {
        if (!isDeviceOwner(context)) {
            return Result.failure(
                IllegalStateException("التطبيق ليس Device Owner بعد. نفّذ أمر التفعيل من الكمبيوتر أولاً."),
            )
        }
        if (!isEmergencyPasswordSet) {
            return Result.failure(
                IllegalStateException("عيّن كلمة مرور الطوارئ أولاً؛ هي طريقة الفك الوحيدة."),
            )
        }
        prefs(context).edit().putBoolean(KEY_LOCKDOWN_REQUESTED, true).apply()
        applyPolicies(context)
        return Result.success(status(context))
    }

    /** Idempotent re-apply used on app start, boot and app update. Does nothing unless enabled. */
    fun reapplyIfRequested(context: Context) {
        if (isLockdownActive(context)) {
            applyPolicies(context)
        }
    }

    /**
     * Removes every restriction and then gives up Device Owner, so the app can be uninstalled
     * normally afterwards. The caller must have verified the emergency password first.
     */
    @Suppress("DEPRECATION")
    fun releaseAll(context: Context): Result<Unit> {
        clearLockdownFlag(context)
        val dpm = dpm(context) ?: return Result.success(Unit)
        val pkg = context.packageName
        if (!dpm.isDeviceOwnerApp(pkg)) return Result.success(Unit)

        val admin = adminComponent(context)
        step("unblock uninstall") { dpm.setUninstallBlocked(admin, pkg, false) }
        step("clear always-on vpn") { dpm.setAlwaysOnVpnPackage(admin, null, false) }
        if (Build.VERSION.SDK_INT >= USER_CONTROL_MIN_SDK) {
            step("clear user-control block") { dpm.setUserControlDisabledPackages(admin, emptyList()) }
        }
        keysClearedOnRelease.forEach { key ->
            step("clear restriction $key") { dpm.clearUserRestriction(admin, key) }
        }
        step("clear device owner") { dpm.clearDeviceOwnerApp(pkg) }

        return if (dpm.isDeviceOwnerApp(pkg)) {
            Result.failure(IllegalStateException("تم فك القيود لكن تعذّر إنهاء وضع Device Owner. أعد المحاولة."))
        } else {
            Result.success(Unit)
        }
    }

    /** Reads the real enforced state from the system (not from any saved flag). */
    fun status(context: Context): LockdownStatus {
        val requested = isLockdownRequested(context)
        val dpm = dpm(context)
        val pkg = context.packageName
        val isOwner = dpm?.isDeviceOwnerApp(pkg) == true
        if (dpm == null || !isOwner) {
            return LockdownStatus(isDeviceOwner = isOwner, lockdownRequested = requested, lines = emptyList())
        }

        val admin = adminComponent(context)
        val userManager = context.getSystemService(UserManager::class.java)

        val lines = buildList {
            add(
                PolicyLine(
                    label = "منع حذف التطبيق",
                    active = runCatching { dpm.isUninstallBlocked(admin, pkg) }.getOrDefault(false),
                ),
            )
            add(
                PolicyLine(
                    label = "تثبيت سَنَد كـ VPN دائم (Always-on)",
                    active = runCatching { dpm.getAlwaysOnVpnPackage(admin) == pkg }.getOrDefault(false),
                ),
            )
            val userControlSupported = Build.VERSION.SDK_INT >= USER_CONTROL_MIN_SDK
            add(
                PolicyLine(
                    label = USER_CONTROL_LABEL,
                    active = userControlSupported && runCatching {
                        dpm.getUserControlDisabledPackages(admin).contains(pkg)
                    }.getOrDefault(false),
                    supported = userControlSupported,
                    note = if (userControlSupported) null else "غير مدعوم في هذا الإصدار من أندرويد",
                ),
            )
            restrictions.forEach { spec ->
                val supported = Build.VERSION.SDK_INT >= spec.minSdk
                add(
                    PolicyLine(
                        label = spec.label,
                        active = supported && runCatching { userManager?.hasUserRestriction(spec.key) == true }
                            .getOrDefault(false),
                        supported = supported,
                        note = if (supported) null else "غير مدعوم في هذا الإصدار من أندرويد",
                    ),
                )
            }
        }
        return LockdownStatus(isDeviceOwner = true, lockdownRequested = requested, lines = lines)
    }

    private fun applyPolicies(context: Context) {
        val dpm = dpm(context) ?: return
        val pkg = context.packageName
        if (!dpm.isDeviceOwnerApp(pkg)) return
        val admin = adminComponent(context)

        step("block uninstall") { dpm.setUninstallBlocked(admin, pkg, true) }
        step("always-on vpn") { dpm.setAlwaysOnVpnPackage(admin, pkg, ALWAYS_ON_LOCKDOWN) }
        if (Build.VERSION.SDK_INT >= USER_CONTROL_MIN_SDK) {
            step("user-control block") { dpm.setUserControlDisabledPackages(admin, listOf(pkg)) }
        }
        restrictions
            .filter { Build.VERSION.SDK_INT >= it.minSdk }
            .forEach { spec ->
                step("restriction ${spec.key}") { dpm.addUserRestriction(admin, spec.key) }
            }
    }

    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "Policy step '$name' failed: ${e.message}", e)
        }
    }

    private fun dpm(context: Context): DevicePolicyManager? =
        context.getSystemService(DevicePolicyManager::class.java)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
