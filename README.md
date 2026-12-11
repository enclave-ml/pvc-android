# pvc-android

Android library for using a model served by
[Private Verifiable Compute](https://github.com/enclave-ml/private-verifiable-compute)
(PVC). Prompts go through an anonymising relay, encrypted to a server whose
attestation PVC verified.

## Get started

**[Startup guide](docs/startup-guide.md)**: run the demo app against PVC on minikube.

<img src="docs/images/app-chat.png" width="300" alt="The demo app answering a prompt from the PVC server"> <img src="docs/images/app-protection.png" width="300" alt="The demo app's Protection tab: the claims in the server's attestation">

The demo on a Pixel, with PVC on minikube: the app connects, receives the server's attestation evidence and sends a prompt. The test cluster has no TEE hardware, so the evidence is a sample.

https://github.com/user-attachments/assets/5e79428f-e5d0-4f35-a660-06e1cbb2ad37


```kotlin
val client = PvcClient(PvcConfig(identityUrl, gatewayUrl, relayUrl, target))
client.connect()
client.generate("Why is the sky blue?").collect { print(it) }
```

## Docs

- [Building and using the library](docs/android-library.md), [tests](docs/testing.md)
- [How it works](docs/architecture.md), [security](docs/security.md)

Apache-2.0
