use jni::{
    JNIEnv,
    objects::{JClass, JString},
    sys::{jint, jstring},
};
use std::{
    panic::{AssertUnwindSafe, catch_unwind},
    ptr,
};

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_jiye9178_meridianguide_NativeGuide_nativeAbiVersion(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jint {
    1
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_jiye9178_meridianguide_NativeGuide_nativeRender<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    input: JString<'local>,
) -> jstring {
    // No Rust unwinding or JNI references survive this boundary.
    catch_unwind(AssertUnwindSafe(|| {
        let input: String = env.get_string(&input).ok()?.into();
        let output = crate::render_json(&input).ok()?;
        Some(env.new_string(output).ok()?.into_raw())
    }))
    .ok()
    .flatten()
    .unwrap_or(ptr::null_mut())
}
