#include <jni.h>
#include <android/log.h>

#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>

#include <atomic>
#include <chrono>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <thread>

#define LOG_TAG "BloomBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

// Two strictly separated locks so synchronous callbacks inside RunCallbacks()
// can NEVER self-deadlock:
//  - g_sdk_mutex: serializes SDK entry points (NEVER acquired inside callbacks!).
//  - g_state_mutex: guards plain string/struct fields (NEVER held across SDK calls!).
std::mutex g_sdk_mutex;
std::mutex g_state_mutex;

// Single persistent Discord client alive for the lifetime of BloomService.
// NEVER Disconnect() or reset() on Pause, Stop, or mode switch!
std::shared_ptr<discordpp::Client> g_client;

// 0=Disconnected, 1=Connecting, 2=Connected, 3=Ready, 4=Reconnecting, 5=Disconnecting, 6=HttpWait
std::atomic<int> g_status{static_cast<int>(discordpp::Client::Status::Disconnected)};
std::atomic<bool> g_direct_rpc_mode{true};
std::atomic<bool> g_direct_rpc_active{false};
std::atomic<bool> g_oauth_authenticated{false};
std::atomic<bool> g_paused{true};
std::atomic<bool> g_shutting_down{false};
std::atomic<int64_t> g_generation{0};

std::atomic<int> g_last_result_error_type{0};
std::atomic<int> g_last_result_error_code{0};
std::atomic<int> g_last_update_seq{0};
std::atomic<int> g_auth_seq{0};
std::atomic<int64_t> g_expires_in_sec{0};
std::atomic<uint64_t> g_app_id{0};

std::string g_last_error;
std::string g_last_result_text = "none";
std::string g_last_teardown = "none";

// OAuth2 PKCE state (protected by g_state_mutex)
std::string g_code_verifier;
std::string g_auth_state = "signed_out";
std::string g_access_token;
std::string g_refresh_token;

// Deferred OAuth steps (set inside callback, executed outside callback)
std::string g_pending_auth_code;
std::string g_pending_redirect_uri;
std::string g_pending_verifier;
std::atomic<bool> g_has_pending_token_exchange{false};

std::string g_pending_update_token;
std::atomic<int> g_pending_update_token_type{0};
std::atomic<bool> g_has_pending_token_update{false};

discordpp::Activity g_last_activity;
bool g_has_last_activity = false;

