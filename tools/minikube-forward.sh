#!/usr/bin/env bash
# Lets a phone on USB reach PVC running on minikube: forwards PVC's identity server, gateway and
# relay to this computer, and from the phone with adb reverse, on the ports the demo app uses
# by default. Prints the target to enter in the app. Keep it running; Ctrl-C stops it.
set -euo pipefail

# PVC's service names end in these words, after an optional prefix.
service() {
    kubectl get services -o name | grep -E "(/|-)$1\$" | head -n 1 ||
        { echo "No PVC $1 service. Is PVC running, and kubectl pointing at it?" >&2; exit 1; }
}
identity="$(service identity-server)"
gateway="$(service privacy-gateway)"
relay="$(service relay)"

trap 'kill $(jobs -p) 2>/dev/null || true' EXIT
kubectl port-forward "$identity" 8000:8000 >/dev/null &
kubectl port-forward "$gateway" 8082:8000 >/dev/null &
kubectl port-forward "$relay" 8787:8787 >/dev/null &
for port in 8000 8082 8787; do adb reverse "tcp:$port" "tcp:$port" >/dev/null; done

echo "Target: $(kubectl get configmap pvc-configmap -o jsonpath='{.data.target}')"
echo "Forwarding to the phone. Keep this running; Ctrl-C stops it."
wait
