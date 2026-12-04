// The library's entry point: a chat client for a model served by a PVC deployment.
package io.github.enclaveml.pvc

import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * A model served by Private Verifiable Compute (PVC). Requests travel through an OHTTP relay, so
 * the server does not learn the app's address, and are encrypted end to end to a server whose
 * attestation PVC verified.
 *
 * Operations run one at a time; a call waits for the one before it to finish.
 */
class PvcClient(private val config: PvcConfig) : AutoCloseable {
    sealed interface Status {
        data object Disconnected : Status
        data object Connecting : Status
        data object Connected : Status
        data class Failed(val message: String) : Status
    }

    /** Claims PVC verified in one source of evidence, such as `cpu`. */
    class Evidence(val source: String, val claims: JSONObject)

    private val mutex = Mutex()
    private val _status = MutableStateFlow<Status>(Status.Disconnected)
    private var handle = 0L

    @Volatile
    private var closed = false

    val status: StateFlow<Status> = _status.asStateFlow()

    /** Attests the server and opens an encrypted session, unless one is open. */
    suspend fun connect() = operation {
        if (handle != 0L) return@operation
        _status.value = Status.Connecting
        val opened = NativeClient.open(
            config.identityServerUrl, config.ohttpGatewayUrl, config.relayUrl, config.target,
        )
        try {
            NativeClient.connect(opened, config.idToken)
        } catch (e: Exception) {
            NativeClient.close(opened)
            throw e
        }
        handle = opened
        _status.value = Status.Connected
        config.log("Connected to ${config.target}")
    }

    /**
     * Sends [prompt] as a user message and emits the answer as it arrives. The server applies the
     * model's chat template.
     */
    fun generate(prompt: String, maxTokens: Int = 128): Flow<String> = channelFlow {
        require(prompt.isNotBlank()) { "The prompt is empty" }
        mutex.withLock {
            withContext(Dispatchers.IO) {
                check(handle != 0L && !closed) { "Not connected; call connect() first" }
                try {
                    NativeClient.chat(handle, chatRequest(prompt, maxTokens)) { text ->
                        !closed && trySendBlocking(text).isSuccess
                    }
                } finally {
                    releaseIfClosed()
                }
            }
        }
    }

    /**
     * Asks the connected server for fresh evidence, bound to a new random nonce, and returns the
     * claims PVC verified in it: one [Evidence] per source, such as the CPU and each GPU. It
     * does not change the session or [status].
     */
    suspend fun attest(): List<Evidence> = mutex.withLock {
        withContext(Dispatchers.IO) {
            check(handle != 0L && !closed) { "Not connected; call connect() first" }
            val nonce = Base64.getEncoder().encodeToString(ByteArray(64).also { SecureRandom().nextBytes(it) })
            val pairs = JSONArray(NativeClient.attest(handle, nonce))
            List(pairs.length()) { i ->
                val pair = pairs.getJSONArray(i)
                Evidence(source = pair.getString(1), claims = pair.getJSONObject(0))
            }
        }
    }

    /** Ends the session. A later [connect] opens a new one. */
    suspend fun disconnect() = operation {
        release()
        _status.value = Status.Disconnected
    }

    /** Ends the session, now or when the running operation ends. The client cannot be used again. */
    override fun close() {
        closed = true
        if (mutex.tryLock()) {
            try {
                release()
            } finally {
                mutex.unlock()
            }
        }
        _status.value = Status.Disconnected
    }

    /** Runs [block] on a background thread, one operation at a time, reporting failures in [status]. */
    private suspend fun <T> operation(block: () -> T): T = mutex.withLock {
        withContext(Dispatchers.IO) {
            check(!closed) { "The client is closed" }
            try {
                block()
            } catch (e: Exception) {
                _status.value = Status.Failed(e.message ?: e.javaClass.simpleName)
                throw e
            } finally {
                releaseIfClosed()
            }
        }
    }

    /** Finishes a [close] that came while an operation was running. */
    private fun releaseIfClosed() {
        if (closed) {
            release()
            _status.value = Status.Disconnected
        }
    }

    /** Frees the native client. Call only while holding [mutex]. */
    private fun release() {
        if (handle != 0L) {
            NativeClient.close(handle)
            handle = 0L
        }
    }

    private fun chatRequest(prompt: String, maxTokens: Int): String = JSONObject()
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        .put("max_tokens", maxTokens)
        .put("stream", true)
        .toString()
}
