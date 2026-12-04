# Security

## What it protects

- **The prompt and answer**, from everyone but the attested server: they are
  encrypted in a Noise session whose key the server's attestation covers.
- **The app's identity**, from the server: the relay hides the app's address,
  and the identity server's tokens are blind-signed, so they cannot be linked
  to the app.

It does not hide from the relay that the app uses PVC, or protect anything on
the phone itself.

## What the attestation shows

PVC checks that the server's evidence is genuine (signed by the TEE hardware)
and fresh (bound to the key of this handshake), on every handshake. It does
not check which software the evidence describes, so a genuine TEE running
other code would also pass. As in PVC's own clients, comparing the
measurements with the deployment you trust is left to people: PVC's web
client shows them (MR_TD, RTMR0 to RTMR3), and so does the demo's Protection
tab, from fresh evidence that `attest()` requests.

PVC logs and skips device evidence that fails to verify, so a connection can
succeed without the GPU's evidence. On minikube, the evidence is PVC's sample
evidence, which anyone can produce.