std::string jstring_to_std(JNIEnv* env, jstring jstr) {
    if (!jstr) return {};
    const char* chars = env->GetStringUTFChars(jstr, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(jstr, chars);
    return out;
}

std::string clamp_text(const std::string& input, size_t min_len, size_t max_len) {
    if (input.empty()) return {};
    std::string s = input;
    if (s.size() < min_len) {
        s.append(min_len - s.size(), ' ');
    }
    if (s.size() > max_len) {
        s.resize(max_len);
        while (!s.empty() && (static_cast<unsigned char>(s.back()) & 0xC0) == 0x80) {
            s.pop_back();
        }
        if (!s.empty() && (static_cast<unsigned char>(s.back()) & 0x80) != 0) {
            s.pop_back();
        }
    }
    return s;
}

bool is_valid_http_url(const std::string& url, size_t max_len) {
    return url.size() <= max_len &&
           (url.rfind("https://", 0) == 0 || url.rfind("http://", 0) == 0);
}

bool is_valid_https_image_url(const std::string& url) {
    return url.size() <= 128 && url.rfind("https://", 0) == 0;
}

const char* error_type_name(discordpp::ErrorType type) {
    switch (type) {
        case discordpp::ErrorType::None: return "None";
        case discordpp::ErrorType::NetworkError: return "NetworkError";
        case discordpp::ErrorType::HTTPError: return "HTTPError";
        case discordpp::ErrorType::ClientNotReady: return "ClientNotReady";
        case discordpp::ErrorType::Disabled: return "Disabled";
        case discordpp::ErrorType::ClientDestroyed: return "ClientDestroyed";
        case discordpp::ErrorType::ValidationError: return "ValidationError";
        case discordpp::ErrorType::Aborted: return "Aborted";
        case discordpp::ErrorType::AuthorizationFailed: return "AuthorizationFailed";
        case discordpp::ErrorType::RPCError: return "RPCError";
        default: return "Unknown";
    }
}

std::string format_client_result(const discordpp::ClientResult& result) {
    const auto type = result.Type();
    const int32_t code = result.ErrorCode();
    if (result.Successful()) {
        return "OK (ErrorType=None, code=0)";
    }
    std::string msg = result.Error();
    if (msg.empty()) msg = result.ToString();
    return std::string(error_type_name(type)) +
           " (type=" + std::to_string(static_cast<int>(type)) +
           ", code=" + std::to_string(code) +
           "): " + msg;
}

// Callback-safe: ONLY touches g_state_mutex and atomics (NEVER g_sdk_mutex!).
void record_rpc_result(const discordpp::ClientResult& result) {
    const std::string formatted = format_client_result(result);
    {
        std::lock_guard<std::mutex> lock(g_state_mutex);
        g_last_result_text = formatted;
        if (result.Successful()) {
            g_last_error.clear();
        } else {
            g_last_error = formatted;
        }
    }
    g_last_result_error_type.store(static_cast<int>(result.Type()));
    g_last_result_error_code.store(result.ErrorCode());
    g_last_update_seq.fetch_add(1);
    if (result.Successful()) {
        if (g_direct_rpc_mode.load() && g_direct_rpc_active.load()) {
            g_status.store(static_cast<int>(discordpp::Client::Status::Connected));
        }
        LOGI("UpdateRichPresence OK");
    } else {
        LOGW("UpdateRichPresence FAILED: %s", formatted.c_str());
    }
}

// Callback-safe: ONLY touches g_state_mutex and atomics (NEVER g_sdk_mutex!).
void attach_status_callback(discordpp::Client& client) {
    client.SetStatusChangedCallback(
        [](discordpp::Client::Status status, discordpp::Client::Error error, int32_t errorDetail) {
            const int status_int = static_cast<int>(status);
            if (!g_direct_rpc_mode.load()) {
                g_status.store(status_int);
            }
            {
                std::lock_guard<std::mutex> lock(g_state_mutex);
                if (error != discordpp::Client::Error::None) {
                    g_last_error = "status_error=" + std::to_string(static_cast<int>(error)) +
                                   " detail=" + std::to_string(errorDetail);
                } else if (status == discordpp::Client::Status::Ready ||
                           status == discordpp::Client::Status::Connected) {
                    g_last_error.clear();
                }
            }
            if (error != discordpp::Client::Error::None) {
                LOGW("Discord status=%d error=%d detail=%d", status_int, static_cast<int>(error), errorDetail);
            } else {
                LOGI("Discord status=%d", status_int);
            }
        });
}

void process_pending_oauth_steps_locked() {
    if (!g_client || g_shutting_down.load()) return;

    if (g_has_pending_token_exchange.exchange(false)) {
        std::string code;
        std::string redirect_uri;
        std::string verifier;
        {
            std::lock_guard<std::mutex> lock(g_state_mutex);
            code = std::move(g_pending_auth_code);
            redirect_uri = std::move(g_pending_redirect_uri);
            verifier = std::move(g_pending_verifier);
            g_auth_state = "exchanging_token";
        }
        g_auth_seq.fetch_add(1);

        const uint64_t app_id = g_app_id.load();
        g_client->GetToken(
            app_id,
            code,
            verifier,
            redirect_uri,
            [](
                discordpp::ClientResult tok_result,
                std::string access_token,
                std::string refresh_token,
                discordpp::AuthorizationTokenType token_type,
                int32_t expires_in,
                std::string /*scopes*/
            ) {
                const std::string formatted = "GetToken: " + format_client_result(tok_result);
                g_last_result_error_type.store(static_cast<int>(tok_result.Type()));
                g_last_result_error_code.store(tok_result.ErrorCode());
                if (!tok_result.Successful() || access_token.empty()) {
                    {
                        std::lock_guard<std::mutex> lock(g_state_mutex);
                        g_auth_state = "error";
                        g_last_result_text = formatted;
                        g_last_error = formatted;
                    }
                    g_auth_seq.fetch_add(1);
                    LOGW("%s", formatted.c_str());
                    return;
                }
                {
                    std::lock_guard<std::mutex> lock(g_state_mutex);
                    g_access_token = access_token;
                    g_refresh_token = refresh_token;
                    g_pending_update_token = access_token;
                    g_last_result_text = formatted;
                    g_last_error.clear();
                    g_auth_state = "signed_in";
                }
                g_oauth_authenticated.store(true);
                g_expires_in_sec.store(expires_in);
                g_pending_update_token_type.store(static_cast<int>(token_type));
                g_has_pending_token_update.store(true);
                g_auth_seq.fetch_add(1);
            });
    }

    if (g_has_pending_token_update.exchange(false)) {
        std::string token;
        {
            std::lock_guard<std::mutex> lock(g_state_mutex);
            token = std::move(g_pending_update_token);
        }
        const auto token_type = static_cast<discordpp::AuthorizationTokenType>(g_pending_update_token_type.load());
        g_client->UpdateToken(
            token_type,
            token,
            [](discordpp::ClientResult upd_result) {
                const std::string formatted = "UpdateToken: " + format_client_result(upd_result);
                {
                    std::lock_guard<std::mutex> lock(g_state_mutex);
                    g_last_result_text = formatted;
                    if (!upd_result.Successful()) {
                        g_auth_state = "error";
                        g_last_error = formatted;
                    } else {
                        g_last_error.clear();
                    }
                }
                if (upd_result.Successful()) {
                    g_oauth_authenticated.store(true);
                    g_status.store(static_cast<int>(discordpp::Client::Status::Connecting));
                }
                g_auth_seq.fetch_add(1);
            });
        g_client->Connect();
    }
}

void flush_callbacks_locked(int count, int delay_ms) {
    for (int i = 0; i < count; ++i) {
        discordpp::RunCallbacks();
        if (i + 1 < count) {
            std::this_thread::sleep_for(std::chrono::milliseconds(delay_ms));
        }
    }
}

discordpp::Activity build_activity(
    uint64_t app_id,
    const std::string& name,
    int type_int,
    int status_display_type_int,
    const std::string& details,
    const std::string& state,
    const std::string& large_image,
    const std::string& large_text,
    const std::string& small_image,
    const std::string& small_text,
    int64_t start_epoch_sec,
    int64_t end_epoch_sec,
    const std::string& btn1_label,
    const std::string& btn1_url,
    const std::string& btn2_label,
    const std::string& btn2_url
) {
    discordpp::Activity activity;
    const std::string safe_name = clamp_text(name.empty() ? "Bloom" : name, 2, 128);
    activity.SetName(safe_name);
    activity.SetType(static_cast<discordpp::ActivityTypes>(type_int));
    activity.SetStatusDisplayType(static_cast<discordpp::StatusDisplayTypes>(status_display_type_int));
    if (app_id > 0) activity.SetApplicationId(app_id);

    const std::string safe_details = clamp_text(details, 2, 128);
    const std::string safe_state = clamp_text(state, 2, 128);
    if (!safe_details.empty()) activity.SetDetails(safe_details);
    if (!safe_state.empty()) activity.SetState(safe_state);

    // NEVER attach ActivityAssets unless a verified https:// URL (<= 128 chars) is present.
    const bool has_lg = is_valid_https_image_url(large_image);
    const bool has_sm = is_valid_https_image_url(small_image);
    if (has_lg || has_sm) {
        discordpp::ActivityAssets assets;
        if (has_lg) {
            assets.SetLargeImage(large_image);
            const std::string safe_lg_text = clamp_text(large_text, 2, 128);
            if (!safe_lg_text.empty()) assets.SetLargeText(safe_lg_text);
        }
        if (has_sm) {
            assets.SetSmallImage(small_image);
            const std::string safe_sm_text = clamp_text(small_text, 2, 128);
            if (!safe_sm_text.empty()) assets.SetSmallText(safe_sm_text);
        }
        activity.SetAssets(assets);
    }

    if (start_epoch_sec > 0 || end_epoch_sec > 0) {
        discordpp::ActivityTimestamps timestamps;
        if (start_epoch_sec > 0) timestamps.SetStart(static_cast<uint64_t>(start_epoch_sec));
        if (end_epoch_sec > 0) timestamps.SetEnd(static_cast<uint64_t>(end_epoch_sec));
        activity.SetTimestamps(timestamps);
    }

    if (!btn1_label.empty() && is_valid_http_url(btn1_url, 512)) {
        discordpp::ActivityButton b1;
        b1.SetLabel(clamp_text(btn1_label, 1, 32));
        b1.SetUrl(btn1_url);
        activity.AddButton(b1);
    }
    if (!btn2_label.empty() && is_valid_http_url(btn2_url, 512)) {
        discordpp::ActivityButton b2;
        b2.SetLabel(clamp_text(btn2_label, 1, 32));
        b2.SetUrl(btn2_url);
        activity.AddButton(b2);
    }

    return activity;
}

// Reuses the single persistent client when possible; only recreates on appId or auth-mode change.
void ensure_client_locked(uint64_t app_id, bool oauth_mode) {
    const bool mode_changed = (g_direct_rpc_mode.load() == oauth_mode);
    if (g_client && g_app_id.load() == app_id && !mode_changed) {
        return;
    }
    if (g_client) {
        g_client->ClearRichPresence();
        flush_callbacks_locked(6, 35);
        if (g_oauth_authenticated.load()) {
            g_client->Disconnect();
            g_oauth_authenticated.store(false);
        }
        g_client.reset();
        g_has_last_activity = false;
    }
    g_shutting_down.store(false);
    g_app_id.store(app_id);
    g_direct_rpc_mode.store(!oauth_mode);
    g_client = std::make_shared<discordpp::Client>();
    g_client->SetApplicationId(app_id);
    attach_status_callback(*g_client);
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeInitDirectRpc(
    JNIEnv*, jobject, jlong appId
) {
    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    ensure_client_locked(static_cast<uint64_t>(appId), /*oauth_mode=*/false);
    g_direct_rpc_mode.store(true);
    g_direct_rpc_active.store(true);
    g_oauth_authenticated.store(false);
    g_shutting_down.store(false);
    g_paused.store(false);
    g_has_last_activity = false;
    g_status.store(static_cast<int>(discordpp::Client::Status::Connected));
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_last_error.clear();
        g_last_result_text = "Direct RPC persistent client ready";
    }
    discordpp::RunCallbacks();
    LOGI("Initialized persistent Direct RPC client for appId=%llu", static_cast<unsigned long long>(appId));
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeInitOAuthWithToken(
    JNIEnv* env, jobject, jlong appId, jstring jAccessToken
) {
    const std::string token = jstring_to_std(env, jAccessToken);
    if (token.empty()) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    ensure_client_locked(static_cast<uint64_t>(appId), /*oauth_mode=*/true);
    g_direct_rpc_mode.store(false);
    g_direct_rpc_active.store(false);
    g_shutting_down.store(false);
    g_paused.store(false);
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_access_token = token;
        g_auth_state = "connecting";
        g_last_error.clear();
    }
    g_status.store(static_cast<int>(discordpp::Client::Status::Connecting));

    g_client->UpdateToken(
        discordpp::AuthorizationTokenType::Bearer,
        token,
        [](discordpp::ClientResult result) {
            const std::string formatted = "UpdateToken: " + format_client_result(result);
            g_last_result_error_type.store(static_cast<int>(result.Type()));
            g_last_result_error_code.store(result.ErrorCode());
            {
                std::lock_guard<std::mutex> slock(g_state_mutex);
                g_last_result_text = formatted;
                if (!result.Successful()) {
                    g_auth_state = "error";
                    g_last_error = formatted;
                } else {
                    g_auth_state = "signed_in";
                    g_last_error.clear();
                }
            }
            if (result.Successful()) {
                g_oauth_authenticated.store(true);
            } else {
                g_oauth_authenticated.store(false);
                g_status.store(static_cast<int>(discordpp::Client::Status::Disconnected));
            }
            g_auth_seq.fetch_add(1);
        });
    g_client->Connect();
    discordpp::RunCallbacks();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeStartOAuth(
    JNIEnv*, jobject, jlong appId
) {
    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    ensure_client_locked(static_cast<uint64_t>(appId), /*oauth_mode=*/true);
    g_direct_rpc_mode.store(false);
    g_direct_rpc_active.store(false);
    g_shutting_down.store(false);

    auto verifier = g_client->CreateAuthorizationCodeVerifier();
    const std::string captured_verifier = verifier.Verifier();
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_code_verifier = captured_verifier;
        g_auth_state = "authorizing";
        g_last_error.clear();
    }
    g_auth_seq.fetch_add(1);

    discordpp::AuthorizationArgs args;
    args.SetClientId(static_cast<uint64_t>(appId));
    args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier.Challenge());

    g_client->Authorize(
        args,
        [captured_verifier](
            discordpp::ClientResult auth_result,
            std::string code,
            std::string redirect_uri
        ) {
            if (!auth_result.Successful()) {
                const std::string formatted = "Authorize: " + format_client_result(auth_result);
                g_last_result_error_type.store(static_cast<int>(auth_result.Type()));
                g_last_result_error_code.store(auth_result.ErrorCode());
                {
                    std::lock_guard<std::mutex> slock(g_state_mutex);
                    g_auth_state = "error";
                    g_last_result_text = formatted;
                    g_last_error = formatted;
                }
                g_auth_seq.fetch_add(1);
                LOGW("%s", formatted.c_str());
                return;
            }
            {
                std::lock_guard<std::mutex> slock(g_state_mutex);
                g_pending_auth_code = std::move(code);
                g_pending_redirect_uri = std::move(redirect_uri);
                g_pending_verifier = captured_verifier;
            }
            g_has_pending_token_exchange.store(true);
        });
    discordpp::RunCallbacks();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeRefreshToken(
    JNIEnv* env, jobject, jlong appId, jstring jRefreshToken
) {
    const std::string rtok = jstring_to_std(env, jRefreshToken);
    if (rtok.empty()) return JNI_FALSE;

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    ensure_client_locked(static_cast<uint64_t>(appId), /*oauth_mode=*/true);
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_auth_state = "refreshing";
    }
    g_client->RefreshToken(
        static_cast<uint64_t>(appId),
        rtok,
        [](
            discordpp::ClientResult tok_result,
            std::string access_token,
            std::string refresh_token,
            discordpp::AuthorizationTokenType token_type,
            int32_t expires_in,
            std::string /*scopes*/
        ) {
            const std::string formatted = "RefreshToken: " + format_client_result(tok_result);
            g_last_result_error_type.store(static_cast<int>(tok_result.Type()));
            g_last_result_error_code.store(tok_result.ErrorCode());
            if (!tok_result.Successful() || access_token.empty()) {
                {
                    std::lock_guard<std::mutex> slock(g_state_mutex);
                    g_auth_state = "signed_out";
                    g_last_result_text = formatted;
                    g_last_error = formatted;
                }
                g_auth_seq.fetch_add(1);
                return;
            }
            {
                std::lock_guard<std::mutex> slock(g_state_mutex);
                g_access_token = access_token;
                if (!refresh_token.empty()) g_refresh_token = refresh_token;
                g_pending_update_token = access_token;
                g_last_result_text = formatted;
                g_auth_state = "signed_in";
            }
            g_oauth_authenticated.store(true);
            g_expires_in_sec.store(expires_in);
            g_pending_update_token_type.store(static_cast<int>(token_type));
            g_has_pending_token_update.store(true);
            g_auth_seq.fetch_add(1);
        });
    discordpp::RunCallbacks();
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeSignOut(
    JNIEnv* env, jobject, jlong appId, jstring jAccessToken
) {
    const std::string token = jstring_to_std(env, jAccessToken);
    g_paused.store(true);
    g_generation.fetch_add(1);
    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    if (g_client && !token.empty()) {
        g_client->RevokeToken(static_cast<uint64_t>(appId), token, [](discordpp::ClientResult) {});
        flush_callbacks_locked(4, 25);
    }
    if (g_client) {
        g_client->ClearRichPresence();
        flush_callbacks_locked(12, 35);
        if (g_oauth_authenticated.load()) {
            g_client->Disconnect();
        }
        g_client.reset();
    }
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_access_token.clear();
        g_refresh_token.clear();
        g_code_verifier.clear();
        g_auth_state = "signed_out";
        g_last_teardown = "oauth_sign_out";
    }
    g_oauth_authenticated.store(false);
    g_expires_in_sec.store(0);
    g_direct_rpc_active.store(false);
    g_has_last_activity = false;
    g_status.store(static_cast<int>(discordpp::Client::Status::Disconnected));
    g_auth_seq.fetch_add(1);
    return JNI_TRUE;
}

