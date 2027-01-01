package com.frmewtwo.bloom.discord

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Process
import android.util.Log
import com.discord.socialsdk.rpc.IDiscordRpcCallback
import com.discord.socialsdk.rpc.IDiscordRpcConnection
import com.discord.socialsdk.rpc.IDiscordRpcService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Kotlin AIDL transport binding directly to Discord Android's exported
 * `com.discord.socialsdk.rpc.IDiscordRpcService` (zero user tokens, zero C++ SDK).
 *
 * Awaits Discord Android's matching JSON `nonce` ACK on both `SET_ACTIVITY` updates
 * and `activity: null` clear frames (up to 1,500 ms before unbinding).
 */
class DiscordIpcTransport(private val context: Context) {

    private val mutex = Mutex()
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<RpcAck>>()

    @Volatile
    private var rpcConnection: IDiscordRpcConnection? = null

    @Volatile
    private var boundServiceConnection: ServiceConnection? = null

    @Volatile
    var connectedPackage: String = ""
        private set

    @Volatile
    var isConnected: Boolean = false
        private set

    @Volatile
    var lastAckJson: String = "none"
        private set

    @Volatile
    var lastAction: String = "idle"
        private set

    @Volatile
    var lastError: String = ""
        private set

    private var boundAppId: Long = 0L

    private val callback = object : IDiscordRpcCallback.Stub() {
        override fun onFrame(frame: String?) {
            if (frame.isNullOrBlank()) return
            val ack = DiscordIpcProtocol.parseAckFrame(frame)
            lastAckJson = frame.take(400)
            if (ack != null) {
                if (!ack.ok) {
                    lastError = ack.errorMessage ?: "rpc_error"
                } else {
                    lastError = ""
                }
                if (ack.nonce.isNotEmpty()) {
                    pendingAcks.remove(ack.nonce)?.complete(ack)
                }
            }
        }

        override fun onClose(code: Int, message: String?) {
            Log.i(TAG, "Discord RPC closed: code=$code msg=$message")
            isConnected = false
            rpcConnection = null
            lastError = if (code != 0) "closed ($code): ${message.orEmpty()}" else ""
            failAllPending("closed:$code")
        }
    }

    suspend fun ensureConnected(appId: Long): Boolean = mutex.withLock {
        if (isConnected && rpcConnection != null && boundAppId == appId) {
            return true
        }
        if (boundServiceConnection != null || rpcConnection != null) {
            disconnectLocked(unbindOnly = false)
        }
        bindAndHandshakeLocked(appId)
    }

    suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcAck? = withContext(Dispatchers.IO) {
        if (!ensureConnected(appId)) {
            return@withContext null
        }
        val nonce = DiscordIpcProtocol.newNonce()
        val frame = DiscordIpcProtocol.buildSetActivityFrame(
            pid = Process.myPid(),
            payload = payload,
            nonce = nonce,
        )
        lastAction = "SET_ACTIVITY (${payload.verb.label} ${payload.name})"
        sendFrameAndAwaitAck(nonce, frame, timeoutMs = 1_500L)
    }

    /**
     * Sends `{"cmd":"SET_ACTIVITY","args":{"pid":<pid>,"activity":null},"nonce":"<uuid>"}`
     * and awaits Discord Android's matching nonce ACK (up to 1,500 ms).
     */
    suspend fun clearActivity(
        reason: String,
        disconnectAfterClear: Boolean,
    ): RpcAck? = withContext(Dispatchers.IO) {
        val conn = rpcConnection
        val ack = if (conn != null) {
            val nonce = DiscordIpcProtocol.newNonce()
            val frame = DiscordIpcProtocol.buildClearActivityFrame(
                pid = Process.myPid(),
                nonce = nonce,
            )
            lastAction = "CLEAR ($reason)"
            sendFrameAndAwaitAck(nonce, frame, timeoutMs = CLEAR_ACK_TIMEOUT_MS)
        } else {
            lastAction = "CLEAR_SKIPPED_NOT_CONNECTED ($reason)"
            null
        }
        if (disconnectAfterClear) {
            mutex.withLock {
                disconnectLocked(unbindOnly = false)
            }
        }
        ack
    }

    suspend fun close() = mutex.withLock {
        disconnectLocked(unbindOnly = false)
    }

