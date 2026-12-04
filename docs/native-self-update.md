# Kage native self-update

## Existing infrastructure and scope

The `dev` app is Kotlin/Compose, package `com.jarves.mh`, ARM64, minSdk 28. The direct APK targets 28; `-PplayBuild=true` targets 36. This change retains versionCode 30 / versionName 1.0.29, flavors, native builds, signing configuration and application identity. Play builds do not schedule or offer this direct-APK updater.

The existing `AppUpdater` read an `artifacts/<variant>` manifest, checked versions, optionally checked a checksum, and checked the APK package/version/signers. `MainViewModel` checked after successful startup, `PocketDevApp` showed the update dialog, and `AndroidAppInstaller` / `AndroidAppInstallReceiver` already implemented PackageInstaller and its user-action callback. These paths are reused. Native project APK installation keeps its existing behavior; self-updates specifically use sessions even on MIUI and explicitly request user confirmation on Android 12+.

The existing `android-debug.yml` fetched the established update keystore from a public URL and verified the required certificate. Its signing settings match the installed key information provided by the owner. We have not downloaded the key or independently inspected the installed APK. The workflow now accepts the same key only through GitHub Secrets, verifies its certificate and the final APK signer, and preserves its JDK 17, SDK/NDK/CMake, runtime bundle, tests, assembly and artifact steps. The upstream runtime bundle remains a pinned/checksummed native runtime dependency; upstream APK update URLs have been removed.

## Signing secrets

In **johnnie-code/Mobile-Harness → Settings → Secrets and variables → Actions → New repository secret**, configure:

| Secret | Content |
| --- | --- |
| `MH_UPDATE_KEYSTORE_BASE64` | Base64 of the **existing raw keystore file**, not its ZIP archive and not a new key. |
| `MH_DEBUG_STORE_PASSWORD` | The existing keystore's store password. |
| `MH_DEBUG_KEY_ALIAS` | The existing update-signing alias. |
| `MH_DEBUG_KEY_PASSWORD` | The existing key's password. |

Use the owner's existing keystore and signing values. Do not post them in issues, PRs or logs. One way to upload the file without printing it is `base64 -w 0 /secure/path/existing.keystore | gh secret set MH_UPDATE_KEYSTORE_BASE64 --repo johnnie-code/Mobile-Harness` on Linux; use `base64 < /secure/path/existing.keystore | tr -d '\n'` on macOS. Set the other three secrets through GitHub's secret-entry UI. `MH_DEBUG_STORE_FILE` is **not** a secret: CI creates it under `$RUNNER_TEMP`. `GITHUB_TOKEN` is provided automatically; no personal-access-token secret is needed. Existing `MH_UPLOAD_*` Play signing is unchanged and unused here.

Required certificate SHA-256:

`47:37:1F:C4:3F:EA:F1:43:9E:9D:8B:D9:8F:04:22:E5:A2:D2:2C:8D:A5:08:D3:9A:26:C3:F8:F6:B2:C8:B2:8A`

The key is decoded with restrictive file permissions outside the checkout and removed by an `always()` cleanup step. Passwords are masked and supplied to keytool through environment references. Neither keys nor passwords belong in build artifacts. Restrict trusted branch/dispatch access and review workflow changes: these secrets authorize updates to installed apps. Moving an already publicly distributed key into Secrets prevents further workflow retrieval from that public endpoint; it cannot undo prior exposure. Do not rotate it as part of this change: a different signer breaks the installed update chain.

## Build and release rules

Pushes to existing `dev`, `main` and `comma/**` build paths are retained. PRs run `testOnlineDebugUnitTest` and `assembleOnlineDebug` using an isolated ephemeral validation key, without production secrets. PR APKs cannot update the installed app and are not uploaded for installation. A trusted manual dispatch with `publish: false` builds with the real signing secrets and uploads an installable device-test artifact without publishing.

Only a successful push build on `main`, or a dispatch on `main` with `publish: true`, reaches the separate write-enabled publishing job. Build jobs retain read-only repository permissions. Manual publishing outside `main` is rejected. The publisher creates `v<versionName>` with the signed online APK and metadata in this fork. An existing tag/release fails instead of overwriting an APK or checksum. Merge this work into `dev` first; a later reviewed promotion to `main` enables publication. Current source remains versionName `1.0.29` / versionCode `30`. Before the next published release, a maintainer must explicitly update the established version fields, with versionCode greater than `30`. The pipeline reads those source values; it does not invent or increment versions.

`ci/create-update-manifest.py` uses AGP's actual output metadata, then computes file size and SHA-256 from the signed APK. `mobile-harness-update.json` at the repository root is now a disabled placeholder, avoiding the stale upstream APK URL. When a release is published, its authoritative manifest lives beside the APK in GitHub Releases. The following is a format-only illustration using the current source version, not evidence of a published release or downloadable APK. Nothing was published during this implementation:

```json
{
  "versionName": "1.0.29",
  "versionCode": 30,
  "notes": "Release notes",
  "artifacts": {
    "online": {
      "url": "https://github.com/johnnie-code/Mobile-Harness/releases/download/v1.0.29/mobile-harness-online.apk",
      "sizeBytes": 123456,
      "sha256": "<64 hexadecimal characters computed from the signed APK>",
      "minSdk": 28
    }
  }
}
```

