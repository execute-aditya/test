package com.waysync.app.core.network

import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Interceptor

@Singleton
class NetworkStatusTracker @Inject constructor() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inFlight = AtomicInteger(0)
    private var slowJob: Job? = null

    private val _isSlowLoading = MutableStateFlow(false)
    val isSlowLoading: StateFlow<Boolean> = _isSlowLoading.asStateFlow()

    fun onRequestStart() {
        if (inFlight.incrementAndGet() == 1) {
            slowJob?.cancel()
            slowJob = scope.launch {
                delay(SLOW_THRESHOLD_MS)
                if (inFlight.get() > 0) {
                    _isSlowLoading.value = true
                }
            }
        }
    }

    fun onRequestEnd() {
        val remaining = inFlight.decrementAndGet().coerceAtLeast(0)
        if (remaining == 0) {
            slowJob?.cancel()
            slowJob = null
            _isSlowLoading.value = false
        }
    }

    fun interceptor(): Interceptor = Interceptor { chain ->
        onRequestStart()
        try {
            chain.proceed(chain.request())
        } finally {
            onRequestEnd()
        }
    }

    companion object {
        const val SLOW_THRESHOLD_MS = 2_500L
    }
}
