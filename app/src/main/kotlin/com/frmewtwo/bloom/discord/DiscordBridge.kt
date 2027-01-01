package com.frmewtwo.bloom.discord

import android.util.Log

/**
 * Thin JNI wrapper around `libbloom_discord_bridge.so` (Discord Social SDK 1.11.25943).
 *
 * Uses ONE persistent `std::shared_ptr<discordpp::Client>` for the lifetime of `BloomService`.
 * Never disconnects/resets on pause or mode switch — only on `nativeShutdown()` in `onDestroy()`.
 */
object DiscordBridge {
    private const val TAG = "DiscordBridge"

    @Volatile
    var isLibraryLoaded: Boolean = false
        private set

    init {
        isLibraryLoaded = try {
            System.loadLibrary("discord_partner_sdk")
            System.loadLibrary("bloom_discord_bridge")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load Discord native libraries", t)
            false
        }
    }

    external fun nativeInitDirectRpc(appId: Long): Boolean
    external fun nativeInitOAuthWithToken(appId: Long, accessToken: String): Boolean
    external fun nativeStartOAuth(appId: Long): Boolean
    external fun nativeRefreshToken(appId: Long, refreshToken: String): Boolean
    external fun nativeSignOut(appId: Long, accessToken: String): Boolean

    external fun nativeBeginGeneration(): Long
    external fun nativePauseAndClear(reason: String): Boolean
    external fun nativeShutdown(reason: String): Boolean

    external fun nativeUpdatePresence(
        expectedGeneration: Long,
        name: String,
        typeInt: Int,
        statusDisplayTypeInt: Int,
        details: String,
        state: String,
        largeImage: String,
        largeText: String,
        smallImage: String,
        smallText: String,
        startEpochSec: Long,
        endEpochSec: Long,
        btn1Label: String,
        btn1Url: String,
        btn2Label: String,
        btn2Url: String,
    ): Int

    external fun nativeForceTestPresence(
        appId: Long,
        name: String,
        details: String,
        state: String,
        largeImage: String,
    ): Boolean

    external fun nativeRunCallbacks()
    external fun nativeGetStatus(): Int
    external fun nativeIsDirectRpcActive(): Boolean
    external fun nativeIsPaused(): Boolean
    external fun nativeGetGeneration(): Long
    external fun nativeGetLastResultCode(): Int
    external fun nativeGetLastResultType(): Int
    external fun nativeGetLastUpdateSeq(): Int
    external fun nativeGetAuthSeq(): Int
    external fun nativeGetLastResultText(): String
    external fun nativeGetLastError(): String
    external fun nativeGetLastTeardown(): String
    external fun nativeGetAuthState(): String
    external fun nativeGetAccessToken(): String
    external fun nativeGetRefreshToken(): String
    external fun nativeGetTokenExpiresIn(): Long
}