/**
 * Starts a new active generation (for mode switches / Resume).
 * Clears g_paused and g_has_last_activity so the next payload always sends cleanly.
 */
JNIEXPORT jlong JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeBeginGeneration(JNIEnv*, jobject) {
    const int64_t next_gen = g_generation.fetch_add(1) + 1;
    g_paused.store(false);
    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    g_has_last_activity = false;
    return static_cast<jlong>(next_gen);
}

/**
 * Pause / Stop / RpcMode.NONE:
 *  1. Atomically sets g_paused = true and increments g_generation FIRST so no queued update slips through.
 *  2. Calls ClearRichPresence() once unconditionally on the persistent client.
 *  3. NEVER calls Disconnect() or g_client.reset() — keeps the client & RunCallbacks() pump alive
 *     so Binder IPC flushes the clear frame cleanly to Discord Android!
 */
JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativePauseAndClear(
    JNIEnv* env, jobject, jstring jReason
) {
    const std::string reason = jstring_to_std(env, jReason);
    g_paused.store(true);
    g_generation.fetch_add(1);

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    if (g_client) {
        g_client->ClearRichPresence();
        g_has_last_activity = false;
        // Kick a few callback ticks right away; the continuous 35ms pump keeps flushing afterwards.
        flush_callbacks_locked(6, 30);
    }
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_last_teardown = reason.empty() ? "pause_and_clear" : reason;
        g_last_result_text = "Cleared (client kept alive)";
    }
    LOGI("ClearRichPresence (persistent client kept alive, reason=%s)", reason.c_str());
    return JNI_TRUE;
}

