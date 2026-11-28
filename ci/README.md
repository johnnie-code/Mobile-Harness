# CI

`android-debug.yml` builds an installable debug APK on every push, so a change can be
tried on a device without a local Android SDK.

It is not active yet. GitHub only runs a workflow that lives in `.github/workflows/`, and
the token used to push this branch has no `workflow` scope, so it could not be created
there. To turn it on, either:

1. In the GitHub web UI: open `ci/android-debug.yml`, choose **Edit**, change the path to
   `.github/workflows/android-debug.yml`, and commit.
2. From a machine with a normal login:
   `mkdir -p .github/workflows && git mv ci/android-debug.yml .github/workflows/android-debug.yml`

A run uploads `mobile-harness-online-debug` as an artifact. The APK inside installs over
an existing debug build.
