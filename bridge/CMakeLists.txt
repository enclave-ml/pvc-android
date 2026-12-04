# Builds libpvc_bridge.so: the Rust bridge and PVC's client. Called by the library's Gradle build
# through the NDK.
cmake_minimum_required(VERSION 3.22.1)
project(pvc_bridge LANGUAGES C)

if(NOT ANDROID)
    message(FATAL_ERROR "Build the bridge through the Android NDK (the pvc Gradle module)")
endif()

# Cargo builds the Rust part as a static library, linked with the NDK's clang for this API level.
find_program(CARGO cargo HINTS "$ENV{HOME}/.cargo/bin" "$ENV{CARGO_HOME}/bin" REQUIRED)
get_filename_component(NDK_BIN "${CMAKE_C_COMPILER}" DIRECTORY)
string(REGEX REPLACE "^android-" "" API_LEVEL "${ANDROID_PLATFORM}")
set(NDK_CLANG "${NDK_BIN}/aarch64-linux-android${API_LEVEL}-clang")
if(NOT EXISTS "${NDK_CLANG}")
    message(FATAL_ERROR "No NDK compiler for API ${API_LEVEL}: ${NDK_CLANG}")
endif()

set(RUST_TARGET aarch64-linux-android)
set(RUST_TARGET_DIR "${CMAKE_BINARY_DIR}/cargo")
set(RUST_LIBRARY "${RUST_TARGET_DIR}/${RUST_TARGET}/release/libpvc_bridge.a")
file(GLOB_RECURSE RUST_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/src/*.rs")
add_custom_command(
    OUTPUT "${RUST_LIBRARY}"
    # CC, AR and RANLIB build the vendored OpenSSL.
    COMMAND ${CMAKE_COMMAND} -E env
        "CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=${NDK_CLANG}"
        "CC_aarch64_linux_android=${NDK_CLANG}"
        "AR_aarch64_linux_android=${NDK_BIN}/llvm-ar"
        "RANLIB_aarch64_linux_android=${NDK_BIN}/llvm-ranlib"
        "CARGO_TARGET_DIR=${RUST_TARGET_DIR}"
        "${CARGO}" build --locked --release --target ${RUST_TARGET}
        --manifest-path "${CMAKE_CURRENT_SOURCE_DIR}/Cargo.toml"
    DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/Cargo.toml" "${CMAKE_CURRENT_SOURCE_DIR}/Cargo.lock" ${RUST_SOURCES}
    VERBATIM)
add_custom_target(bridge_rust DEPENDS "${RUST_LIBRARY}")

add_library(pvc_bridge SHARED jni_onload.c)
add_dependencies(pvc_bridge bridge_rust)
target_compile_options(pvc_bridge PRIVATE -Wall -Wextra)
target_link_libraries(pvc_bridge PRIVATE
    -Wl,--whole-archive "${RUST_LIBRARY}" -Wl,--no-whole-archive
    log dl m)
# Export only the JNI functions, so the linker can drop unused Rust code.
# Android 15+ needs 16 KB page alignment.
target_link_options(pvc_bridge PRIVATE
    -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map -Wl,--gc-sections
    -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384)
set_property(TARGET pvc_bridge APPEND PROPERTY LINK_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