    private suspend fun sendFrameAndAwaitAck(
        nonce: String,
        frame: String,
        timeoutMs: Long,
    ): RpcAck? {
        val conn = rpcConnection ?: run {
            lastError = "not_connected"
            return null
        }
        val deferred = CompletableDeferred<RpcAck>()
        pendingAcks[nonce] = deferred
        return try {
            conn.sendFrame(frame)
            val ack = withTimeoutOrNull(timeoutMs) { deferred.await() }
            if (ack == null) {
                pendingAcks.remove(nonce)
                lastError = "ack_timeout_${timeoutMs}ms"
                lastAckJson = "timeout waiting for nonce=$nonce (${timeoutMs}ms)"
            }
            ack
        } catch (t: Throwable) {
            pendingAcks.remove(nonce)
            isConnected = false
            rpcConnection = null
            lastError = t.message ?: "send_frame_failed"
            Log.w(TAG, "sendFrame failed", t)
            null
        }
    }

    private suspend fun bindAndHandshakeLocked(appId: Long): Boolean {
        val pm = context.packageManager
        val intentBase = Intent(RPC_ACTION)
        val candidates = ArrayList<String>()
        for (pkg in DISCORD_PACKAGES) {
            val probe = Intent(RPC_ACTION).setPackage(pkg)
            val resolved = pm.resolveService(probe, 0)
            if (resolved != null) {
                candidates.add(pkg)
            }
        }
        if (candidates.isEmpty()) {
            // Fallback query across all exported RPC services
            pm.queryIntentServices(intentBase, 0).forEach { ri ->
                ri.serviceInfo?.packageName?.takeIf { it !in candidates }?.let { candidates.add(it) }
            }
        }
        if (candidates.isEmpty()) {
            lastError = "Discord app with RPC service not installed"
            lastAction = "BIND_FAILED"
            return false
        }

        for (pkg in candidates) {
            val ok = tryBindPackage(pkg, appId)
            if (ok) {
                connectedPackage = pkg
                boundAppId = appId
                lastError = ""
                lastAction = "CONNECTED ($pkg)"
                return true
            }
        }
        return false
    }

    private suspend fun tryBindPackage(pkg: String, appId: Long): Boolean {
        val serviceReady = CompletableDeferred<IBinder?>()
        val sc = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (!serviceReady.isCompleted) {
                    serviceReady.complete(service)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                isConnected = false
                rpcConnection = null
                failAllPending("service_disconnected")
            }

            override fun onBindingDied(name: ComponentName?) {
                isConnected = false
                rpcConnection = null
                failAllPending("binding_died")
            }
        }

        val bindIntent = Intent(RPC_ACTION).setPackage(pkg)
        val bound = runCatching {
            context.bindService(bindIntent, sc, Context.BIND_AUTO_CREATE)
        }.getOrElse { t ->
            lastError = "bindService($pkg) error: ${t.message}"
            false
        }
        if (!bound) {
            lastError = "bindService($pkg) returned false"
            return false
        }

        val binder = withTimeoutOrNull(3_000L) { serviceReady.await() }
        if (binder == null) {
            runCatching { context.unbindService(sc) }
            lastError = "bindService($pkg) timed out"
            return false
        }

        return try {
            val service = IDiscordRpcService.Stub.asInterface(binder)
            val conn = service.connect(appId, RPC_VERSION, callback)
            if (conn == null) {
                runCatching { context.unbindService(sc) }
                lastError = "handshake rejected by $pkg"
                false
            } else {
                rpcConnection = conn
                boundServiceConnection = sc
                isConnected = true
                Log.i(TAG, "Connected to Discord AIDL RPC on $pkg (appId=$appId)")
                true
            }
        } catch (t: Throwable) {
            runCatching { context.unbindService(sc) }
            lastError = "handshake($pkg) failed: ${t.message}"
            Log.w(TAG, lastError, t)
            false
        }
    }

    private fun disconnectLocked(unbindOnly: Boolean) {
        val conn = rpcConnection
        rpcConnection = null
        isConnected = false
        connectedPackage = ""
        if (!unbindOnly && conn != null) {
            runCatching { conn.disconnect() }
        }
        val sc = boundServiceConnection
        boundServiceConnection = null
        if (sc != null) {
            runCatching { context.unbindService(sc) }
        }
        failAllPending("disconnect")
    }

    private fun failAllPending(reason: String) {
        val keys = pendingAcks.keys.toList()
        for (k in keys) {
            pendingAcks.remove(k)?.complete(
                RpcAck(
                    nonce = k,
                    cmd = "DISCONNECTED",
                    evt = "ERROR",
                    ok = false,
                    errorMessage = reason,
                    rawJson = """{"evt":"ERROR","data":{"message":"$reason"},"nonce":"$k"}""",
                ),
            )
        }
    }

    companion object {
        private const val TAG = "DiscordIpcTransport"
        const val RPC_ACTION = "com.discord.socialsdk.rpc.IDiscordRpcService"
        const val RPC_VERSION = "1"
        const val CLEAR_ACK_TIMEOUT_MS = 1_500L
        val DISCORD_PACKAGES = listOf("com.discord", "com.discord.canary", "com.discord.ptb")
    }
}
