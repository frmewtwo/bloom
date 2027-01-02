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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Kotlin testable ring buffer recording the last 30 RPC events without removeFirst/removeLast.
 */
class RpcEventRingBuffer(private val capacity: Int = 30) {
    private val entries = ArrayList<String>(capacity)

    @Synchronized
    fun add(event: String) {
        if (entries.size >= capacity) {
            entries.removeAt(0)
        }
        entries.add(event)
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
    }
}

/**
 * Pure Kotlin testable clear protocol coordinator — omits `"activity"` first,
 * retries ONCE with `"activity": null` only if `"evt":"ERROR"` is returned,
 * and handles reconnect-to-clear when `hasPublishedActivity == true`.
 */
object ClearActivityExecutor {
    suspend fun execute(
        pid: Int,
        isOpen: Boolean,
        hasPublishedActivity: Boolean,
        reconnectOnce: suspend () -> Boolean,
        sendAndAwait: suspend (nonce: String, frame: String) -> RpcFrameReply?,
        log: (String) -> Unit,
    ): Pair<Boolean, RpcFrameReply?> {
        if (!isOpen) {
            if (!hasPublishedActivity) {
                log("clear skipped (closed, nothing published)")
                return true to null
            }
            log("transport closed with published activity — reconnecting once to clear")
            if (!reconnectOnce()) {
                log("reconnect-to-clear failed")
                return false to null
            }
        }

        val nonce1 = DiscordIpcProtocol.newNonce()
        val frame1 = DiscordIpcProtocol.buildClearActivityFrame(pid, nonce1)
        log("SET_ACTIVITY clear (omit activity) nonce=${nonce1.take(8)}")
        val reply1 = sendAndAwait(nonce1, frame1)
        if (reply1 != null) {
            log("onFrame clear evt=${reply1.evt ?: "ok"} code=${reply1.errorCode ?: "-"} msg=${reply1.errorMessage ?: "ok"}")
            if (reply1.ok) return true to reply1
            if (reply1.evt.equals("ERROR", ignoreCase = true)) {
                val nonce2 = DiscordIpcProtocol.newNonce()
                val frame2 = DiscordIpcProtocol.buildClearActivityNullFallbackFrame(pid, nonce2)
                log("retry clear (activity:null) nonce=${nonce2.take(8)}")
                val reply2 = sendAndAwait(nonce2, frame2)
                if (reply2 != null) {
                    log("onFrame fallback evt=${reply2.evt ?: "ok"} code=${reply2.errorCode ?: "-"} msg=${reply2.errorMessage ?: "ok"}")
                    return reply2.ok to reply2
                }
                return false to null
            }
            return false to reply1
        }
        log("clear ACK timeout")
        return false to null
    }
}

/**
 * Pure Kotlin AIDL transport binding directly to Discord Android's exported
 * `com.discord.socialsdk.rpc.IDiscordRpcService` (zero user tokens, zero C++ SDK).
 */
class DiscordIpcTransport(private val context: Context) : PresenceTransport {

    private val mutex = Mutex()
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<RpcFrameReply>>()
    private val eventLog = RpcEventRingBuffer(30)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var rpcConnection: IDiscordRpcConnection? = null

    @Volatile
    private var boundServiceConnection: ServiceConnection? = null

    @Volatile
    var closed: Boolean = true
        private set

    @Volatile
    override var isConnecting: Boolean = false
        private set

    @Volatile
    override var hasPublishedActivity: Boolean = false
        private set

    @Volatile
    override var connectedPackage: String = ""
        private set

    override val isOpen: Boolean
        get() = !closed && rpcConnection != null

    @Volatile
    override var lastAckJson: String = "none"
        private set

    @Volatile
    override var lastAction: String = "idle"
        private set

    @Volatile
    override var lastError: String = ""
        private set

    @Volatile
    var boundAppId: Long = 0L
        private set

    private var onStateChanged: (() -> Unit)? = null

    override fun setStateListener(listener: (() -> Unit)?) {
        onStateChanged = listener
    }

    override fun recentEvents(): List<String> = eventLog.snapshot()

    private fun logEvent(msg: String) {
        val line = "[${timeFmt.format(Date())}] $msg"
        eventLog.add(line)
        Log.d(TAG, line)
    }

    private fun notifyStateChanged() {
        onStateChanged?.invoke()
    }

