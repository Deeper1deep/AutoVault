package com.deeper.autovault.security

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide lock state; a new process always starts locked. */
object AppLock {
    private val state = MutableStateFlow(true)
    val locked = state.asStateFlow()
    private var backgroundedAt: Long? = null

    fun unlock() {
        state.value = false
        backgroundedAt = null
    }

    fun lock() {
        state.value = true
    }

    fun onBackground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        if (LockRules.shouldLock(backgroundedAt, SystemClock.elapsedRealtime())) lock()
        backgroundedAt = null
    }
}
