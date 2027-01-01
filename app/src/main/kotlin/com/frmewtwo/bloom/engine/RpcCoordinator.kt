package com.frmewtwo.bloom.engine

import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.data.prefs.RpcMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Single strict source of truth for Bloom's active RPC mode.
 *
 * Implements Kizzy's clean mutually exclusive model:
 *  - NONE (stopped / cleared)
 *  - MEDIA (only MediaSource runs)
 *  - APPS (only AppSource runs)
 *  - CUSTOM (only CustomSource runs)
 *
 * Every mode transition is serialized by a Mutex:
 *  1. cancelAndJoin() previous producer job
 *  2. clearPresence() (bump generation + ClearRichPresence while RunCallbacks keeps pumping)
 *  3. If target == NONE, stay stopped
 *  4. Otherwise launch ONLY the selected producer
 */
object RpcCoordinator {
    private val switchMutex = Mutex()
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(ActiveRpcState())
    val state: StateFlow<ActiveRpcState> = _state.asStateFlow()

    fun updateState(transform: (ActiveRpcState) -> ActiveRpcState) {
        _state.value = transform(_state.value)
    }

    suspend fun switchMode(
        target: RpcMode,
        scope: CoroutineScope,
        onClearPresence: suspend (reason: String) -> Unit,
        onBeginGeneration: suspend () -> Long,
        onStartSource: (mode: RpcMode, generation: Long) -> Job,
    ) {
        switchMutex.withLock {
            // 1. Cancel and await previous mode producer completely
            activeJob?.cancelAndJoin()
            activeJob = null

            // 2. Always bump generation + clear unconditionally before starting the next mode
            onClearPresence(if (target == RpcMode.NONE) "mode_none" else "mode_switch_${target.name.lowercase()}")

            // 3. Stop cleanly when NONE
            if (target == RpcMode.NONE) {
                _state.value = _state.value.copy(
                    mode = RpcMode.NONE,
                    connectionState = BloomPresence.Idle,
                    isBroadcasting = false,
                    title = "Idle",
                    subtitle = "Choose Media, Apps, or Custom to go live",
                    largeImageUrl = "",
                    smallImageUrl = "",
                    startEpochSec = 0L,
                    endEpochSec = 0L,
                    sourcePackage = "",
                )
                return
            }

            // 4. Begin new generation and launch ONLY the requested source
            val gen = onBeginGeneration()
            _state.value = _state.value.copy(
                mode = target,
                generation = gen,
                isBroadcasting = true,
                connectionState = BloomPresence.Connected,
                title = "Starting ${target.label}…",
                subtitle = "Waiting for activity",
                largeImageUrl = "",
                smallImageUrl = "",
                startEpochSec = 0L,
                endEpochSec = 0L,
            )
            activeJob = onStartSource(target, gen)
        }
    }

    suspend fun stopAll(onClearPresence: suspend (reason: String) -> Unit) {
        switchMutex.withLock {
            activeJob?.cancelAndJoin()
            activeJob = null
            onClearPresence("stop_all")
            _state.value = _state.value.copy(
                mode = RpcMode.NONE,
                connectionState = BloomPresence.Idle,
                isBroadcasting = false,
                title = "Idle",
                subtitle = "Stopped",
                largeImageUrl = "",
                smallImageUrl = "",
                startEpochSec = 0L,
                endEpochSec = 0L,
                sourcePackage = "",
            )
        }
    }

    fun forceIdleUi(modeLabel: String = "Stopped") {
        _state.value = _state.value.copy(
            mode = RpcMode.NONE,
            connectionState = BloomPresence.Idle,
            isBroadcasting = false,
            title = "Idle",
            subtitle = modeLabel,
            largeImageUrl = "",
            smallImageUrl = "",
            startEpochSec = 0L,
            endEpochSec = 0L,
        )
    }
}