    /**
     * Marks transport dead immediately regardless of `isBinderAlive` and fails pending waiters.
     */
    fun handleRemoteClosed(code: Int, message: String?, source: String) {
        closed = true
        isConnecting = false
        rpcConnection = null
        connectedPackage = ""
        lastError = if (code != 0) "$source ($code): ${message.orEmpty()}" else ""
        logEvent("$source code=$code msg=${message.orEmpty()}")
        failAllPending("$source:$code")
        notifyStateChanged()
    }

    private val callback = object : IDiscordRpcCallback.Stub() {
        override fun onFrame(frame: String?) {
            if (frame.isNullOrBlank()) return
            val reply = DiscordIpcProtocol.parseAckFrame(frame)
            lastAckJson = frame.take(400)
            if (reply != null) {
                if (!reply.ok) {
                    lastError = reply.errorMessage ?: "rpc_error"
                } else {
                    lastError = ""
                }
                logEvent("onFrame cmd=${reply.cmd} evt=${reply.evt ?: "ok"} code=${reply.errorCode ?: "-"} nonce=${reply.nonce.take(8)}")
                if (reply.nonce.isNotEmpty()) {
                    pendingAcks.remove(reply.nonce)?.complete(reply)
                }
            }
            notifyStateChanged()
        }

        override fun onClose(code: Int, message: String?) {
            handleRemoteClosed(code, message, "onClose")
        }
    }

    suspend fun connectOrNull(appId: Long): Boolean = mutex.withLock {
        if (isOpen && boundAppId == appId) {
            return true
        }
        if (boundServiceConnection != null || rpcConnection != null) {
            disconnectLocked(reason = "rebind")
        }
        isConnecting = true
        notifyStateChanged()
        val ok = try {
            bindAndHandshakeLocked(appId)
        } finally {
            isConnecting = false
            notifyStateChanged()
        }
        ok
    }

    override suspend fun sendActivity(appId: Long, payload: PresencePayload): RpcFrameReply? = withContext(Dispatchers.IO) {
        if (!connectOrNull(appId)) {
            return@withContext null
        }
        val nonce = DiscordIpcProtocol.newNonce()
        val frame = DiscordIpcProtocol.buildSetActivityFrame(
            pid = Process.myPid(),
            payload = payload,
            nonce = nonce,
        )
        lastAction = "SET_ACTIVITY (${payload.verb.label} ${payload.name})"
        logEvent("SET_ACTIVITY set ${payload.name} nonce=${nonce.take(8)}")
        val reply = sendFrameAndAwaitAck(nonce, frame, ACK_TIMEOUT_MS)
        if (reply != null && reply.ok) {
            hasPublishedActivity = true
        }
        notifyStateChanged()
        reply
    }

    /**
     * Awaits matching `onFrame` ACK (1500 ms timeout) with optional `"activity": null` fallback
     * ONLY on `"evt":"ERROR"`. Adds a 150 ms flush grace when no ACK arrived before closing.
     */
    override suspend fun clearActivity(
        reason: String,
        disconnectAfterClear: Boolean,
        appIdForReconnect: Long,
    ): RpcFrameReply? = withContext(Dispatchers.IO) {
        lastAction = "CLEAR ($reason)"
        val (cleared, reply) = ClearActivityExecutor.execute(
            pid = Process.myPid(),
            isOpen = isOpen,
            hasPublishedActivity = hasPublishedActivity,
            reconnectOnce = {
                if (appIdForReconnect > 0L) connectOrNull(appIdForReconnect) else false
            },
            sendAndAwait = { nonce, frame ->
                sendFrameAndAwaitAck(nonce, frame, ACK_TIMEOUT_MS)
            },
            log = ::logEvent,
        )

        if (cleared) {
            hasPublishedActivity = false
        } else if (reply == null && isOpen) {
            // Brief flush grace before any subsequent disconnect/unbind if no ACK arrived
            delay(FLUSH_GRACE_MS)
        }

        if (disconnectAfterClear) {
            mutex.withLock {
                disconnectLocked(reason = reason)
            }
        }
        notifyStateChanged()
        reply
    }

    override suspend fun close(reason: String) = mutex.withLock {
        disconnectLocked(reason)
        notifyStateChanged()
    }

