package com.example.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Where a "cooling-off" request stands. */
sealed interface StopGateState {
    /** No delay is configured: the action only needs the password. */
    data object Open : StopGateState

    /** Nothing requested yet. */
    data object Idle : StopGateState

    /** Requested; the person has to wait [remainingMs] more. */
    data class Waiting(val remainingMs: Long) : StopGateState

    /** The wait is over; the action can be confirmed for the next [windowRemainingMs]. */
    data class Ready(val windowRemainingMs: Long) : StopGateState

    val canConfirm: Boolean get() = this is Open || this is Ready
}

/** A moment on the three clocks we look at. */
data class GateClock(val wallMs: Long, val elapsedMs: Long, val bootId: Int)

/** Pure rules of the cooling-off delay, so they can be unit-tested without Android. */
object StopDelayMath {
    const val DEFAULT_DELAY_MS = 24L * 60L * 60L * 1000L
    const val CONFIRM_WINDOW_MS = 60L * 60L * 1000L

    /**
     * Time passed since [request]. Within one boot the monotonic clock is used, because it
     * cannot be changed from Settings; after a reboot only the wall clock is left, and moving
     * it backwards counts as no time passing (so it can never shorten the wait).
     */
    fun elapsedSince(request: GateClock, now: GateClock): Long {
        val sameBoot = request.bootId != -1 && request.bootId == now.bootId && now.elapsedMs >= request.elapsedMs
        return if (sameBoot) now.elapsedMs - request.elapsedMs else (now.wallMs - request.wallMs).coerceAtLeast(0L)
    }

    /**
     * [currentDelayMs] is the setting now; [requestDelayMs] is the delay that applied when the
     * request was made, so lowering the setting later cannot shorten a wait already running.
     */
    fun evaluate(
        currentDelayMs: Long,
        request: GateClock?,
        requestDelayMs: Long,
        now: GateClock,
    ): StopGateState {
        if (currentDelayMs <= 0L) return StopGateState.Open
        if (request == null) return StopGateState.Idle
        val delay = maxOf(requestDelayMs, 0L)
        val elapsed = elapsedSince(request, now)
        return when {
            elapsed < delay -> StopGateState.Waiting(delay - elapsed)
            elapsed < delay + CONFIRM_WINDOW_MS -> StopGateState.Ready(delay + CONFIRM_WINDOW_MS - elapsed)
            else -> StopGateState.Idle
        }
    }
}

/**
 * A "cooling-off" gate: to do a risky action (stop blocking, release the lockdown) the person
 * first asks, waits, then confirms with the password within a window. Impulses pass; decisions stay.
 * One instance per action ([name]).
 */
class StopDelayGate(context: Context, name: String) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("sanad_gate_$name", Context.MODE_PRIVATE)

    fun delayMs(): Long = prefs.getLong(KEY_DELAY, StopDelayMath.DEFAULT_DELAY_MS)

    /** Always allowed to raise; lowering must be checked by the caller (see [canLowerDelay]). */
    fun setDelayMs(value: Long) {
        prefs.edit().putLong(KEY_DELAY, value.coerceAtLeast(0L)).commit()
    }

    fun state(): StopGateState = StopDelayMath.evaluate(
        currentDelayMs = delayMs(),
        request = readRequest(),
        requestDelayMs = prefs.getLong(KEY_REQUEST_DELAY, delayMs()),
        now = now(),
    )

    /** Starts the wait. Does nothing unless nothing is pending. */
    fun request(): Boolean {
        if (state() != StopGateState.Idle) return false
        val clock = now()
        return prefs.edit()
            .putLong(KEY_REQ_WALL, clock.wallMs)
            .putLong(KEY_REQ_ELAPSED, clock.elapsedMs)
            .putInt(KEY_REQ_BOOT, clock.bootId)
            .putLong(KEY_REQUEST_DELAY, delayMs())
            .putBoolean(KEY_HAS_REQUEST, true)
            .commit()
    }

    fun cancel() {
        prefs.edit()
            .remove(KEY_HAS_REQUEST).remove(KEY_REQ_WALL).remove(KEY_REQ_ELAPSED)
            .remove(KEY_REQ_BOOT).remove(KEY_REQUEST_DELAY)
            .commit()
    }

    /** True when the delay may be shortened: only while the action itself is allowed right now. */
    fun canLowerDelay(): Boolean = state().canConfirm

    private fun readRequest(): GateClock? {
        if (!prefs.getBoolean(KEY_HAS_REQUEST, false)) return null
        return GateClock(
            wallMs = prefs.getLong(KEY_REQ_WALL, 0L),
            elapsedMs = prefs.getLong(KEY_REQ_ELAPSED, 0L),
            bootId = prefs.getInt(KEY_REQ_BOOT, -1),
        )
    }

    private fun now(): GateClock = GateClock(
        wallMs = System.currentTimeMillis(),
        elapsedMs = SystemClock.elapsedRealtime(),
        bootId = runCatching {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1),
    )

    companion object {
        private const val KEY_DELAY = "delay_ms"
        private const val KEY_HAS_REQUEST = "has_request"
        private const val KEY_REQ_WALL = "req_wall"
        private const val KEY_REQ_ELAPSED = "req_elapsed"
        private const val KEY_REQ_BOOT = "req_boot"
        private const val KEY_REQUEST_DELAY = "req_delay"

        /** Presets offered in the UI: 0 = no wait. */
        val PRESETS_MS = listOf(
            0L,
            15L * 60_000L,
            60L * 60_000L,
            6L * 60L * 60_000L,
            24L * 60L * 60_000L,
        )

        fun label(ms: Long): String = when {
            ms <= 0L -> "بدون انتظار"
            ms < 60L * 60_000L -> "${ms / 60_000L} دقيقة"
            ms == 60L * 60_000L -> "ساعة"
            ms % (60L * 60_000L) == 0L -> "${ms / (60L * 60_000L)} ساعات"
            else -> "${ms / 60_000L} دقيقة"
        }
    }
}