/**
 * Full teardown strictly for BloomService.onDestroy():
 *  g_shutting_down=true -> ClearRichPresence() -> 900ms RunCallbacks() flush ->
 *  Disconnect() ONLY if OAuth-authenticated -> g_client.reset().
 */
JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeShutdown(
    JNIEnv* env, jobject, jstring jReason
) {
    const std::string reason = jstring_to_std(env, jReason);
    g_shutting_down.store(true);
    g_paused.store(true);
    g_generation.fetch_add(1);

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    if (g_client) {
        g_client->ClearRichPresence();
        g_has_last_activity = false;
        // 25 * 36 ms = 900 ms flush before tearing down
        flush_callbacks_locked(25, 36);
        if (g_oauth_authenticated.load()) {
            g_client->Disconnect();
            g_oauth_authenticated.store(false);
        }
        g_client.reset();
    }
    g_direct_rpc_active.store(false);
    g_status.store(static_cast<int>(discordpp::Client::Status::Disconnected));
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_last_teardown = reason.empty() ? "shutdown" : reason;
    }
    LOGI("Shutdown Discord client (reason=%s)", reason.c_str());
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeUpdatePresence(
    JNIEnv* env, jobject,
    jlong expectedGeneration,
    jstring jName, jint typeInt, jint statusDisplayTypeInt,
    jstring jDetails, jstring jState,
    jstring jLargeImage, jstring jLargeText,
    jstring jSmallImage, jstring jSmallText,
    jlong startEpochSec, jlong endEpochSec,
    jstring jBtn1Label, jstring jBtn1Url,
    jstring jBtn2Label, jstring jBtn2Url
) {
    // Drop stale/paused updates immediately before touching the SDK.
    if (g_shutting_down.load() || g_paused.load() || expectedGeneration != g_generation.load()) {
        return 2; // dropped stale generation
    }

    const auto activity = build_activity(
        g_app_id.load(),
        jstring_to_std(env, jName),
        typeInt,
        statusDisplayTypeInt,
        jstring_to_std(env, jDetails),
        jstring_to_std(env, jState),
        jstring_to_std(env, jLargeImage),
        jstring_to_std(env, jLargeText),
        jstring_to_std(env, jSmallImage),
        jstring_to_std(env, jSmallText),
        startEpochSec,
        endEpochSec,
        jstring_to_std(env, jBtn1Label),
        jstring_to_std(env, jBtn1Url),
        jstring_to_std(env, jBtn2Label),
        jstring_to_std(env, jBtn2Url)
    );

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    if (!g_client || g_shutting_down.load() || g_paused.load() || expectedGeneration != g_generation.load()) {
        return 2; // dropped stale generation
    }

    // Strict semantic diffing: never re-send identical activities.
    if (g_has_last_activity && g_last_activity.Equals(activity)) {
        return 1;
    }

    g_last_activity = activity;
    g_has_last_activity = true;
    g_client->UpdateRichPresence(activity, [](discordpp::ClientResult result) {
        record_rpc_result(result);
    });
    discordpp::RunCallbacks();
    return 0;
}