    private suspend fun sendFrameAndAwaitAck(
        nonce: String,
        frame: String,
        timeoutMs: Long,
    ): RpcFrameReply? {
        val conn = rpcConnection
        if (closed || conn == null) {
            lastError = "not_connected"
            return null
        }
        val deferred = CompletableDeferred<RpcFrameReply>()
        pendingAcks[nonce] = deferred
        return try {
            conn.sendFrame(frame)
            val ack = withTimeoutOrNull(timeoutMs) { deferred.await() }
            if (ack == null) {
                pendingAcks.remove(nonce)
                lastError = "ack_timeout_${timeoutMs}ms"
                lastAckJson = "timeout waiting for nonce=$nonce (${timeoutMs}ms)"
                logEvent("ACK timeout ${timeoutMs}ms nonce=${nonce.take(8)}")
            }
            ack
        } catch (t: Throwable) {
            pendingAcks.remove(nonce)
            handleRemoteClosed(-1, t.message ?: "send_frame_failed", "sendFrameError")
            null
        }
    }

    private suspend fun bindAndHandshakeLocked(appId: Long): Boolean {
        val pm = context.packageManager
        val intentBase = Intent(RPC_ACTION)
        val candidates = ArrayList<String>()
        for (pkg in DISCORD_PACKAGES) {
            if (pm.resolveService(Intent(RPC_ACTION).setPackage(pkg), 0) != null) {
                candidates.add(pkg)
            }
        }
        if (candidates.isEmpty()) {
            pm.queryIntentServices(intentBase, 0).forEach { ri ->
                ri.serviceInfo?.packageName?.takeIf { it !in candidates }?.let { candidates.add(it) }
            }
        }
        if (candidates.isEmpty()) {
            lastError = "Discord app with RPC service not installed"
            lastAction = "BIND_FAILED"
            logEvent("bind failed: no exported IDiscordRpcService found")
            return false
        }

        for (pkg in candidates) {
            if (tryBindPackage(pkg, appId)) {
                connectedPackage = pkg
                boundAppId = appId
                closed = false
                lastError = ""
                lastAction = "CONNECTED ($pkg)"
                logEvent("connected pkg=$pkg appId=$appId")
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
                handleRemoteClosed(-2, "service_disconnected", "onServiceDisconnected")
            }

            override fun onBindingDied(name: ComponentName?) {
                handleRemoteClosed(-3, "binding_died", "onBindingDied")
            }
        }

        val bound = runCatching {
            context.bindService(Intent(RPC_ACTION).setPackage(pkg), sc, Context.BIND_AUTO_CREATE)
        }.getOrElse { t ->
            lastError = "bindService($pkg) error: ${t.message}"
            logEvent(lastError)
            false
        }
        if (!bound) {
            lastError = "bindService($pkg) returned false"
            logEvent(lastError)
            return false
        }

        val binder = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { serviceReady.await() }
        if (binder == null) {
            runCatching { context.unbindService(sc) }
            lastError = "bindService($pkg) timed out"
            logEvent(lastError)
            return false
        }

        return try {
            val service = IDiscordRpcService.Stub.asInterface(binder)
            val conn = service.connect(appId, RPC_VERSION, callback)
            if (conn == null) {
                runCatching { context.unbindService(sc) }
                lastError = "handshake rejected by $pkg"
                logEvent(lastError)
                false
            } else {
                rpcConnection = conn
                boundServiceConnection = sc
                closed = false
                true
            }
        } catch (t: Throwable) {
            runCatching { context.unbindService(sc) }
            lastError = "handshake($pkg) failed: ${t.message}"
            logEvent(lastError)
            false
        }
    }

    private fun disconnectLocked(reason: String) {
        val conn = rpcConnection
        val hadSession = conn != null || boundServiceConnection != null
        rpcConnection = null
        closed = true
        connectedPackage = ""
        if (conn != null) {
            runCatching { conn.disconnect() }
        }
        val sc = boundServiceConnection
        boundServiceConnection = null
        if (sc != null) {
            runCatching { context.unbindService(sc) }
        }
        if (hadSession) {
            logEvent("disconnect reason=$reason")
        }
        failAllPending("disconnect:$reason")
    }

    private fun failAllPending(reason: String) {
        val keys = pendingAcks.keys.toList()
        for (k in keys) {
            pendingAcks.remove(k)?.complete(
                RpcFrameReply(
                    nonce = k,
                    cmd = "DISCONNECTED",
                    evt = "ERROR",
                    ok = false,
                    errorCode = -1,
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
        const val CONNECT_TIMEOUT_MS = 3_000L
        const val ACK_TIMEOUT_MS = 1_500L
        const val FLUSH_GRACE_MS = 150L
        val DISCORD_PACKAGES = listOf("com.discord", "com.discord.canary", "com.discord.ptb")
    }
}
