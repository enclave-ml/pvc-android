# Building and using the library

## Build

Get the code and the builder image as in step 2 of the
[startup guide](startup-guide.md#2-build-and-install-the-app), then:

```bash
./builder/build.sh ./gradlew :pvc:assembleRelease
```

This gives `library/build/outputs/aar/pvc-release.aar`. The first build takes
several minutes, because it builds OpenSSL and the Rust crates. You can also
include the `library` module in your Gradle build. It needs `arm64-v8a` and
API 29.

For Apple Silicon Macs and proxies, see the builder image's
[building guide](https://github.com/enclave-ml/attested-model-delivery/blob/main/docs/building.md).

## Use

```kotlin
val client = PvcClient(
    PvcConfig(
        identityServerUrl = "https://identity.example.com",
        ohttpGatewayUrl = "https://gateway.example.com",
        relayUrl = "https://relay.example.com",
        target = "pvc-tee-server:9000",
        idToken = null, // an OAuth ID token, if the identity server requires one
    ),
)

lifecycleScope.launch {
    client.connect()
    client.generate("Why is the sky blue?", maxTokens = 256).collect { piece -> answer.append(piece) }
}
```

- `connect()` attests the server and opens a session; it does nothing if one
  is open. `disconnect()` ends it.
- `generate()` sends the prompt as one user message; the server applies the
  model's chat template. Cancelling the collection stops the answer.
- `attest()` asks the connected server for fresh evidence and returns the
  claims PVC verified in it, one `Evidence(source, claims)` per source, such
  as `cpu`. It does not check them against anything; see
  [security](security.md).
- `status` is a `StateFlow`: `Disconnected`, `Connecting`, `Connected` or
  `Failed(message)`.
- Calls run one at a time on a background thread, so they are safe to call
  from the main thread. Errors are thrown as exceptions, mostly `IOException`.
- `close()` frees the native client, at once or when the running call ends.

