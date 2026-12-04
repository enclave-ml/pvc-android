# How it works

Three parts on the phone, each in its own folder: the Kotlin library, a Rust
bridge, and PVC's own client from a fork.

![The app's layers on the phone and the PVC deployment](images/components.svg)

Each connection and request goes like this:

![One request: token, attestation, Noise session, prompt](images/request-sequence.svg)

1. The client gets an anonymous token from the identity server (a blind
   signature, so the token cannot be linked to the app).
2. Every request is OHTTP-encrypted to the gateway and sent through the
   relay. The relay sees the app's address but not the request; the gateway
   sees the request but not the address.
3. The client asks the target for attestation evidence, bound to the key the
   target signs its handshake with. PVC verifies the evidence.
4. Only then does the client open a Noise session with the target. Prompts and
   answers are encrypted inside it, end to end.

If the target forgets the session, PVC repeats steps 3 and 4. What the
attestation shows, and what it does not, is in [security.md](security.md).

## Library (`library/`, Kotlin)

| File | Does |
| --- | --- |
| `PvcClient.kt` | The public API: connect, generate, attest. Runs one operation at a time on a background thread and reports `status` |
| `PvcConfig.kt` | Endpoints and token |
| `NativeClient.kt` | The JNI functions and the callback the bridge makes |

The library does no networking or cryptography itself; the bridge does. Its
Gradle build also builds the bridge, so the AAR contains `libpvc_bridge.so`.

## Bridge (`bridge/`, Rust)

| File | Does |
| --- | --- |
| `lib.rs` | The JNI functions: handles, strings, callbacks, errors |
| `client.rs` | One `pvc-client-core` client and its Tokio runtime, behind blocking calls |
| `completion.rs` | Reads the streamed answer (server-sent events) into pieces of text |

`CMakeLists.txt` runs Cargo, which links PVC's client statically into
`libpvc_bridge.so`. Only the JNI functions are exported (`exports.map`), so
the linker drops unused code. Android has no system OpenSSL, so the bridge
builds its own. `Cargo.lock` pins every crate; the PVC workspace's lock file
is not used.

## PVC fork (`third_party/private-verifiable-compute`)

A fork of PVC that changes only how it builds:

- Intel TDX quotes are verified with `dcap-qvl` instead of Intel's native
  library, which does not exist for Android (in the `trustee` submodule).
- A `derive_more` import fix in `blind-rsa-signatures` (its submodule).

## Demo (`demo/`)

| File | Does |
| --- | --- |
| `MainActivity.kt` | The only screen: Server settings, Connect, the chat, the Protection tab with the server's claims, and the log |
| `ChatView.kt` | The chat bubbles |

## Tools

| Tool | Does |
| --- | --- |
| `builder/build.sh` | Runs a build in the builder container ([building and using the library](android-library.md)) |
| `tools/minikube-forward.sh` | Lets a phone on USB reach PVC on minikube ([startup guide](startup-guide.md)) |
