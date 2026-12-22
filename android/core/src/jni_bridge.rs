use crate::{decode::Decoder, dsp::{Dsp, Parameters}};
use jni::{JNIEnv, objects::{GlobalRef, JClass, JFloatArray, JObject, JString}, sys::{jboolean, jfloat, jfloatArray, jint, jlong, jlongArray, jstring}};
use std::{collections::HashMap, path::Path, sync::{Mutex, OnceLock, atomic::{AtomicI64, Ordering}}, time::Duration};

struct Session { decoder: Decoder, params: Parameters, dsp: Dsp }
static SESSIONS: OnceLock<Mutex<HashMap<i64, Session>>> = OnceLock::new();
static APP: OnceLock<GlobalRef> = OnceLock::new();
static NEXT: AtomicI64 = AtomicI64::new(1);
fn sessions() -> &'static Mutex<HashMap<i64, Session>> { SESSIONS.get_or_init(Default::default) }
fn call<T: Copy>(env: &mut JNIEnv, fallback: T, f: impl FnOnce(&mut JNIEnv) -> anyhow::Result<T>) -> T {
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| f(env))) {
        Ok(Ok(value)) => value,
        result => {
            let msg = match result { Ok(Err(e)) => e.to_string(), _ => "Aeri native operation panicked".into() };
            if !env.exception_check().unwrap_or(true) { let _ = env.throw_new("java/lang/IllegalStateException", msg); }
            fallback
        }
    }
}
fn string(env: &mut JNIEnv, input: &JString) -> anyhow::Result<String> { Ok(env.get_string(input)?.into()) }

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_initializeNative(mut env: JNIEnv, _: JClass, app: JObject, dir: JString, lang: JString) {
    call(&mut env, (), |env| {
        let vm = env.get_java_vm()?;
        let context = env.new_global_ref(app)?;
        APP.get_or_init(|| {
            // Application context retained for the lifetime of the native library.
            unsafe { ndk_context::initialize_android_context(vm.get_java_vm_pointer().cast(), context.as_obj().as_raw().cast()); }
            context
        });
        let dir = string(env, &dir)?;
        let lang = string(env, &lang)?;
        crate::platform::initialize(Path::new(&dir), (!lang.is_empty()).then_some(lang.as_str()))
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_themesJson(mut env: JNIEnv, _: JClass) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let themes: Vec<_> = crate::preset::all().iter().map(|p| serde_json::json!({"id": p.id, "name": p.name})).collect();
        Ok(env.new_string(serde_json::to_string(&themes)?)?.into_raw())
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_themeJson(mut env: JNIEnv, _: JClass, id: JString) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let id = string(env, &id)?;
        let json = crate::theme::preset_json(&id).ok_or_else(|| anyhow::anyhow!("unknown built-in theme"))?;
        crate::preset::set_active(&id);
        Ok(env.new_string(json)?.into_raw())
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_openDecoder(mut env: JNIEnv, _: JClass, path: JString, duration: jlong) -> jlong {
    call(&mut env, 0, |env| {
        let path = string(env, &path)?;
        let decoder = Decoder::open(Path::new(&path), duration.max(0) as u64)?;
        let params = Parameters::default();
        let dsp = Dsp::new(&params, decoder.rate_hz(), decoder.channel_count())?;
        let id = NEXT.fetch_add(1, Ordering::Relaxed);
        sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?.insert(id, Session { decoder, params, dsp });
        Ok(id)
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_decoderInfo(mut env: JNIEnv, _: JClass, handle: jlong) -> jlongArray {
    call(&mut env, std::ptr::null_mut(), |env| {
        let map = sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?;
        let s = map.get(&handle).ok_or_else(|| anyhow::anyhow!("decoder closed"))?;
        let data = [s.decoder.rate_hz() as i64, s.decoder.channel_count() as i64, s.decoder.duration().map_or(-1, |d| d.as_millis().min(i64::MAX as u128) as i64)];
        let out = env.new_long_array(3)?;
        env.set_long_array_region(&out, 0, &data)?;
        Ok(out.into_raw())
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_readPcm(mut env: JNIEnv, _: JClass, handle: jlong, count: jint) -> jfloatArray {
    call(&mut env, std::ptr::null_mut(), |env| {
        let mut map = sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?;
        let s = map.get_mut(&handle).ok_or_else(|| anyhow::anyhow!("decoder closed"))?;
        anyhow::ensure!(count >= s.decoder.channel_count() as i32, "buffer smaller than a frame");
        let mut samples = s.decoder.read(count as usize);
        s.dsp.process(&mut samples)?;
        let out = env.new_float_array(samples.len() as i32)?;
        env.set_float_array_region(&out, 0, &samples)?;
        Ok(out.into_raw())
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_seek(mut env: JNIEnv, _: JClass, handle: jlong, millis: jlong) {
    call(&mut env, (), |_| {
        let mut map = sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?;
        let s = map.get_mut(&handle).ok_or_else(|| anyhow::anyhow!("decoder closed"))?;
        s.decoder.seek(Duration::from_millis(millis.max(0) as u64))?;
        s.dsp = Dsp::new(&s.params, s.decoder.rate_hz(), s.decoder.channel_count())?;
        Ok(())
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_setEq(mut env: JNIEnv, _: JClass, handle: jlong, enabled: jboolean, gains: JFloatArray, no_clip: jboolean) {
    call(&mut env, (), |env| {
        anyhow::ensure!(env.get_array_length(&gains)? == 10, "expected ten bands");
        let mut values = [0.0f32; 10];
        env.get_float_array_region(&gains, 0, &mut values)?;
        anyhow::ensure!(values.iter().all(|v| v.is_finite()), "non-finite EQ gain");
        let map = sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?;
        let s = map.get(&handle).ok_or_else(|| anyhow::anyhow!("decoder closed"))?;
        s.params.eq.set_over(enabled != 0, &values, no_clip != 0, 0);
        Ok(())
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_closeDecoder(mut env: JNIEnv, _: JClass, handle: jlong) {
    call(&mut env, (), |_| {
        sessions().lock().map_err(|_| anyhow::anyhow!("decoder lock poisoned"))?.remove(&handle);
        Ok(())
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_exportPlaylist(mut env: JNIEnv, _: JClass, path: JString, title: JString, id: JString, description: JString, tracks: JString) {
    call(&mut env, (), |env| {
        let path = string(env, &path)?;
        let title = string(env, &title)?;
        let id = string(env, &id)?;
        let desc = string(env, &description)?;
        let tracks: Vec<crate::model::Track> = serde_json::from_str(&string(env, &tracks)?)?;
        crate::platform::export_playlist(Path::new(&path), &title, &id, (!desc.is_empty()).then_some(desc.as_str()), &tracks)
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_playFile(mut env: JNIEnv, _: JClass, path: JString, duration: jlong) {
    call(&mut env, (), |env| {
        anyhow::ensure!(APP.get().is_some(), "initialize first");
        crate::output::play_file(string(env, &path)?.into(), duration.max(0) as u64)
    });
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_playbackCommand(mut env: JNIEnv, _: JClass, command: jint, value: jlong) -> jlong {
    call(&mut env, -1, |_| {
        anyhow::ensure!(APP.get().is_some(), "initialize first");
        match command {
            0 => crate::output::pause()?,
            1 => crate::output::resume()?,
            2 => crate::output::seek(Duration::from_millis(value.max(0) as u64))?,
            3 => crate::output::stop()?,
            4 => return crate::output::status(),
            5 => crate::output::release(),
            _ => anyhow::bail!("unknown command"),
        }
        Ok(0)
    })
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_setPlaybackVolume(mut env: JNIEnv, _: JClass, value: jfloat) {
    call(&mut env, (), |_| {
        anyhow::ensure!(APP.get().is_some(), "initialize first");
        crate::output::volume(value)
    });
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_setPlaybackEq(mut env: JNIEnv, _: JClass, enabled: jboolean, gains: JFloatArray, no_clip: jboolean) {
    call(&mut env, (), |env| {
        anyhow::ensure!(APP.get().is_some(), "initialize first");
        anyhow::ensure!(env.get_array_length(&gains)? == 10, "expected ten bands");
        let mut values = [0.0f32; 10];
        env.get_float_array_region(&gains, 0, &mut values)?;
        crate::output::eq(enabled != 0, values, no_clip != 0)
    });
}

// Original Aeri search and result structures; no audio playback is implied.
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_searchMusic(
    mut env: JNIEnv, _: JClass, query: JString, kind: JString, signed_in: jboolean
) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let query = string(env, &query)?;
        let kind = string(env, &kind)?;
        let result = crate::catalog::search(&query, &kind, signed_in != 0)?;
        Ok(env.new_string(result)?.into_raw())
    })
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_searchMore(
    mut env: JNIEnv, _: JClass, token: JString, signed_in: jboolean
) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let token = string(env, &token)?;
        Ok(env.new_string(crate::catalog::more(&token, signed_in != 0)?)?.into_raw())
    })
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_searchLead(
    mut env: JNIEnv, _: JClass, query: JString, signed_in: jboolean
) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let query = string(env, &query)?;
        Ok(env.new_string(crate::catalog::lead(&query, signed_in != 0)?)?.into_raw())
    })
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_setMusicLocale(
    mut env: JNIEnv, _: JClass, language: JString, country: JString
) {
    call(&mut env, (), |env| crate::catalog::locale(&string(env, &language)?, &string(env, &country)?));
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_setMusicRestricted(
    mut env: JNIEnv, _: JClass, enabled: jboolean
) {
    call(&mut env, (), |_| crate::catalog::restricted(enabled != 0));
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_musicDetail(mut env: JNIEnv, _: JClass, kind: JString, id: JString, signed_in: jboolean) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let kind = string(env, &kind)?;
        let id = string(env, &id)?;
        Ok(env.new_string(crate::catalog::detail(&kind, &id, signed_in != 0)?)?.into_raw())
    })
}
#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_playlistMore(mut env: JNIEnv, _: JClass, token: JString, signed_in: jboolean) -> jstring {
    call(&mut env, std::ptr::null_mut(), |env| {
        let token = string(env, &token)?;
        Ok(env.new_string(crate::catalog::playlist_more(&token, signed_in != 0)?)?.into_raw())
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_byan_aeri_compat_NativeCore_playHttps(mut env: JNIEnv, _: JClass, url: JString, duration: jlong) {
    call(&mut env, (), |env| {
        anyhow::ensure!(APP.get().is_some(), "initialize first");
        crate::output::play_https(&string(env, &url)?, duration.max(0) as u64)
    })
}
