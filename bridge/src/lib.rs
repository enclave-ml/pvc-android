//! JNI functions for the Kotlin object `io.github.enclaveml.pvc.NativeClient`.
//!
//! A handle is a boxed [`Client`]. The Kotlin side uses a handle from one thread at a time and
//! closes it exactly once. Errors become a Java `IOException`.

mod client;
mod completion;

use anyhow::{Result, anyhow, ensure};
use client::{Client, Endpoints};
use jni::JNIEnv;
use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jlong, jstring};

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_enclaveml_pvc_NativeClient_open<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    identity_server: JString<'a>,
    ohttp_gateway: JString<'a>,
    relay: JString<'a>,
    target: JString<'a>,
) -> jlong {
    let result = (|| -> Result<jlong> {
        let endpoints = Endpoints {
            identity_server: env.get_string(&identity_server)?.into(),
            ohttp_gateway: env.get_string(&ohttp_gateway)?.into(),
            relay: env.get_string(&relay)?.into(),
            target: env.get_string(&target)?.into(),
        };
        let client = Client::open(endpoints)?;
        Ok(Box::into_raw(Box::new(client)) as jlong)
    })();
    result.unwrap_or_else(|error| {
        throw(&mut env, &error);
        0
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_enclaveml_pvc_NativeClient_connect<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    handle: jlong,
    id_token: JString<'a>,
) {
    let result = (|| -> Result<()> {
        let id_token = if id_token.is_null() {
            None
        } else {
            Some(env.get_string(&id_token)?.into())
        };
        client(handle)?.connect(id_token)
    })();
    if let Err(error) = result {
        throw(&mut env, &error);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_enclaveml_pvc_NativeClient_attest<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    handle: jlong,
    nonce: JString<'a>,
) -> jstring {
    let result = (|| -> Result<jstring> {
        let nonce: String = env.get_string(&nonce)?.into();
        let claims = client(handle)?.attest(nonce)?;
        Ok(env.new_string(claims)?.into_raw())
    })();
    result.unwrap_or_else(|error| {
        throw(&mut env, &error);
        std::ptr::null_mut()
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_enclaveml_pvc_NativeClient_chat<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    handle: jlong,
    request: JString<'a>,
    sink: JObject<'a>,
) {
    let result = (|| -> Result<()> {
        let request: String = env.get_string(&request)?.into();
        client(handle)?.chat(request.as_bytes(), |text| {
            call_boolean(&mut env, &sink, "onText", text)
        })
    })();
    if let Err(error) = result {
        throw(&mut env, &error);
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_enclaveml_pvc_NativeClient_close(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        // SAFETY: the handle came from `open`, and Kotlin closes it once, when no call uses it.
        drop(unsafe { Box::from_raw(handle as *mut Client) });
    }
}

fn client<'a>(handle: jlong) -> Result<&'a mut Client> {
    ensure!(handle != 0, "the client is closed");
    // SAFETY: the handle came from `open` and is not closed, and Kotlin uses it from one thread at a time.
    Ok(unsafe { &mut *(handle as *mut Client) })
}

/// Calls `object.method(String): boolean`.
fn call_boolean(env: &mut JNIEnv, object: &JObject, method: &str, argument: &str) -> Result<bool> {
    let argument = env.new_string(argument)?;
    let result = env.call_method(
        object,
        method,
        "(Ljava/lang/String;)Z",
        &[JValue::Object(&argument)],
    );
    env.delete_local_ref(argument)?;
    match result {
        Ok(value) => Ok(value.z()?),
        Err(error) => {
            if env.exception_check()? {
                env.exception_clear()?;
            }
            Err(anyhow!("{method} failed: {error}"))
        }
    }
}

fn throw(env: &mut JNIEnv, error: &anyhow::Error) {
    // An exception may be pending already, for example from a failed JNI call.
    if !env.exception_check().unwrap_or(true) {
        let _ = env.throw_new("java/io/IOException", format!("{error:#}"));
    }
}
