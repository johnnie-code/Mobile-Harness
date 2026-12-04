# Testing Kage updates

See [native-self-update.md](native-self-update.md) for signing secrets, the manifest schema, release rules, and Android limits.

The old tunnel-based test channel is no longer accepted: debug is the installed production signing variant, so **every build restricts update manifests and APKs to this fork’s HTTPS releases**. Settings overrides can select a different release manifest under `https://github.com/johnnie-code/Mobile-Harness/releases/`; Cloudflare/ngrok, upstream, and ambient debug signing keys are not accepted. The old local-server helper is not a production update channel.

## Automated validation

Run `./gradlew testOnlineDebugUnitTest`. MockWebServer covers transfer interruption, HTTP Range resume, servers ignoring Range, invalid ranges, and redirect rejection. Fixtures also cover checksum/signers, duplicate suppression, parsing, version edges, durable deferral, and installer callbacks. Tests do not require the production signing key.

The PR workflow runs unit tests and assembles an online debug APK with an isolated temporary validation certificate. That APK is **not** an in-place update; it is neither released nor uploaded as an installable artifact. Never uninstall the owner’s app to try it. A trusted non-publishing dispatch (`publish: false`) uses the real secret-provided update key and uploads a device-test artifact.

## Device acceptance (still required)

1. Keep an installed 1.0.24 build with existing projects, settings and credentials. Run a trusted validation dispatch on the implementation branch after configuring the existing signing key. Download its `mobile-harness-online-debug` artifact; install it **over** 1.0.24 without uninstalling. Verify app data and native runtime still work. This one-time bootstrap is necessary because the old APK’s baked-in channel points upstream.
2. After the implementation reaches `main`, have a maintainer prepare a genuinely newer release by updating the established versionName and setting versionCode greater than `30`, then publish it. The pipeline uses the source version; it does not choose or bump it. Reopen the bootstrapped app. Allow time for WorkManager/network constraints; the schedule is approximate. The current implementation itself intentionally retains versionCode 30 / versionName 1.0.29.
3. Verify the ready dialog appears only after download and integrity verification. Choose Later; restart the app and confirm no new unsolicited dialog for that version. The dashboard update entry must still reopen it.
4. Tap Update now. Deny unknown-app permission, then grant it through Settings and retry. Confirm Android asks for installation; cancel once, retry, then install. Verify the package/signature and all existing app data remain intact.
5. Interrupt a download by losing network or force-stopping/reopening the app. Check retry/resume and ensure a ready APK is reused rather than downloaded again. Force-stop suppresses Android jobs until the app is opened again.
6. Check on Android 9/10 and a current Android version, plus the owner’s OEM. After self-replacement, reopening is best effort; use the launcher if Android blocks background activity starts. Review failed-install messages on the dashboard.

Do not publish intentionally corrupted or differently signed APKs to the real update channel. Exercise those rejection cases using the automated fixtures.
