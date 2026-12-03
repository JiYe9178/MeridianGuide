#[cfg(all(windows, target_arch = "x86_64"))]
mod fixture {
    use jni::{
        JNIEnv,
        objects::{JClass, JString},
        sys::jstring,
    };

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_io_github_jiye9178_meridianguide_NativeGuide_nativeAbiVersion(
        _env: JNIEnv<'_>,
        _class: JClass<'_>,
    ) -> i32 {
        1
    }

    #[unsafe(no_mangle)]
    pub extern "system" fn Java_io_github_jiye9178_meridianguide_NativeGuide_nativeRender<
        'local,
    >(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        request: JString<'local>,
    ) -> jstring {
        // A valid first page, then a failure after a real UI tab change.
        let response = env.get_string(&request).ok().and_then(|request| {
            let json: String = request.into();
            let parsed: serde_json::Value = serde_json::from_str(&json).ok()?;
            (parsed["page"] == "today").then_some(TODAY)
        });
        response
            .and_then(|json| env.new_string(json).ok())
            .map_or(std::ptr::null_mut(), JString::into_raw)
    }

    const TODAY: &str = r#"{
        "activeTab":"today", "subtitle":{"key":"subtitle.today"},
        "tabs":[{"id":"today", "label":{"key":"tab.today"}, "cloth":"INDIGO"},
                {"id":"health", "label":{"key":"tab.health"}, "cloth":"CINNABAR"}],
        "sections":[], "actions":[], "status":null
    }"#;
}
