package com.frmewtwo.bloom.engine

/**
 * Pure Kotlin noise filter and asymmetric debounce state machine for foreground app detection.
 *
 * - Real App -> Real App: 100 ms debounce
 * - Real App -> Launcher/Recents: configurable grace hold (default 2,000 ms)
 */
class AppDebounceMachine(
    val appSwitchDebounceMs: Long = 100L,
    @Volatile var launcherGraceHoldMs: Long = 2_000L,
) {
    data class PendingTransition(
        val targetPackage: String?,
        val dueAtMs: Long,
        val isLauncherGrace: Boolean,
    )

    @Volatile
    var committedPackage: String? = null
        private set

    @Volatile
    var pending: PendingTransition? = null
        private set

    @Synchronized
    fun onCandidate(
        packageName: String?,
        nowMs: Long,
        ignoredPackages: Set<String>,
        launcherPackages: Set<String>,
    ): PendingTransition? {
        if (packageName.isNullOrBlank()) return pending
        if (packageName in ignoredPackages) {
            return pending
        }
        val isLauncher = packageName in launcherPackages
        val target = if (isLauncher) null else packageName

        if (target == committedPackage) {
            pending = null
            return null
        }

        if (pending?.targetPackage == target && pending?.isLauncherGrace == isLauncher) return pending

        val delayMs = if (isLauncher) launcherGraceHoldMs else appSwitchDebounceMs
        val next = PendingTransition(
            targetPackage = target,
            dueAtMs = nowMs + delayMs,
            isLauncherGrace = isLauncher,
        )
        pending = next
        return next
    }

    /**
     * Commits pending transition if its due time has passed. Returns true if committedPackage changed.
     */
    @Synchronized
    fun tick(nowMs: Long): Boolean {
        val current = pending ?: return false
        if (nowMs < current.dueAtMs) return false
        pending = null
        if (current.targetPackage == committedPackage) return false
        committedPackage = current.targetPackage
        return true
    }

    @Synchronized
    fun clear() {
        committedPackage = null
        pending = null
    }
}
