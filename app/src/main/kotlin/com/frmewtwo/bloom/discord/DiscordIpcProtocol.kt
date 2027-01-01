package com.frmewtwo.bloom.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

data class RpcFrameReply(
    val nonce: String,
    val cmd: String,
    val evt: String?,
    val ok: Boolean,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val rawJson: String,
)

/**
 * Pure Kotlin Discord IPC JSON protocol builder and ACK parser.
 *
 * Per Discord Social SDK RPC spec:
 *  - Primary clear frame MUST omit `"activity"` completely: `{"cmd":"SET_ACTIVITY","args":{"pid":<pid>},"nonce":"<uuid>"}`
 *  - Fallback clear frame (`"activity": null`) is sent ONLY if Discord replies `"evt":"ERROR"`.
 */
object DiscordIpcProtocol {
    private val json = Json { ignoreUnknownKeys = true }

    fun newNonce(): String = UUID.randomUUID().toString()

    fun buildSetActivityFrame(
        pid: Int,
        payload: PresencePayload,
        nonce: String = newNonce(),
    ): String {
        val safeName = PresenceValidator.clampText(payload.name).ifEmpty { "Bloom" }
        val safeDetails = PresenceValidator.clampText(payload.details)
        val safeState = PresenceValidator.clampText(payload.state)
        val lgUrl = PresenceValidator.sanitizeImageUrl(payload.largeImageUrl)
        val smUrl = PresenceValidator.sanitizeImageUrl(payload.smallImageUrl)
        val btn1 = PresenceValidator.sanitizeButton(payload.button1)
        val btn2 = PresenceValidator.sanitizeButton(payload.button2)

        val activityObj = buildJsonObject {
            put("name", safeName)
            put("type", payload.verb.sdkType)
            put("status_display_type", payload.statusDisplayMode.sdkValue)
            if (safeDetails.isNotEmpty()) put("details", safeDetails)
            if (safeState.isNotEmpty()) put("state", safeState)

            if (payload.startEpochSec > 0L || payload.endEpochSec > 0L) {
                put(
                    "timestamps",
                    buildJsonObject {
                        if (payload.startEpochSec > 0L) put("start", payload.startEpochSec)
                        if (payload.endEpochSec > 0L) put("end", payload.endEpochSec)
                    },
                )
            }

            if (lgUrl.isNotEmpty() || smUrl.isNotEmpty()) {
                put(
                    "assets",
                    buildJsonObject {
                        if (lgUrl.isNotEmpty()) {
                            put("large_image", lgUrl)
                            val lgTxt = PresenceValidator.clampText(payload.largeText)
                            if (lgTxt.isNotEmpty()) put("large_text", lgTxt)
                        }
                        if (smUrl.isNotEmpty()) {
                            put("small_image", smUrl)
                            val smTxt = PresenceValidator.clampText(payload.smallText)
                            if (smTxt.isNotEmpty()) put("small_text", smTxt)
                        }
                    },
                )
            }

            if (btn1 != null || btn2 != null) {
                put(
                    "buttons",
                    buildJsonArray {
                        if (btn1 != null) {
                            add(buildJsonObject {
                                put("label", btn1.label)
                                put("url", btn1.url)
                            })
                        }
                        if (btn2 != null) {
                            add(buildJsonObject {
                                put("label", btn2.label)
                                put("url", btn2.url)
                            })
                        }
                    },
                )
            }
        }

        return buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            put("args", buildJsonObject {
                put("pid", pid)
                put("activity", activityObj)
            })
            put("nonce", nonce)
        }.toString()
    }

    /**
     * Primary official clear frame: OMITS `"activity"` completely.
     */
    fun buildClearActivityFrame(
        pid: Int,
        nonce: String = newNonce(),
    ): String {
        return buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            put("args", buildJsonObject {
                put("pid", pid)
            })
            put("nonce", nonce)
        }.toString()
    }

    /**
     * Fallback clear frame sent ONLY if primary clear returns `"evt":"ERROR"`.
     */
    fun buildClearActivityNullFallbackFrame(
        pid: Int,
        nonce: String = newNonce(),
    ): String {
        return buildJsonObject {
            put("cmd", "SET_ACTIVITY")
            put("args", buildJsonObject {
                put("pid", pid)
                put("activity", JsonNull)
            })
            put("nonce", nonce)
        }.toString()
    }

    fun parseAckFrame(rawJson: String): RpcFrameReply? {
        return runCatching {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val nonce = obj["nonce"]?.jsonPrimitive?.content.orEmpty()
            val cmd = obj["cmd"]?.jsonPrimitive?.content.orEmpty()
            val evt = obj["evt"]?.jsonPrimitive?.content
            val isError = evt.equals("ERROR", ignoreCase = true)
            val dataObj = runCatching { obj["data"]?.jsonObject }.getOrNull()
            val errCode = if (isError) {
                dataObj?.get("code")?.jsonPrimitive?.content?.toIntOrNull()
            } else null
            val errMsg = if (isError) {
                dataObj?.get("message")?.jsonPrimitive?.content
                    ?: obj["data"]?.toString()
                    ?: "RPC error"
            } else null
            RpcFrameReply(
                nonce = nonce,
                cmd = cmd,
                evt = evt,
                ok = !isError,
                errorCode = errCode,
                errorMessage = errMsg,
                rawJson = rawJson,
            )
        }.getOrNull()
    }
}