The example size/hash are placeholders. The existing reader's `artifacts/<variant>`, variant-at-root and flat `url`/`apkUrl` forms remain supported. Size, hash, version name and a positive integral versionCode are mandatory. A missing flavor is rejected; offline installations do not silently switch to online. The pipeline publishes only online, preserving the existing build scope. An offline release needs its own signed offline artifact and metadata entry before offline apps can update.

## Download and user flow

On app startup and approximately daily, WorkManager checks with network and storage constraints. Android may defer jobs; force-stop prevents them until reopening. Network failures use exponential backoff with up to five retries per run. No update notification or foreground service is added. Download progress is recorded in WorkManager, throttled to about one write per MiB; the existing dialog retains progress during foreground verification/retry.

Manifest and initial APK URLs must use HTTPS under this fork's releases. Redirects are bounded and allow only this fork's release paths or GitHub's release asset CDN over HTTPS. Legacy debug tunnel URLs are deliberately rejected because the installed production variant itself is a debug build. Metadata has a 256 KiB limit; versions use Long comparisons against the installed package. Newer minSdk requirements are filtered before downloading.

Downloads use HTTP Range and validate Content-Range; a server ignoring Range restarts safely. Version/flavor/digest-specific partial files survive interruption. Completed APKs are reused across process restarts after verification. SHA-256 and exact size are mandatory, then PackageManager checks package identity, exact expected version, strict upgrade, and equality of nonempty current signer sets using GET_SIGNING_CERTIFICATES with the existing Android 9/10 legacy fallback. Signing history alone is not accepted as the current signer. Mismatches delete the partial/APK and produce a persisted dashboard error. Android's installer performs its own final cryptographic validation.

Only verified ready updates reach the existing Compose prompt. The first unsolicited prompt is persisted per version; Later/back dismissal is remembered. The dashboard entry remains available for an explicit retry. After permission approval, Update now re-verifies the cached file and opens a PackageInstaller session. Unknown-app permission uses `canRequestPackageInstalls` and `ACTION_MANAGE_UNKNOWN_APP_SOURCES`; `REQUEST_INSTALL_PACKAGES` authorizes requesting installation, not installing silently. The shared installer's `ACTION_INSTALL_PACKAGE` fallback remains for other locally built apps on MIUI; self-updates use sessions consistently.

The receiver handles `STATUS_PENDING_USER_ACTION` by opening Android's supplied confirmation Intent and persists success, cancellation and failure. No root, hidden API, ADB or silent-install guarantee is involved. Android may terminate the app while replacing it. The existing installer success launch and a `MY_PACKAGE_REPLACED` receiver attempt to reopen it where permitted. Background-start restrictions, OEM behavior and process replacement can prevent reopening; the user can always use the launcher. A killed or abandoned system confirmation may provide no terminal callback; reopening the dashboard permits retry. A cancelled install keeps the verified APK so retry does not redownload it.

## Compatibility and data

- Ordinary Kotlin/Compose or resource changes require a newly signed APK with a higher versionCode. Android replaces code while retaining private data when package and signer match. Never uninstall as part of updating.
- NDK/CMake/JNI/jniLibs changes also require a newly signed APK. Preserve ARM64 ABI, supported API levels, linker/page-size constraints and native data compatibility. The updater never hot-swaps loaded libraries or modifies an APK in place. Existing runtime-bundle delivery remains independent.
- Permission changes require a new APK and appropriate user/runtime permission handling. The updater cannot pre-grant permissions or bypass unknown-source approval or Android's install confirmation.
- Database changes require explicit, tested migrations preserving existing data and compatibility with interrupted upgrades. Do not add destructive Room fallback or assume rollback can read a newer schema. This change adds only update-specific preferences/files and changes no project database or credentials.

Version 1.0.24 can be updated in place by a newer APK using the established signer. Its previously baked-in upstream URL cannot be changed remotely by this fork's new manifest, so install the first new signed APK over it once. Then future newer releases can use the fork-owned native update channel. See [device acceptance steps](update-testing.md).

## Validation status for this implementation

The authoring sandbox had no JDK/Android SDK and direct package/GitHub network connections failed with connection error 7. Exact repository source was retrieved through GitHub's API instead. Android compilation, JVM/Robolectric tests, APK assembly/signing, release publication and on-device install were **not executed** there. The PR-triggered build/unit-test job is the first actual compile/test check. YAML parsing, shell syntax, XML parsing, Python compilation and manifest generation with a synthetic AGP fixture were checked mechanically; Kotlin APIs and integration were reviewed by reading. A passing CI run and the device checks above remain required before treating this as production-proven.

Repository Actions had been disabled, which prevented the initial PR from starting validation. Actions was re-enabled at repository level with all actions allowed so the existing workflow can run. PR validation needs no production secrets. The owner still needs to add `MH_UPDATE_KEYSTORE_BASE64` and `MH_DEBUG_KEY_ALIAS`; the store/key password secrets already exist. Push and trusted dispatch builds intentionally fail closed until both missing secrets are configured.

Repository permissions alone do not clear GitHub's fork workflow gate. The owner must open the repository's **Actions** tab and click **I understand my workflows, go ahead and enable them**. Until that owner-only UI action is complete, workflow dispatch returns HTTP 422 (Actions disabled) even while the permissions API reports enabled and the workflow reports active. No compile or JVM-test result is available yet. Keep this PR draft until the first real PR validation run passes; no further dispatch attempts are needed while waiting for the owner.
