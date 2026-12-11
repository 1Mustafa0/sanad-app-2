package com.example.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PairingStatus(val wireValue: String) {
    PENDING("PENDING"),
    CLAIMED("CLAIMED"),
    REVOKED("REVOKED");

    companion object {
        fun fromWire(raw: String?): PairingStatus {
            return entries.firstOrNull { it.wireValue == raw } ?: PENDING
        }
    }
}

enum class RemoteCommand(val wireValue: String) {
    NONE("NONE"),
    START("START"),
    STOP("STOP");

    companion object {
        fun fromWire(raw: String?): RemoteCommand {
            return entries.firstOrNull { it.wireValue == raw } ?: NONE
        }
    }
}

enum class CommandExecutionResult(val wireValue: String) {
    IDLE("IDLE"),
    APPLIED_ACTIVE("APPLIED_ACTIVE"),
    APPLIED_STOPPED("APPLIED_STOPPED"),
    NEEDS_VPN_PERMISSION("NEEDS_VPN_PERMISSION"),
    FAILED("FAILED");

    companion object {
        fun fromWire(raw: String?): CommandExecutionResult {
            return entries.firstOrNull { it.wireValue == raw } ?: IDLE
        }
    }
}

@Keep
@IgnoreExtraProperties
data class PairingCode(
    @DocumentId val id: String = "",
    /** The phone being protected (its Firebase uid and local device id): the code's creator. */
    val deviceUid: String = "",
    val deviceId: String = "",
    val deviceLabel: String = "",
    val status: String = PairingStatus.PENDING.wireValue,
    /** Filled when a friend claims the code and becomes the manager. */
    val claimedByUid: String? = null,
    val claimedByName: String? = null,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedStatus(): PairingStatus = PairingStatus.fromWire(status)

    fun isExpiredNow(): Boolean {
        val exp = expiresAt ?: return true
        return exp.toDate().time <= System.currentTimeMillis()
    }
}

@Keep
@IgnoreExtraProperties
data class ManagedDevice(
    @DocumentId val id: String = "",
    val managerUid: String = "",
    val deviceUid: String = "",
    val deviceName: String = "",
    val pairingCode: String = "",
    val consentApproved: Boolean = false,
    val desiredBlocking: Boolean = false,
    val pendingCommand: String = RemoteCommand.NONE.wireValue,
    val commandSeq: Long = 0L,
    val executedCommandSeq: Long = 0L,
    val lastCommandResult: String = CommandExecutionResult.IDLE.wireValue,
    val lastCommandError: String? = null,
    val blockingActive: Boolean = false,
    val alwaysOnEnabled: Boolean = false,
    val blockedQueriesCount: Long = 0L,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun parsedCommand(): RemoteCommand = RemoteCommand.fromWire(pendingCommand)
    fun parsedResult(): CommandExecutionResult = CommandExecutionResult.fromWire(lastCommandResult)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
