# PF9 validation and delivery

Tested source revision: `c5af23629885129ff40caf0be44c7899d574726d`. Later commits only record validation/delivery.
Version **15 / 1.0.14-pf9**, package `com.jarves.mh`.

[Feature-by-feature status, limitations, infrastructure and phone checklist](pocketforge-pf9-integrations.md).
This extends existing PR #5 on `comma/9969297408` over unmerged batch 1; `dev` remained `f17575b1a31710545b24c4b5b9fb6ef1c316c676` at delivery. Batch 1 is preserved in the same PR, rather than duplicated in another PR.

## Exact test and assembly command

```bash
JAVA_HOME=/tmp/pf-jdk PATH=/tmp/pf-jdk/bin:$PATH ANDROID_HOME=/tmp/android-sdk \
  ./gradlew :app:testOnlineDebugUnitTest :app:assembleDebug --console=plain \
  --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1400m -Pkotlin.compiler.execution.strategy=in-process
```

Final output:

```text
BUILD SUCCESSFUL in 2m 48s
87 actionable tasks: 14 executed, 73 up-to-date
```

**148 JVM tests, 0 failures, 0 errors, 0 skipped**, including 11 new integration tests. See [complete Gradle output](pf9-validation/build.log), [per-suite test counts](pf9-validation/tests.txt) and [full signature verification](pf9-validation/signature.txt).

This fresh sandbox required Temurin JDK 17, SDK 36 / Build Tools 36.0.0, NDK 28.2.13676358, CMake 3.22.1, accepted SDK licenses and `git submodule update --init --recursive`. The first assembly attempt found missing pinned native submodules; after restoring them, full assembly succeeded. The final command above was run after the last source change. The public sandbox GitHub CA was added to the downloaded JDK's trust store; TLS verification was retained.

The pinned bundled Antigravity asset was restored from the upstream runtime-2026.09.4 release. Its SHA-256, both before packaging and extracted from the final APK, is `a659ab9188956fc4721ca86fb21b5118e0e489f47a5e02ae6b4f2fb423659d78`.
Only the **online** APK is delivered. The command also assembles the offline flavor, but this sandbox lacks the other offline runtime bundles; that offline output is not a distributable offline installation.

## Signed online APK

[Download PF9 on Gofile](https://gofile.io/d/iLPWPrCM). Open the page and press Download.

- File: `app-online-debug.apk`.
- Size: **109,127,630 bytes**.
- SHA-256: `48c434af2a039247f9408076b594d535e135c3414d502be9142047c039deea01`.
- Sole signer certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- The requested certificate was checked before signing. Output was aligned with `zipalign -P 16`, signed with explicit v1/v2/v3 enabled and v4 disabled, then verified using `apksigner verify --verbose --print-certs --min-sdk-version 21`. All three requested schemes pass; one signer. APK minSdk is still 28; the verification override does not change the manifest.
- `zipalign -c -P 16 -v 4` reports `Verification successful`.
- Standard v1 warnings for AndroidX/META-INF metadata are retained in the complete signature output. V2/V3 verification passes for the complete APK.
- The Gofile page was opened in Chromium and Download invoked. A fresh browser download saved to a separate file is **109,127,630 bytes**, has the same SHA-256 and compares byte-for-byte equal to the signed upload.
- The signing keystore, its downloaded archive and the `~/.android/debug.keystore` copy were deleted after signing and their absence checked. No private key is committed.
- Gofile free hosting is temporary. Download and keep a local copy.

## Real-device verification remains outstanding

No Android device/emulator or live provider/vendor credentials were available. Android UI rendering, AndroidKeyStore behavior, foreground API service, WorkManager reboot/timing/notification behavior, WebView actions, native scheduled builds/orchestration, actual provider/MCP/Git/cloud/device/channel round-trips and existing native-agent/PRoot/worker/preview regressions still need the [phone checklist](pocketforge-pf9-integrations.md#phone-acceptance-before-merge).

Open **Settings → Connections → Marketplace** to install/configure an adapter, then **Connections** to test it and expand its name for operations. **Router / API** starts/stops the local provider endpoint and copies its URL/key. Unsupported integration paths are described in each relevant UI section; the complete 17-feature status table is in the scope document.
