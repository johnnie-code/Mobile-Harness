# Native phone ADB

Phone control downloads only the ARM64 `adb` member from the Apache-2.0 licensed rendiix platform-tools 34.0.0 archive. It never executes the upstream installer (which would modify a Termux package installation), never installs fastboot or other archive tools, and never imports another app's pairing keys.

- Source/build distribution: https://github.com/rendiix/termux-adb-fastboot
- License: https://github.com/rendiix/termux-adb-fastboot/blob/master/LICENSE
- Archive: https://github.com/rendiix/termux-adb-fastboot/releases/download/platform-tools-34.0.0/platform-tools-34.0.0.tar.xz
- Archive SHA-256: `b9433039ebc73c0e7b1fc7e76b2f2132b0d54b2388acbcfe851ec94104912888`
- Selected member: `arm64-v8a/bin/adb`
- Executable SHA-256: `ff1617d9505b67f3202d18c2b36637cd0011ae26ec320d7caef8c2e83af7fecd`

Host inspection found an ARM64 Android PIE, `/system/bin/linker64`, Android API 32 build metadata, dependencies `libm.so`, `libdl.so`, `libc.so` only. The Termux RUNPATH is present but no Termux library is required by its dynamic dependency table. The app conservatively requires ARM64 Android 12L/API 32 or newer for this client. The APK does not embed the executable; initial setup requires network access. Older devices retain direct Android intents/accessibility where supported. Host ELF/hash inspection is not execution or physical-device acceptance.

The app verifies both archive and executable digests, extracts exactly one regular bounded member, and checks the executable again before use. It uses an app-private filesystem Unix server socket instead of exposing an unauthenticated ADB server on TCP port 5037. Pairing keys and Android user home are app-private. Pairing codes enter stdin, are never saved, and are cleared from the UI after each action. Android must explicitly supply the current pairing code/port and debugging port; the app does not bypass pairing. Disconnect and Stop server preserve keys; Android's Forget action revokes its pairing grant.

Agent phone API actions require an authenticated agent identity, a live process lease for session grants, the phone-control master switch and explicit once/session/always authorization. Existing generic terminal/ADB capabilities remain powerful: consent cards do not claim to sandbox agents already allowed arbitrary code/terminal access. OS permissions, secure-window restrictions and foreground-launch rules still apply. Call/message submission is never represented as confirmed completion/delivery.
