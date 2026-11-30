# PF8 validation and delivery

Tested application source: `adc479f`. Subsequent delivery commits contain documentation only.
Version: **14 / 1.0.13-pf8**, package `com.jarves.mh`.

## Test and assembly

Exact command:

```bash
JAVA_HOME=/tmp/pf-jdk PATH=/tmp/pf-jdk/bin:$PATH ANDROID_HOME=/tmp/android-sdk \
  ./gradlew :app:testOnlineDebugUnitTest :app:assembleDebug --console=plain \
  --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1400m -Pkotlin.compiler.execution.strategy=in-process
```

```text
BUILD SUCCESSFUL in 10m 33s
87 actionable tasks: 56 executed, 31 up-to-date
```

137 JVM tests, 0 failures, 0 errors, 0 skipped. Includes nine disk-backed DeviceLedger tests.
See [full build output](pf8-validation/build.log), [test totals](pf8-validation/tests.txt), and [signer verification](pf8-validation/signature.txt).

## Signed APK

[Download page on Gofile](https://gofile.io/d/iFz6VktL). Open the page in a browser and tap Download. Its file route requires the browser's guest cookie, so the page is the supported public delivery link.

- Size: **107,480,044 bytes**.
- SHA-256: `e70250d224c96ba1a9a73f92f73ac67fce141d4e005c58802b1f9c8c37d217af`.
- Sole signer certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- Required certificate checked before signing. Re-signed output passes v1/v2/v3 verification and 16 KiB zip alignment. Verification used `--min-sdk-version 21` to explicitly check all three schemes; APK minSdk is unchanged at 28.
- Keystore and downloaded key archive deleted after signing; neither is in the repository or APK.
- Gofile page opened in Chromium, APK download initiated, and a fresh HTTP download using its guest session returned **107,480,044 bytes** and the exact SHA-256 above.
- [Gofile retention policy](https://gofile.io/faq): free content is kept for **10 days of inactivity**, extended by downloads. Content may move to cold storage afterward. Download and keep a local copy.

Catbox returned HTTP 412 Invalid uploader even for a text file. Authorized alternatives tried: Pixeldrain requires authentication; Gofile accepted; Filebin returned 400/403; Bashupload DNS failed; 0x0 returned 503; temp.sh returned 500; Uguu returned 415; file.kiwi returned 413. Gofile's browser page is used with the requester's explicit approval. No guarantee of permanent hosting.

## Scope and real-device acceptance

Reuses the existing worker, claim/checkpoint/complete protocol, job journal, project registration, native executor/shared host, PRoot, detached preview store, encrypted credential store and FileProvider. Adds a durable device ledger and Compose controls to the existing PocketForge screen. No new manifest permissions; vault sharing extends existing FileProvider paths and Save uses the document picker.

Discovery is in-app; the server heartbeat contract is unchanged. Pause controls only apply to terminal/git/build process groups. Arbitrary shell changes cannot be rolled back; only worker file write/delete/rename before-images are recorded. Native agent sessions and detached previews cannot be paused through these controls. Process-death recovery records interruption and preserves duplicate suppression; it does not replay jobs or recover a native instruction pointer.

Snapshots are bounded to 8 MiB/2,000 entries each, 32 MiB/project, 64 MiB total, with oldest eviction. Activity is bounded to 100 entries per agent/project, 1,000 total, with 8,192-character tails. Task history is 500 entries; results 32,768 characters; artifacts 256 MiB/file.

JVM tests and assembly cannot prove Android foreground-service behavior, PRoot process signals, real server leases/dispatch, installation over the existing app, share/save permissions, or native-agent/preview regressions. No real-device success is claimed. Follow the [phone checklist](pocketforge-pf8-device-tools.md) before merging; exercise dispatch, live activity, pause/resume/cancel, restart recovery, explicit restore, actual artifact open/share/save/delete, and existing agents/previews/settings.
