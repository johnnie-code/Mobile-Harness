# Updating the pf5 installation without losing the runtime

The released `v1.0.10-pf5/mobile-harness-1.0.10-pf5-debug.apk` was downloaded and inspected. APK SHA-256: `bc1ce346e134425b91a2ba2936fa584ce50fd847493afbbc0599f2c2d89cea31`. Its package is `com.jarves.mh`, versionCode **11**, versionName **1.0.10-pf5**, targetSdk 28. Signer subject: `C=US, O=Android, CN=Android Debug`; signer certificate SHA-256: `47371fc43feaf1439e9d8bd98f0422e5a2d22c8da508d39a26c3f8f6b2c8b28a`.

This branch is versionCode **12**, versionName **1.0.11-pf6**. No JKS/keystore is committed in main or dev; no active .github/workflows signing workflow or keystore.properties is present. Dev has a dormant ci/android-debug.yml that builds/uploads debug APKs but never imports, caches, or exports a stable signing key. Gradle debug signing uses the building machine's default debug key (`~/.android/debug.keystore`), which is not a globally shared key. Optional `MH_UPLOAD_*` signing in app/build.gradle.kts applies only to release. A matching subject name alone does **not** establish key equality.

## Preferred: true in-place update, no migration

Build this branch on the machine/profile that made pf5, with its original debug keystore intact. Never overwrite or regenerate that key. If its certificate matches the hash above:

```sh
git fetch origin
git switch --detach origin/comma/8524014592
./gradlew :app:assembleOnlineDebug
# Requires Android SDK build-tools on PATH:
apksigner verify --print-certs app/build/outputs/apk/online/debug/app-online-debug.apk
aapt2 dump badging app/build/outputs/apk/online/debug/app-online-debug.apk
# Proceed only with matching certificate SHA-256 and versionCode >= 11:
adb install -r app/build/outputs/apk/online/debug/app-online-debug.apk
```

This preserves the existing app UID, Android Keystore keys, rootfs/toolchains, settings, projects and app-private data. A sandbox APK made with a different debug key cannot be installed as an update, regardless of versionCode. Copying a certificate from the old APK cannot reproduce its private signing key. No signing key needs to be sent through a chat or committed to Git.

## Migration fallback — involves uninstall; not an in-place update

The user’s requested zero-uninstall deployment requires the matching signing key above. The following is an explicitly separate fallback for a person who accepts uninstall/reinstall after verified backups. The script never uninstalls or installs anything automatically.

`RuntimeInstaller` stores rootfs/toolchains beneath **`files/runtime/ubuntu`** in the private app data directory, not external app storage. A full private-data tar preserves those files and Unix symlinks/modes. The native Backup & Restore UI (Settings) exports project JSON/settings, workspaces, chats, terminal history and build records; it excludes regenerable directories, rootfs/toolchains and symlinks. Password-protected export additionally includes vault secrets and selected Linux login files. It is useful for portable credential recovery, but it cannot replace the full tar when avoiding runtime downloads.

Before uninstall, create a **password-protected native backup** in the app and copy it to a computer. Android Keystore private keys are not in a `run-as` archive and are deleted on uninstall. Restoring encrypted SharedPreferences alone cannot decrypt API tokens afterward. After restoration, use the password-protected backup's settings/secrets import or re-authenticate providers; do not assume raw vault preferences suffice. The phone worker may need its PocketForge token saved again.

With USB debugging authorized on the phone and host `adb`/Python 3 installed:

```sh
adb shell am force-stop com.jarves.mh
adb shell run-as com.jarves.mh pwd
adb shell run-as com.jarves.mh du -sh files
python3 scripts/pocketforge-data-migration.py backup mh-pf5-data.tar
# Exact raw archive operation used by the script:
# adb exec-out run-as com.jarves.mh tar -cf - . > mh-pf5-data.tar
# List and retain the tar ON THE COMPUTER, not only on the phone:
tar -tf mh-pf5-data.tar | head
sha256sum mh-pf5-data.tar > mh-pf5-data.tar.sha256
```

Only after checking the archive and separately arranging portable credential recovery:

```sh
# DESTRUCTIVE: these commands are intentionally not part of the backup script.
adb uninstall com.jarves.mh
adb install app/build/outputs/apk/online/debug/app-online-debug.apk
python3 scripts/pocketforge-data-migration.py restore mh-pf5-data.tar --confirm-new-install
adb shell am force-stop com.jarves.mh
adb shell monkey -p com.jarves.mh -c android.intent.category.LAUNCHER 1
```

The restore streams filtered tar bytes to `adb shell -T run-as com.jarves.mh tar -xf -`. It omits top-level `lib` (an installation-specific native-library link if present), `cache`, and `code_cache`. Runtime symlinks under files/ are retained without dereferencing. `run-as` executes with the **new** app UID; archive extraction without an ownership-preserve flag creates files as that UID. Android normally labels newly created private files under the app directory; actual OEM/SELinux behavior and a working PRoot startup **must be checked on the phone**. Do not claim this host test verifies them.

It preserves file-backed projects, runtime and toolchain installations, Linux homes/config, native settings/chat/journal files and file modes/symlinks. It does not preserve Android Keystore keys, permissions/grants, alarms/jobs, notifications, active processes/sockets, other apps’ data, files outside the app data directory, or external storage/media. Regrant notifications/storage access as needed. `adb backup` is not a reliable fallback: the manifest sets `allowBackup=false`, irrespective of targetSdk 28. `run-as` depends on the installed artifact actually being debuggable and the device permitting ADB; the script checks it before backup/restore.

Private-data size was **not measured** because no phone is connected. Expect multiple gigabytes once Ubuntu, Android/JDK/Gradle toolchains, Maven/npm caches and projects are installed; use the `du` command above for the real size and allow host/device headroom. Tar is uncompressed and can be much larger than the 107 MB APK. The archive contains credentials; keep it private and delete it securely when no longer needed.

Host-only verification:

```sh
python3 scripts/test-pocketforge-data-migration.py
# PASS: streaming tar preserves contents, modes and runtime symlinks; excludes disposable cache
```

This verifies streaming tar contents/modes/symlinks in principle. ADB transfer, uninstall/reinstall, ownership/SELinux, credential import, and real runtime survival remain **unexecuted**.

The sandbox's pf6 worker APK was also inspected: signer SHA-256 `9794c999953abdf96b7c9ca36baba6599bc3bdb58ed92d2ccf76d5084211c979`, versionCode 12. It is definitively a **different key** from pf5 and cannot perform an in-place update. The same sandbox keystore signs subsequent harness builds; do not install it over pf5 expecting Android to accept it.
