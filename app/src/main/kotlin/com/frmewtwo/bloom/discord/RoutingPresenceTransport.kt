package com.frmewtwo.bloom.discord

import com.frmewtwo.bloom.data.prefs.TransportMode

/**
 * Clean transport router behind `PresenceTransport`:
 *  - `AIDL_ONLY`: uses `DiscordIpcTransport` (Direct AIDL) exclusively.
 *  - `FALLBACK_ONLY`: uses `SocialSdkFallbackTransport` (Discord OAuth2) exclusively.
 *  - `AUTO`: tries Direct AIDL first; if bind/handshake fails and Discord OAuth2 is signed in,
 *    routes cleanly to Discord OAuth2 without touching detection/arbitration/artwork/UI.
 */
class RoutingPresenceTransport(
    val aidl: DiscordIpcTransport,
    val fallback: SocialSdkFallbackTransport,
) : PresenceTransport {

    @Volatile
    var transportMode: TransportMode = TransportMode.AUTO

    @Volatile
    var activeBackendName: String = "Direct AIDL (IDiscordRpcService)"
        private set

    @Volatile
    private var usingOAuth: Boolean = false

    private fun current(): PresenceTransport = when (transportMode) {
        TransportMode.AIDL_ONLY -> aidl
        TransportMode.FALLBACK_ONLY -> fallback
        TransportMode.AUTO -> if (usingOAuth && fallback.isSignedIn) fallback else aidl
    }

    override val isOpen: Boolean
        get() = current().isOpen

    override val isConnecting: Boolean
        get() = current().isConnecting

    override val hasPublishedActivity: Boolean
        get() = aidl.hasPublishedActivity || fallback.hasPublishedActivity

    override val connectedPackage: String
        get() = current().connectedPackage

    override val lastAckJson: String
        get() = current().lastAckJson

    override val lastAction: String
        get() = current().lastAction

    override val lastError: String
        get() = current().lastError

    override fun setStateListener(listener: (() -> Unit)?) {
        aidl.setStateListener(listener)
        fallback.setStateListener(listener)
    }

    override fun recentEvents(): List<String> =
        (aidl.recentEvents() + fallback.recentEvents()).takeLast(30)

    override suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcFrameReply? {
        return when (transportMode) {
            TransportMode.AIDL_ONLY -> {
                usingOAuth = false
                activeBackendName = "Direct AIDL (IDiscordRpcService)"
                aidl.sendActivity(appId, payload)
            }
            TransportMode.FALLBACK_ONLY -> {
                usingOAuth = true
                activeBackendName = "Discord OAuth2 (Social SDK)"
                fallback.sendActivity(appId, payload)
            }
            TransportMode.AUTO -> {
                val primaryReply = aidl.sendActivity(appId, payload)
                if (primaryReply != null && primaryReply.ok) {
                    usingOAuth = false
                    activeBackendName = "Direct AIDL (IDiscordRpcService)"
                    primaryReply
                } else if (fallback.isSignedIn) {
                    usingOAuth = true
                    activeBackendName = "Discord OAuth2 (Social SDK)"
                    fallback.sendActivity(appId, payload)
                } else {
                    usingOAuth = false
                    activeBackendName = "Direct AIDL (IDiscordRpcService)"
                    primaryReply
                }
            }
        }
    }

    override suspend fun clearActivity(
        reason: String,
        disconnectAfterClear: Boolean,
        appIdForReconnect: Long,
    ): RpcFrameReply? {
        val aidlReply = if (aidl.hasPublishedActivity || aidl.isOpen) {
            aidl.clearActivity(reason, disconnectAfterClear, appIdForReconnect)
        } else null
        val sdkReply = if (fallback.hasPublishedActivity || fallback.isOpen) {
            fallback.clearActivity(reason, disconnectAfterClear, appIdForReconnect)
        } else null
        return if (usingOAuth) (sdkReply ?: aidlReply) else (aidlReply ?: sdkReply)
    }

    override suspend fun close(reason: String) {
        aidl.close(reason)
        fallback.close(reason)
        usingOAuth = false
    }
}
