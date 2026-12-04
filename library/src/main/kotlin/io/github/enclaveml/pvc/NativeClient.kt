// JNI functions of libpvc_bridge.so (bridge/src/lib.rs), and the callbacks it makes.
package io.github.enclaveml.pvc

/** One handle per PVC client. Calls block; use a handle from one thread at a time. */
internal object NativeClient {
    init {
        System.loadLibrary("pvc_bridge")
    }

    /** Fetches the gateway's OHTTP key and returns a handle. */
    @JvmStatic external fun open(
        identityServerUrl: String,
        ohttpGatewayUrl: String,
        relayUrl: String,
        target: String,
    ): Long

    /** Verifies the server's attestation and opens a session. */
    @JvmStatic external fun connect(handle: Long, idToken: String?)

    /** Returns the claims of fresh, verified evidence bound to [nonce] (64 bytes, base64), as JSON. */
    @JvmStatic external fun attest(handle: Long, nonce: String): String

    /** Sends an OpenAI-style chat request and passes the answer to [sink] as it arrives. */
    @JvmStatic external fun chat(handle: Long, request: String, sink: TextSink)

    @JvmStatic external fun close(handle: Long)
}

/** Receives the answer piece by piece; returns false to stop. */
internal fun interface TextSink {
    fun onText(text: String): Boolean
}
