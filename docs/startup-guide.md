# Startup guide

Run the demo app against a PVC deployment. Run every command from the
repository root.

You need Docker, `adb`, and a phone with USB debugging.

## 1. Run PVC

Follow PVC's guide for one of:

- [Minikube](https://github.com/enclave-ml/private-verifiable-compute/blob/main/docs/minikube.md),
  on your computer. It has no real TEE and uses sample evidence, so it only
  shows the flow.
- [Google Cloud](https://github.com/enclave-ml/private-verifiable-compute/blob/main/docs/gcp.md),
  with a real TEE.

## 2. Build and install the app

Once, get the code and build the image that builds Android apps:

```bash
git clone --recurse-submodules https://github.com/enclave-ml/pvc-android
cd pvc-android
docker build --platform linux/amd64 -t android-builder https://github.com/enclave-ml/attested-model-delivery.git#main:builder
```

Build the app and install it:

```bash
./builder/build.sh ./gradlew :demo:assembleDebug
adb install demo/build/outputs/apk/debug/demo-debug.apk
```

## 3. Connect

- **Minikube:** run this and keep it running. It lets the phone reach PVC
  over USB and prints the target:

  ```bash
  tools/minikube-forward.sh
  ```

- **Google Cloud:** `kubectl get services` shows the public addresses, and
  this prints the target:

  ```bash
  kubectl get configmap pvc-configmap -o jsonpath='{.data.target}'
  ```

The app's **Server** settings start with minikube's addresses and target; for
Google Cloud, enter yours.

<img src="images/app-server.png" width="300" alt="The app's Server settings with minikube's defaults">

Tap **Connect**, then send a prompt. The Protection tab shows the claims in the
server's attestation, and the Log tab any errors.