JNIEXPORT jboolean JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeForceTestPresence(
    JNIEnv* env, jobject, jlong appId,
    jstring jName, jstring jDetails, jstring jState, jstring jLargeImage
) {
    const std::string name = jstring_to_std(env, jName);
    const std::string details = jstring_to_std(env, jDetails);
    const std::string state = jstring_to_std(env, jState);
    const std::string large_image = jstring_to_std(env, jLargeImage);

    std::lock_guard<std::mutex> lock(g_sdk_mutex);
    if (!g_client) {
        ensure_client_locked(static_cast<uint64_t>(appId), /*oauth_mode=*/false);
        g_direct_rpc_mode.store(true);
        g_direct_rpc_active.store(true);
        g_status.store(static_cast<int>(discordpp::Client::Status::Connected));
    }
    g_paused.store(false);
    g_generation.fetch_add(1);

    const int64_t now_sec = std::chrono::duration_cast<std::chrono::seconds>(
        std::chrono::system_clock::now().time_since_epoch()).count();

    const auto activity = build_activity(
        g_app_id.load(),
        name,
        static_cast<int>(discordpp::ActivityTypes::Playing),
        static_cast<int>(discordpp::StatusDisplayTypes::Details),
        details,
        state,
        large_image,
        "Bloom Test",
        "",
        "",
        now_sec,
        0,
        "", "", "", ""
    );

    g_last_activity = activity;
    g_has_last_activity = true;
    {
        std::lock_guard<std::mutex> slock(g_state_mutex);
        g_last_result_text = "pending...";
    }
    g_client->UpdateRichPresence(activity, [](discordpp::ClientResult result) {
        record_rpc_result(result);
    });
    flush_callbacks_locked(8, 35);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeRunCallbacks(JNIEnv*, jobject) {
    std::unique_lock<std::mutex> lock(g_sdk_mutex, std::try_to_lock);
    if (!lock.owns_lock() || !g_client) return;
    process_pending_oauth_steps_locked();
    discordpp::RunCallbacks();
}

JNIEXPORT jint JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetStatus(JNIEnv*, jobject) {
    return static_cast<jint>(g_status.load());
}
JNIEXPORT jboolean JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeIsDirectRpcActive(JNIEnv*, jobject) {
    return static_cast<jboolean>(g_direct_rpc_mode.load() && g_direct_rpc_active.load());
}
JNIEXPORT jboolean JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeIsPaused(JNIEnv*, jobject) {
    return static_cast<jboolean>(g_paused.load());
}
JNIEXPORT jlong JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetGeneration(JNIEnv*, jobject) {
    return static_cast<jlong>(g_generation.load());
}
JNIEXPORT jint JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastResultCode(JNIEnv*, jobject) {
    return static_cast<jint>(g_last_result_error_code.load());
}
JNIEXPORT jint JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastResultType(JNIEnv*, jobject) {
    return static_cast<jint>(g_last_result_error_type.load());
}
JNIEXPORT jint JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastUpdateSeq(JNIEnv*, jobject) {
    return static_cast<jint>(g_last_update_seq.load());
}
JNIEXPORT jint JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetAuthSeq(JNIEnv*, jobject) {
    return static_cast<jint>(g_auth_seq.load());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastResultText(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_last_result_text.c_str());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastError(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_last_error.c_str());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetLastTeardown(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_last_teardown.c_str());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetAuthState(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_auth_state.c_str());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetAccessToken(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_access_token.c_str());
}
JNIEXPORT jstring JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetRefreshToken(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_state_mutex);
    return env->NewStringUTF(g_refresh_token.c_str());
}
JNIEXPORT jlong JNICALL Java_com_frmewtwo_bloom_discord_DiscordBridge_nativeGetTokenExpiresIn(JNIEnv*, jobject) {
    return static_cast<jlong>(g_expires_in_sec.load());
}

} // extern "C"
