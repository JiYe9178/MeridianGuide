// Deliberately incompatible test DLL. Never copied into a release artifact.
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_jiye9178_meridianguide_NativeGuide_nativeAbiVersion(
    _env: *mut std::ffi::c_void,
    _class: *mut std::ffi::c_void,
) -> i32 {
    99
}
