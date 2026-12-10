package com.example.remote

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import java.security.SecureRandom
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RemoteControlRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val secureRandom = SecureRandom()

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
    }

    // ==================== Manager Operations ====================

    fun observeManagedDevices(managerUid: String): Flow<List<ManagedDevice>> = flow {
        require(managerUid.isNotBlank()) { "Manager UID must not be blank" }
        val path = COLLECTION_MANAGED_DEVICES
        emitAll(
            db.collection(COLLECTION_MANAGED_DEVICES)
                .whereEqualTo("managerUid", managerUid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ManagedDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ).sortedByDescending { it.lastSeenAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == managerUid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Observes a single pairing code document by exact ID (never lists the pairingCodes collection).
     */
    fun observePairingCode(code: String): Flow<PairingCode?> = flow {
        val cleanCode = code.trim().uppercase()
        require(cleanCode.matches(PAIRING_CODE_REGEX)) { "كود الربط غير صالح" }
        val uid = requireUserId()
        val path = "$COLLECTION_PAIRING_CODES/$cleanCode"
        emitAll(
            db.collection(COLLECTION_PAIRING_CODES).document(cleanCode)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        PairingCode::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createPairingCode(
        managerDisplayName: String,
        deviceLabel: String,
        ttlMinutes: Int = 10,
    ): Result<String> {
        val safeTtl = ttlMinutes.coerceIn(1, 10)
        val code = generateSecurePairingCode()
        val path = "$COLLECTION_PAIRING_CODES/$code"
        return try {
            val uid = requireUserId()
            val cleanManagerName = managerDisplayName.trim().ifBlank { "ولي الأمر" }.take(80)
            val cleanLabel = deviceLabel.trim().take(60)
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + safeTtl * 60_000L))

            val payload = mapOf(
                "managerUid" to uid,
                "managerDisplayName" to cleanManagerName,
                "deviceLabel" to cleanLabel,
                "status" to PairingStatus.PENDING.wireValue,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION_PAIRING_CODES).document(code).set(payload).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokePairingCode(code: String): Result<Unit> {
        val cleanCode = code.trim().uppercase()
        val path = "$COLLECTION_PAIRING_CODES/$cleanCode"
        return try {
            requireUserId()
            require(cleanCode.matches(PAIRING_CODE_REGEX)) { "كود الربط غير صالح" }
            db.collection(COLLECTION_PAIRING_CODES).document(cleanCode).update(
                mapOf(
                    "status" to PairingStatus.REVOKED.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendRemoteCommand(
        deviceId: String,
        desiredBlocking: Boolean,
        currentSeq: Long,
    ): Result<Unit> {
        val path = "$COLLECTION_MANAGED_DEVICES/$deviceId"
        return try {
            requireUserId()
            require(deviceId.matches(VALID_ID_REGEX)) { "معرّف الجهاز غير صالح" }
            val nextSeq = currentSeq + 1L
            val cmd = if (desiredBlocking) RemoteCommand.START else RemoteCommand.STOP
            db.collection(COLLECTION_MANAGED_DEVICES).document(deviceId).update(
                mapOf(
                    "desiredBlocking" to desiredBlocking,
                    "pendingCommand" to cmd.wireValue,
                    "commandSeq" to nextSeq,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeDevice(deviceId: String): Result<Unit> {
        val path = "$COLLECTION_MANAGED_DEVICES/$deviceId"
        return try {
            requireUserId()
            require(deviceId.matches(VALID_ID_REGEX)) { "معرّف الجهاز غير صالح" }
            db.collection(COLLECTION_MANAGED_DEVICES).document(deviceId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // ==================== Protected Device Operations ====================

    suspend fun lookupPendingPairingCode(rawCode: String): Result<PairingCode> {
        val cleanCode = rawCode.trim().uppercase().replace("-", "").replace(" ", "")
        val path = "$COLLECTION_PAIRING_CODES/$cleanCode"
        return try {
            requireUserId()
            if (!cleanCode.matches(PAIRING_CODE_REGEX)) {
                return Result.failure(IllegalArgumentException("صيغة كود الربط غير صحيحة (يجب أن يكون 10 إلى 12 رمزاً)"))
            }
            val snap = db.collection(COLLECTION_PAIRING_CODES).document(cleanCode).get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("كود الربط غير موجود أو منتهي الصلاحية"))
            }
            val parsed = snap.toObject(
                PairingCode::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: return Result.failure(IllegalStateException("تعذر قراءة بيانات كود الربط"))

            if (parsed.parsedStatus() != PairingStatus.PENDING) {
                return Result.failure(IllegalStateException("تم استخدام هذا الكود أو إلغاؤه مسبقاً"))
            }
            if (parsed.isExpiredNow()) {
                return Result.failure(IllegalStateException("انتهت صلاحية كود الربط. اطلب كوداً جديداً من ولي الأمر."))
            }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /** [blockedQueriesCount] is not uploaded: the schema field is always written as 0. */
    @Suppress("UNUSED_PARAMETER")
    suspend fun acceptPairingWithConsent(
        pairingCode: PairingCode,
        deviceId: String,
        deviceName: String,
        initialBlockingActive: Boolean,
        alwaysOnEnabled: Boolean,
        blockedQueriesCount: Long,
    ): Result<Unit> {
        val cleanCode = pairingCode.id.trim().uppercase()
        val path = "$COLLECTION_MANAGED_DEVICES/$deviceId"
        return try {
            val uid = requireUserId()
            require(cleanCode.matches(PAIRING_CODE_REGEX)) { "كود الربط غير صالح" }
            require(deviceId.matches(VALID_ID_REGEX)) { "معرّف الجهاز غير صالح" }
            val cleanName = deviceName.trim().ifBlank { "جهاز محمي" }.take(60)

            val codeRef = db.collection(COLLECTION_PAIRING_CODES).document(cleanCode)
            val deviceRef = db.collection(COLLECTION_MANAGED_DEVICES).document(deviceId)

            val batch = db.batch()
            batch.update(
                codeRef,
                mapOf(
                    "status" to PairingStatus.CLAIMED.wireValue,
                    "claimedByUid" to uid,
                    "claimedDeviceId" to deviceId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                deviceRef,
                mapOf(
                    "managerUid" to pairingCode.managerUid,
                    "deviceUid" to uid,
                    "deviceName" to cleanName,
                    "pairingCode" to cleanCode,
                    "consentApproved" to true,
                    "desiredBlocking" to initialBlockingActive,
                    "pendingCommand" to RemoteCommand.NONE.wireValue,
                    "commandSeq" to 0L,
                    "executedCommandSeq" to 0L,
                    "lastCommandResult" to CommandExecutionResult.IDLE.wireValue,
                    "blockingActive" to initialBlockingActive,
                    "alwaysOnEnabled" to alwaysOnEnabled,
                    // Privacy: the counters stay on the protected device. The schema still
                    // requires this field, so it is always written as 0 (never the real count).
                    "blockedQueriesCount" to 0L,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeDeviceDocument(deviceId: String): Flow<ManagedDevice?> = flow {
        require(deviceId.isNotBlank()) { "Device ID must not be blank" }
        val uid = requireUserId()
        val path = "$COLLECTION_MANAGED_DEVICES/$deviceId"
        emitAll(
            db.collection(COLLECTION_MANAGED_DEVICES).document(deviceId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(
                        ManagedDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    /**
     * [blockedQueriesCount] is kept only so existing callers keep compiling; it is deliberately
     * never uploaded (counters are private to the device owner).
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun reportDeviceTelemetry(
        deviceId: String,
        blockingActive: Boolean,
        alwaysOnEnabled: Boolean,
        executedCommandSeq: Long,
        result: CommandExecutionResult,
        errorDetail: String? = null,
        blockedQueriesCount: Long,
    ): Result<Unit> {
        val path = "$COLLECTION_MANAGED_DEVICES/$deviceId"
        return try {
            requireUserId()
            require(deviceId.matches(VALID_ID_REGEX)) { "معرّف الجهاز غير صالح" }
            val payload = mutableMapOf<String, Any>(
                "blockingActive" to blockingActive,
                "alwaysOnEnabled" to alwaysOnEnabled,
                "executedCommandSeq" to executedCommandSeq.coerceAtLeast(0L),
                "lastCommandResult" to result.wireValue,
                "lastCommandError" to if (!errorDetail.isNullOrBlank()) errorDetail.take(200) else FieldValue.delete(),
                // Privacy: `blockedQueriesCount` is intentionally NOT sent. The counters are
                // visible only to the person who owns the device, never to the manager.
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection(COLLECTION_MANAGED_DEVICES).document(deviceId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun generateSecurePairingCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(12) {
            repeat(12) {
                append(chars[secureRandom.nextInt(chars.length)])
            }
        }
    }

    companion object {
        const val COLLECTION_PAIRING_CODES = "pairingCodes"
        const val COLLECTION_MANAGED_DEVICES = "managedDevices"
        private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{4,128}$")
        private val PAIRING_CODE_REGEX = Regex("^[A-Z0-9]{10,32}$")
    }
}
