# PF10 validation and delivery

Source revision: `38dca76`. Version **16 / 1.0.15-pf10**; package `com.jarves.mh`. The UI work extends existing PR #5 on `comma/9969297408`, with base `dev`.

[Annotated before/after review and design tokens](before-after.md) · [Phone acceptance checklist](phone-checklist.md)

## Build environment and command

A fresh sandbox required Temurin 17, Android SDK 36, Build Tools 35/36, NDK 28.2.13676358, CMake 3.22.1 and pinned Git submodules. The sandbox's public GitHub CA was added to the downloaded JDK trust store; TLS verification remained enabled. The pinned shared Antigravity bundle was restored from the upstream runtime release; its SHA-256 is `a659ab9188956fc4721ca86fb21b5118e0e489f47a5e02ae6b4f2fb423659d78`.

The final command, run after the last source change:

```bash
JAVA_HOME=/tmp/pf-jdk PATH=/tmp/pf-jdk/bin:$PATH ANDROID_HOME=/tmp/android-sdk \
  ./gradlew :app:testOnlineDebugUnitTest :app:assembleDebug --console=plain \
  --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1400m -Pkotlin.compiler.execution.strategy=in-process
```

Only the online APK is delivered. `assembleDebug` also assembles offline, but the other offline runtime bundles are absent, so that output is not a distributable offline installation.

## Scope of evidence

JVM tests and successful packaging do not establish Android rendering or live service behavior. This sandbox has no connected phone/emulator or screenshot-test renderer; the supplied UI evidence is the annotated per-screen before/after description. Keyboard/inset behavior, large fonts, accessibility, gesture navigation, haptic feel and live integration regressions still need the phone checklist. Prior PF9 interoperability limits are unchanged.

## Final result

```text
BUILD SUCCESSFUL in 10m 19s
87 actionable tasks: 50 executed, 37 up-to-date
```

**148 JVM tests, 0 failures, 0 errors, 0 skipped**. See [complete build output](build.log), [suite counts](tests.txt), [signature verification](signature.txt) and [alignment verification](alignment.txt). Compiler/AndroidX deprecation and existing test-nullability warnings remain; there are no failed tasks in the final run.

## Signed online APK

[Download Mobile Harness v16 / 1.0.15-pf10 on Gofile](https://gofile.io/d/tYSfiGAU)

- File: `mobile-harness-v16-pf10.apk`, from `app/build/outputs/apk/online/debug/app-online-debug.apk`.
- Size: **109,197,262 bytes**.
- SHA-256: `e17eeb14f56e737eb37e564621eb72aa8e8f163192fbcd99ba4095e2d5958635`.
- One signer. Certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- The supplied certificate was checked before signing. The APK was aligned with `zipalign -P 16`, then signed with explicit v1/v2/v3 enabled and v4 disabled. `apksigner verify --verbose --print-certs --min-sdk-version 21` confirms all three schemes and one signer. The verification override does not change the app's minSdk 28.
- `zipalign -c -P 16 -v 4` reports `Verification successful`.
- Standard v1 warnings about AndroidX/META-INF metadata are preserved in the full verification output; v2/v3 validate the complete APK.
- The Gofile public page was opened in Chromium and Download invoked. A fresh downloaded copy has **109,197,262 bytes**, the same SHA-256, and compares byte-for-byte equal to the upload.
- The bundled Antigravity runtime extracted from the signed APK matches its pinned SHA-256 above.
- The signing keystore and its downloaded archive were deleted after signing and their absence checked; neither was committed.
- Gofile hosting is temporary; keep a downloaded copy.

PR #5 remained open against `dev` at delivery; no rebase/retarget was needed. Review, device acceptance and merge remain outstanding. Splash, launcher icon, package, permissions, flavors, worker/network protocols and data schemas were deliberately left unchanged.
