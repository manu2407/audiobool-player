use crate::store::get_store;
use crate::{get_string, to_json_jstring};
use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setSetting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
    value: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_string(&mut env, &value).and_then(|value| {
            get_store()
                .and_then(|store| store.set_setting(key, value).map_err(|e| e.to_string()))
                .map(|_| "ok".to_string())
        })
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_setting(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
) -> jstring {
    let result = get_string(&mut env, &key).and_then(|key| {
        get_store().and_then(|store| store.setting(key).map_err(|e| e.to_string()))
    });

    to_json_jstring(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_shrovia_player_bridge_NativeBridge_allSettings(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let result = get_store().and_then(|store| store.all_settings().map_err(|e| e.to_string()));

    to_json_jstring(&mut env, result)
}
