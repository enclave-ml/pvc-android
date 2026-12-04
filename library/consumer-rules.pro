# The bridge calls these by name over JNI.
-keep class io.github.enclaveml.pvc.NativeClient { native <methods>; }
-keep interface io.github.enclaveml.pvc.ClaimsCheck { *; }
-keep interface io.github.enclaveml.pvc.TextSink { *; }
