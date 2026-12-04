// The only C source of libpvc_bridge.so: tells the JVM which JNI version the Rust functions use.
#include <jni.h>

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm;
    (void)reserved;
    return JNI_VERSION_1_6;
}
