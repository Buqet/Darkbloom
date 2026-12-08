# Darkbloom Keyboard — Android IME starter

Native Android input method prototype based on the supplied dark/purple visual reference. The IME service and custom Canvas keyboard are Kotlin; the computational core is a Rust `cdylib` exposed through JNI.

## Current MVP
- Russian 3-row keyboard with suggestion strip, space/language key, punctuation and enter/backspace controls.
- Android `InputMethodService` registered in the manifest and subtype metadata for Russian/English.
- Rust JNI functions for prefix suggestions, a tiny demonstration autocorrect map, Cyrillic-to-Latin transliteration, and a swipe-decoder extension point.
- No network permission: input stays on-device.

## Build
Requires Android Studio/SDK, JDK 17, Android NDK, Rust, and `cargo-ndk`.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
cd rust-core
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release
cd ..
gradle assembleDebug
```

The generated JNI libraries go in `app/src/main/jniLibs/<abi>/libdarkbloom_core.so`. A Gradle wrapper is not included; open this directory in Android Studio or generate one with `gradle wrapper`.

## Important next steps
1. Replace the sample word list/correction map with a licensed offline lexicon and frequency/ngram model; persist learned words locally with explicit privacy controls.
2. Implement a spatial swipe decoder (trace normalization, candidate path scoring and language-model reranking). The current swipe function intentionally returns no word.
3. Wire `NativeEngine.suggest` into live composing text and candidate taps; tune candidate replacement around cursor/composing spans and editor actions.
4. Add English layouts, shift/symbol states, long-press alternate characters, emoji picker, accessibility descriptions, keyboard-height settings and tests.
5. Validate adaptive sizing, landscape/tablet layouts, password fields, incognito editors and Android API-version behavior on devices.

## Enable on device
Install the APK, then Android Settings → System → Languages & input → On-screen keyboard → Manage keyboards → enable **Darkbloom Keyboard**. Select it from the input-method switcher.

This is a development starter, not a production-ready predictive keyboard. The provided candidate text on the Canvas strip is currently visual demo content; the Rust engine is a small scaffold and has no trained n-gram model.
