# Structural comparison fixtures

Each image places **1.0.31 (left)** next to **1.0.32 (right)**. These are native-graphics Robolectric renders of production Compose code, not device screenshots or manually drawn mockups. Theme, viewport (412 × 915 dp, xhdpi), and fixture data are held constant. Smaller comparison images are scaled equally from the original 824 × 1830 captures.

Baseline main source: `0061eae5b05087073a3e1b18cfb02bf2da515c64`.
New main source: `e5bb166befa2864627dd9fd96db9ac75a038e992`.

`StructureEvidenceTest` captures landing, projects, empty chat/composer, files, review, build, terminal, agents and Settings. It supplies the same Weekend studio project, chat, source files, changes and terminal output to both versions. Baseline build navigation uses its Android toolbar; new build navigation uses its visible Build section. Projects disables active-chat restoration so it captures the collection rather than following the chat redirect. `RestoredAgentsSurfaceTest.claudeApiSetupAndOriginalProviderList` supplies the provider-picker comparison. No real credential is used.

Run with JDK 17 and the repository's Android SDK:

```
./gradlew testOnlineDebugUnitTest --tests '*StructureEvidenceTest' --tests '*RestoredAgentsSurfaceTest.claudeApiSetupAndOriginalProviderList' --no-daemon
```

These focused renders demonstrate composition changes; they do not demonstrate live runtime correctness, installation, retained data, keyboard behavior, TalkBack, or phone rendering at large font sizes. The provider sheet covers the underlying form on the new capture by design. Secondary setup and service forms are deliberately retained; see REPORT.md.
