# Tests

None of these need a phone or PVC. Run them from the repository root.

Rust bridge (needs Rust):

```bash
(cd bridge && cargo test --locked)
```

Android library and demo app, built in the builder image:

```bash
./builder/build.sh ./gradlew :demo:assembleDebug
```
