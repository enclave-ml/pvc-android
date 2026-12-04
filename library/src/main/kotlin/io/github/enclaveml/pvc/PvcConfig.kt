// Settings for a PvcClient.
package io.github.enclaveml.pvc

import android.util.Log
import java.net.URI

data class PvcConfig(
    /** Issues the anonymous tokens that authorise requests. */
    val identityServerUrl: String,
    /** Decrypts the OHTTP requests and forwards them to [target]. */
    val ohttpGatewayUrl: String,
    /** Forwards the encrypted requests to the gateway, hiding the app's address from it. */
    val relayUrl: String,
    /** The inference service behind the gateway, as `host[:port]`. The app never contacts it directly. */
    val target: String,
    /** OAuth ID token for the identity server, if it requires one. */
    val idToken: String? = null,
    /** Receives progress messages. Called from background threads. */
    val log: (String) -> Unit = { Log.i("PvcClient", it) },
) {
    init {
        listOf(identityServerUrl, ohttpGatewayUrl, relayUrl).forEach { url ->
            val uri = runCatching { URI(url) }.getOrNull()
            require(uri != null && uri.scheme in setOf("http", "https") && !uri.host.isNullOrEmpty() && uri.userInfo == null) {
                "Not an http(s) URL without credentials: $url"
            }
        }
        require(target.isNotBlank() && "/" !in target && "@" !in target) {
            "The target is host[:port], without a scheme or path: $target"
        }
    }

    override fun toString() =
        "PvcConfig(identityServerUrl=$identityServerUrl, ohttpGatewayUrl=$ohttpGatewayUrl, relayUrl=$relayUrl, target=$target)"
}
