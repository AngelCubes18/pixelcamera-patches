# AGENTS.md

This repo is a **Morphe patch bundle** (`patches-<version>.mpp`) for Pixel Camera, not a runnable app. Kotlin sources describe DEX mutations; `extensions/pixelcamera` is Java that gets merged into the APK at patch time.

## Build and verify

- Build + unit tests: `./gradlew build` (PowerShell: `.\gradlew.bat build`).
- **`build` alone is not distributable.** It produces JVM classes only. Always also run `./gradlew :patches:buildAndroid`; the `.mpp` must contain `classes.dex` or Morphe Manager rejects it at load time (`Patch bundle is missing dex entries`). Output: `patches/build/libs/patches-<version>.mpp`.
- Single test: `./gradlew :patches:test --tests "app.morphe.patches.pixelcamera.gallery.FingerprintsTest"`.
- Fast check against a real APK, no Gradle/token needed: `python tools/verify_fingerprints.py <base.apk>`. `RESULT: PASS` means both gallery fingerprints resolve.
- `app.morphe:*` comes only from GitHub Packages and **requires auth even for public packages**. Set `gpr.user`/`gpr.key` (PAT with `read:packages`) in `~/.gradle/gradle.properties`, or `GITHUB_ACTOR`/`GITHUB_TOKEN`. Otherwise dependency resolution fails with `401 Unauthorized`.
- The extension module needs Android SDK `platforms;android-36` + `build-tools;36.0.0`. Point at it in a git-ignored `local.properties` (`sdk.dir=...`); otherwise R8 fails with "SDK location not found."
- `tools/*.py` are pure standard library; no Android SDK, apktool, baksmali or jadx required.

## Patch constraints (easy to get wrong)

- Pixel Camera is R8-obfuscated; class, method, and field names change every release. Fingerprints must use structure only: access flags, return/parameter types, framework calls, string literals, opcodes. `FingerprintsTest` enforces that `definingClass` and `name` stay null — do not add them.
- The bare `"L"` parameter type in `PhotosAvailabilityGateFingerprint` is deliberate (match any object, avoid the desugared `Optional` descriptor). Add Me matches an `iget-boolean` after a trace string, not the obfuscated field name.
- Resolve every fingerprint with `matchOrNull()` / `methodOrNull` **before** mutating anything; a failed detection must abort with a precise message, never half-patch.
- Supported Pixel Camera builds are pinned in `patches/src/main/kotlin/app/morphe/patches/pixelcamera/shared/Constants.kt`: exact version name plus Google's signing-cert SHA-256. Supporting a new version means updating that list and `COMPATIBILITY.md`.
- The gallery injection targets one method shape and asserts register counts. If the app's code shape changes, fix the fingerprint/mutation rather than loosening those checks.
- `EXTENSION_CLASS` in `gallery/Extension.kt` must exactly match `GalleryRedirect.java`'s package in smali `L...;` form. The lock-screen patch flips `redirectSecureReview()` in the merged extension — never duplicate `extendWith` for the same extension.
- Kotlin needs `-Xcontext-parameters` (already set in `patches/build.gradle.kts`). `morphe-patcher` is pinned to `1.7.0`; `1.8.0-dev` deprecates APIs used here, so don't bump blindly.
- `settings.gradle.kts` auto-discovers `patches/` and `extensions/<name>/`; don't hand-add includes. It also substitutes a sibling `../morphe-patcher` checkout when present.
- The extension intentionally uses `compileSdk 36` / `minSdk 26` even though the target app declares minSdk 37.

## Release and generated files

- **Never hand-edit `patches-list.json` or `patches-bundle.json`.** `patches-list.json` is produced by `./gradlew :patches:generatePatchesList`; both are regenerated and committed by the release workflow.
- Release with a tag: `git tag v1.0.5 && git push origin v1.0.5`. The workflow passes the tag as `-Pversion`, so `version` in `gradle.properties` is only a local default. A release must attach the `.mpp`; pushing source alone publishes nothing Morphe Manager can use.
- CI (`.github/workflows/build.yml`) runs `python -m compileall -q tools` plus `./gradlew build :patches:buildAndroid`.

## Device testing

- Patched builds install under a renamed package (`com.google.android.GoogleCamera.morphe`) next to stock. The official `MorpheApp/morphe-patches` **Change package name** patch is also required, with `updatePermissions` and `updateProviders` both enabled.
- Decisive signal: logcat tag `MorpheGalleryRedirect`, and the `ActivityTaskManager: START` line must show `act=android.intent.action.VIEW`, a `typ=`, and no `pkg=`. Use `tools/Watch-GalleryLaunch.ps1` or the raw `adb logcat` filter in `TESTING.md`.
- Add Me's EdgeTPU denial is native/vendor-side (vendor allowlist + SELinux), so it is not fixable in DEX. The patch forces the shipped CPU model set by rewriting the `camera.cottage_use_tpu` boolean reads.

## Docs map

`README.md` user install · `BUILDING.md` build/publish/maintenance · `COMPATIBILITY.md` verified device results · `FINDINGS.md` reverse-engineering evidence · `TESTING.md` device test matrix.
