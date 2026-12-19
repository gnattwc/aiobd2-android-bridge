package dev.aiobd2.bridge

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class BridgeStatus(
    val serviceRunning: Boolean = false,
    val linkLabel: String? = null,
    val linkUp: Boolean = false,
    val clientAttached: Boolean = false,
    val port: Int = BridgeService.DEFAULT_PORT,
    val lastError: String? = null,
)

/** Single source of truth shared by the service (writer) and UI (reader). */
object BridgeState {
    private val _status = MutableStateFlow(BridgeStatus())
    val status: StateFlow<BridgeStatus> = _status.asStateFlow()

    fun update(transform: (BridgeStatus) -> BridgeStatus) = _status.update(transform)

    /** The service ended: back to idle, but keep the error so the user sees why. */
    fun serviceStopped() = _status.update { BridgeStatus(lastError = it.lastError) }

    fun reset() {
        _status.value = BridgeStatus()
    }
}
