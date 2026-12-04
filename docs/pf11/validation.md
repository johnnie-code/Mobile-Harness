# PF11 validation and delivery

Source revision: `9325fbd`. Package `com.jarves.mh`, version **17 / 1.0.16-pf11**. Built on PR #5 / `comma/9969297408` against `dev`; PR remains open.

[Implementation and all 59 operation names](implementation.md) · [Pending phone acceptance](device-checklist.md)

## Build and tests

The final command ran against frozen committed source:

```bash
JAVA_HOME=/tmp/pf-jdk PATH=/tmp/pf-jdk/bin:$PATH ANDROID_HOME=/tmp/android-sdk \
  ./gradlew :app:testOnlineDebugUnitTest :app:assembleDebug --console=plain \
  --max-workers=1 -Dorg.gradle.jvmargs=-Xmx1400m -Pkotlin.compiler.execution.strategy=in-process
```

```text
BUILD SUCCESSFUL in 6m 22s
87 actionable tasks: 28 executed, 59 up-to-date
```

**160 JVM tests, zero failures/errors/skips across 32 suites**. Coverage includes NEX CRUD/search/restart/migration/corrupt input/linking/triage/backup merge, registry validation/dispatch, MCP listing/auth rejection and generic phone-worker validation. The Node bridge test passes list/invoke, structured failures, malformed JSON, missing token and HTTP authentication rejection. See [build output](build.txt), [suite counts](tests.txt) and [bridge output](mh-tests.txt).

The environment uses Temurin 17, SDK 36, Build Tools 36, NDK 28.2.13676358, CMake 3.22.1 and pinned submodules. The sandbox GitHub CA was added to the JDK trust store; TLS verification remained on. Compiler/deprecation warnings remain. Both debug flavors assemble, but absent optional offline runtime bundles mean only the online APK is distributable.

## Signed APK

[Download mobile-harness-v17-pf11.apk](https://gofile.io/d/xsTi2vRf)

- Size: **109,574,453 bytes**.
- SHA-256: `eb2fbe9bf8b8e9fe7deaa32e41f690ac90c79ebf1fac3e47c052f5e5c2278f99`.
- Certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.
- One signer; v1/v2/v3 verified. Explicitly aligned with `zipalign -P 16` before signing; alignment verification passed. `apksigner --min-sdk-version 21` checks v1 as well; manifest minSdk remains 28. v4 is disabled. Standard v1 metadata warnings are retained in the full output.
- Supplied certificate checked before signing. All downloaded keystore/archive copies and the installed debug key were deleted after signing and absence checked; no signing material was committed.
- Gofile public page opened in Chromium and Download invoked. The fresh browser download has the same size/hash and compares byte-for-byte equal. A direct anonymous curl URL returned HTML and was discarded; the successful verification uses the actual public-page browser download.
- The packaged Antigravity bundle matches pinned SHA-256 `a659ab9188956fc4721ca86fb21b5118e0e489f47a5e02ae6b4f2fb423659d78`.

Evidence: [signature](signature.txt), [alignment](alignment.txt), [manifest](apk-manifest.txt), [APK metadata](apk.json), [public re-download](redownload.txt). Gofile hosting is temporary; retain a downloaded copy.

## Pending device evidence and scope limits

There is no connected phone/emulator in this sandbox; no rendered NEX screenshots or device pass are claimed. Check the linked phone checklist before acceptance: offline capture/restart/backup/widget, idea promotion, navigation, all three Settings HTTP Test buttons, actual CLI discovery and mutation, disabled-toggle behavior and PocketForge server forwarding. HTTP Test displays real latency and returned payload bytes, but does not establish that a model consumed its injected configuration.

DeepSeek and Antigravity use the executable/preamble bridge rather than a native MCP picker. Claude environment expansion and config cleanup require device confirmation. Browser operations require an attached automation WebView; native Git/device commands retain runtime busy guards. Specialized connection/skill editors, vendor extras and Android share/save intents are not all registered operations. The requested minimum operation families are present; complete parity with every specialized UI action remains a limitation. Review, device acceptance and merge remain outstanding.
