# Use third-party gallery — a Morphe patch for Pixel Camera

> Allows the Pixel Camera thumbnail to open captured media in the system-default
> gallery instead of requiring Google Photos.

Tapping the camera-roll thumbnail in the official Pixel Camera launches Google
Photos by explicit package name. With Photos disabled, Pixel Camera shows a
dialog asking you to re-enable it and cancels the launch. This patch replaces
that with a plain implicit `ACTION_VIEW` intent, so Android resolves whichever
gallery you have installed — honouring your default handler, and showing the
normal resolver dialog when you have not picked one.

The patch names no gallery. It does not reference Google Photos, Immich, or any
other package.

---

## 1. Feasibility on a stock, unrooted Pixel — read this first

**The bytecode patch is straightforward and verified. Installing the result is
the hard part, and it is not fully solved.**

### What is certain

**You cannot install a patched Pixel Camera under its own package name.** On
this device Pixel Camera is:

```
pkgFlags        = [ SYSTEM ... UPDATED_SYSTEM_APP ... ]
privatePkgFlags = [ ... PRIVILEGED PRODUCT ... ]
system copy     = /product/priv-app/GoogleCamera
signature       = Google release key (f0fd6c5b…60db83)
```

A patched APK is signed with your key, not Google's. Installing it over the
stock package fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` ("signatures do
not match previously installed version"), and because the app is baked into
`/product`, it cannot be uninstalled to make room. There is no unrooted
workaround. Morphe's **"Change package name"** patch is therefore mandatory, not
optional — the two installation modes are not both valid.

### What the rename costs — and does not cost

Renaming drops the app out of
`/product/etc/permissions/privapp-permissions-google-p.xml`, which is keyed by
package name. The ten privileged permissions it grants are listed in
[FINDINGS.md §4](FINDINGS.md). **None of them is used to open the camera, select
a lens, or run the computational pipeline.** Capture needs
`android.permission.CAMERA`, a normal runtime permission.

Positively verified on the device, so these are *not* blockers:

* Pixel Camera does **not** request `android.permission.SYSTEM_CAMERA`, so it
  only uses publicly enumerable camera IDs. No lens is reserved for system apps.
* The Pixel camera shared libraries (`com.google.android.camera.experimental2025`,
  `com.google.pixel.camera.services.cameraidremapper`, …) are declared as plain
  `<library>` entries with **no package restriction**, and Pixel Camera marks
  them all `android:required="false"`.
* Camera extensions come from a *separate* package
  (`ro.vendor.camera.extensions.package = com.google.android.apps.camera.services`),
  which Pixel Camera consumes as an ordinary client.
* There is **no package-name self-check and no signature check** anywhere on the
  camera path. The single `"com.google.android.GoogleCamera"` string comparison
  in the app is a Google Primes telemetry allowlist.

Known losses from the rename:

| Lost | Consequence |
|---|---|
| `INSTALL_PACKAGE_UPDATES` + the Lyric vendor-APEX installer role | Cannot push camera-HAL APEX updates. The already-installed HAL keeps working. |
| `INTERACT_ACROSS_USERS`, `ACCESS_BLOBS_ACROSS_USERS` | Multi-user / work-profile handoff features. |
| `CONTROL_DEVICE_LIGHTS`, `BIND_WALLPAPER`, `REBOOT`, `LOCAL_MAC_ADDRESS`, `MANAGE_WIFI_NETWORK_SELECTION`, `ALLOCATE_AGGRESSIVE` | Peripheral integrations. |
| System-app status | Will not be offered for the lock-screen camera shortcut or the power-button double-press gesture, which resolve to the *system* camera app. |
| Play-managed feature modules | Play will not serve `split_*` updates for an unknown package. All 21 APKs must be installed together, by hand. |

### Verified end to end on the target device

This has been built, patched, installed and exercised on a stock, unrooted
Pixel 10 Pro XL (`mustang`, Android 17, `CP2A.260705.006`). Full evidence in
[COMPATIBILITY.md](COMPATIBILITY.md). Summary:

* **Installs.** `adb install -r` of the merged, renamed, re-signed 1.18 GB APK:
  `Success` in 53 s, as `com.google.android.GoogleCamera.morphe`. The stock
  Pixel Camera stays installed and untouched.
* **Camera works without privileged status.** The patched app installs with
  `pkgFlags=[ HAS_CODE … ]` — no `SYSTEM`, no `PRIVILEGED`. It still cold-starts
  in 325 ms, shows a live viewfinder, and offers the full zoom ladder
  `.5 / 1x / 2 / 5 / 10`, so **ultrawide and telephoto are both reachable**.
* **Capture works.** Photo (`image/jpeg`) and video (`video/mp4`) both saved.
* **The redirect works with Google Photos disabled and shows no prompt.**

### What is still NOT verified

* **That every Pixel feature survives.** Night Sight, Video Boost, Add Me,
  Camera Coach and Pro Zoom were not exercised. GMS refuses to serve Phenotype
  flags and MobileDataDownload payloads to a non-Google-signed package
  (`GoogleCertificatesRslt: not allowed`), which is harmless for capture but may
  break features that download models or depend on server-side flags.
* **Long-term behaviour** — Play will not update a renamed package, and its
  dynamic feature modules are frozen at whatever you merged in.

**Bottom line:** the patch works, and a renamed Pixel Camera is genuinely usable
on a stock unrooted Pixel. The cost is the ten privileged permissions listed
below, GMS flag delivery, and manual updates.

---

## 2. What the patch does

Pixel Camera funnels all three camera-roll launch paths through one method,
which already calls `Intent.resolveActivity(...)`, already wraps
`startActivityForResult` in a `try`/`catch`, and already sets
`FLAG_GRANT_READ_URI_PERMISSION`. The patch reuses all of it.

**Four mutations, two fingerprints, no subsystem replaced.**

1. **Redirect the launch.** One `invoke-static` inserted at instruction 0 of the
   launcher, before the app's own `resolveActivity` check. The injected helper
   rewrites the intent in place:
   * action → `android.intent.action.VIEW`
   * package, component and selector → cleared
   * data → unchanged (Pixel Camera's own URI)
   * MIME type → the existing one; otherwise `ContentResolver.getType`;
     otherwise the file extension; otherwise `image/*` or `video/*`
   * `FLAG_GRANT_READ_URI_PERMISSION` → ensured

2. **Neutralise the Google Photos availability gate.** Three probe calls
   (`getPackageInfo` wrapper, `getApplicationEnabledSetting`,
   `isPackageSuspended`) are replaced with extension statics of identical shape.
   This removes the "install Photos" and "Photos is disabled" dialogs.

Failure handling is the app's own, unchanged:

| Situation | Result |
|---|---|
| URI is null | Helper leaves the intent alone; the app's `resolveActivity` guard cancels |
| No compatible activity | `resolveActivity` returns null; the app restores the thumbnail and cancels |
| Target throws on launch | The app's existing `catch` logs "Error starting activity. Aborting." and returns false |
| Helper itself throws | Caught internally; the intent is left untouched |

### Three patches

| Patch | Default | What it does |
|---|---|---|
| **Use third-party gallery** | enabled | Everything above. Leaves lock-screen captures on the stock Google Photos path. |
| **Use third-party gallery on lock screen** | disabled | Also redirects secure (lock-screen) captures. Depends on the patch above. |
| **Run Add Me without the EdgeTPU** | disabled | Unrelated to the gallery. Fixes the Add Me crash that a *renamed* build hits, by loading Add Me's CPU models instead of its Tensor EdgeTPU models. Enable it if you rename the package; leave it off otherwise. |

They are split because the lock screen is a genuine security boundary. When the
camera is launched over the lock screen, Pixel Camera builds a *secure* review
intent (`android.provider.action.REVIEW_SECURE`) whose contract is that the
viewer shows only the items captured during this locked session. **A
third-party gallery does not implement that contract** — it receives a plain
`ACTION_VIEW` and may show your entire library above the lock screen without
authentication. Enable the second patch only if you accept that.

The second patch touches no Pixel Camera bytecode at all. The base patch always
injects the same single call, and the helper consults
`GalleryRedirect.redirectSecureReview()`, which ships returning false; the
lock-screen patch rewrites that one extension method to return true. So the two
patches never depend on each other's instruction offsets.

Full evidence, disassembly and rationale: **[FINDINGS.md](FINDINGS.md)**.

### Why not just delete `setPackage`?

Because nothing would handle the result. Measured on the target device:

| Intent | Resolves to |
|---|---|
| `android.provider.action.REVIEW` | **nothing** |
| `…photos.mars.api.ACTION_REVIEW` | **nothing** |
| `VIEW` + `content://…` + no MIME type | Messages, Google app — no gallery |
| `VIEW` + `content://…` + `*/*` | no gallery |
| `VIEW` + `content://…` + `image/jpeg` | Files, Immich, ChatGPT, KOReader |

The action must change *and* a MIME type must be supplied, which is only
possible after the URI is set — hence hooking the launcher rather than the
intent factory.

---

## 3. Repository layout

```
.
├── README.md                     this file
├── FINDINGS.md                   reverse-engineering evidence
├── COMPATIBILITY.md              per-version verification table
├── TESTING.md                    test procedure
├── LICENSE                       GPL-3.0
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/gradle-wrapper.properties
├── extensions/
│   ├── proguard-rules.pro
│   └── pixelcamera/              -> extensions/pixelcamera.mpe
│       ├── build.gradle.kts
│       └── src/main/
│           ├── AndroidManifest.xml
│           └── java/app/morphe/extension/pixelcamera/gallery/GalleryRedirect.java
├── patches/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/kotlin/app/morphe/patches/pixelcamera/
│       │   ├── shared/Constants.kt          compatibility metadata
│       │   └── gallery/
│       │       ├── Extension.kt             shared extension descriptors
│       │       ├── Fingerprints.kt          detection
│       │       ├── UseThirdPartyGalleryPatch.kt            base patch
│       │       └── UseThirdPartyGalleryOnLockScreenPatch.kt  opt-in patch
│       └── test/kotlin/…/FingerprintsTest.kt
├── tools/
│   ├── dexscan.py                dependency-free APK/DEX/AXML analyser
│   ├── apksigcert.py             signing-certificate fingerprint
│   ├── verify_fingerprints.py    checks fingerprints against a real APK
│   ├── Pull-PixelCamera.ps1      pull the APK set from your own phone
│   ├── Install-Patched.ps1       multi-APK install with error triage
│   └── Watch-GalleryLaunch.ps1   filtered logcat
└── .github/workflows/build.yml
```

Detection (`Fingerprints.kt`) is deliberately separate from mutation
(`UseThirdPartyGalleryPatch.kt`): a fingerprint that stops matching aborts the
patch with a message naming the exact structure it expected, rather than
silently patching one of the two targets.

---

## 4. Building

### Prerequisites

| | |
|---|---|
| JDK | 21 (Temurin). AGP 9.1 and the CI both use 21. |
| Gradle | supplied by the wrapper (9.6.1) |
| Kotlin | supplied by the Morphe Gradle plugin |
| Morphe Patcher | 1.7.0 (pinned in `gradle/libs.versions.toml`) |
| Morphe patches plugin | 1.3.3 (pinned in `settings.gradle.kts`) |

### GitHub Packages credentials — required

`app.morphe:*` artifacts are published to GitHub Packages, which requires
authentication **even for public packages**. Without credentials the build fails
at dependency resolution with `401 Unauthorized`.

Create a classic personal access token with the **`read:packages`** scope, then
either put it in `~/.gradle/gradle.properties`:

```properties
gpr.user=<your github username>
gpr.key=<the token>
```

or export it:

```bash
export GITHUB_ACTOR=<your github username>
export GITHUB_TOKEN=<the token>
```

The Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`)
is included, so no local Gradle install is needed.

### Build

```bash
./gradlew build                          # compile patches + extension, run unit tests
./gradlew :patches:generatePatchesList   # produce the .mpp patch bundle
./gradlew test                           # unit tests only
```

The bundle lands in `patches/build/libs/`.

**Verified.** `./gradlew build` completes (`BUILD SUCCESSFUL`, 8/8 unit tests
passed) on Windows 11 with Gradle 9.6.1 and **Temurin JDK 25** — a newer JDK
than upstream CI's 21, which turned out not to matter. Output:
`patches/build/libs/patches-1.0.0.mpp`.

You also need an **Android SDK**, because the extension is an AGP application
module that R8 processes. Command-line tools alone are enough — no Android
Studio:

```bash
# download commandlinetools-win-<build>_latest.zip from
# https://developer.android.com/studio#command-tools, unzip to
#   %LOCALAPPDATA%\Android\Sdk\cmdline-tools\latest
sdkmanager --sdk_root=%LOCALAPPDATA%\Android\Sdk "platforms;android-36" "build-tools;36.0.0"
```

then point the build at it via `local.properties` (git-ignored):

```properties
sdk.dir=C:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
```

Without it the build fails at `:extensions:pixelcamera:minifyReleaseWithR8`
with *"SDK location not found."*

**Nothing is pushed anywhere.** The GitHub token is a *download* credential for
one Maven repository. `app.morphe:morphe-patcher` is not on Maven Central (404)
and not on JitPack (404); GitHub Packages is the only host and it returns 401 to
anonymous requests, which is why the token exists. It needs no repo, no write
scope, and this project never contacts GitHub again after dependency
resolution.

---

## 5. Obtaining the Pixel Camera APK

**Do not redistribute Google's APK.** The genuine, current build is already on
your phone — pull your own copy:

```powershell
.\tools\Pull-PixelCamera.ps1 -OutputDirectory .\work\stock
```

This runs `adb shell pm path com.google.android.GoogleCamera` and pulls every
part. Then confirm it is the real thing and that the patch will apply:

```bash
python tools/dexscan.py info            work/stock/base.apk
python tools/apksigcert.py              work/stock/base.apk    # expect f0fd6c5b…60db83
python tools/verify_fingerprints.py     work/stock/base.apk    # expect RESULT: PASS
```

`work/` is git-ignored, as are all APK extensions.

Pixel Camera is an app bundle. On the target device that is `base.apk` plus 20
`split_*` feature/asset modules, about 1.2 GB total. **All DEX code is in
`base.apk`;** the splits carry assets and a few feature-specific `.so` files.
Keep every part — a missing feature module breaks that feature.

---

## 6. Patching

Patching is done with **Morphe Desktop** — the CLI/GUI tool; the old
`morphe-cli` repository now redirects there. Its release JAR is public and needs
no authentication:

```bash
curl -fL -o morphe-desktop-all.jar \
  https://github.com/MorpheApp/morphe-desktop/releases/download/v1.12.0/morphe-desktop-1.12.0-all.jar
```

You also need the official patch bundle, which supplies "Change package name":

```bash
curl -fL -o patches-1.37.0.mpp \
  https://github.com/MorpheApp/morphe-patches/releases/download/v1.37.0/patches-1.37.0.mpp
```

Verified against Morphe Desktop **1.12.0** by running `patch --help` and
`list-patches` locally. Note the flag shapes — `--patches`/`-p` is repeatable,
and `-e`/`-d` apply to the *preceding* `--patches` bundle:

```bash
java -jar morphe-desktop-all.jar patch \
    --patches=./patches/build/libs/<this-bundle>.mpp \
      -e "Use third-party gallery" \
    --patches=./patches-1.37.0.mpp \
      -e "Change package name" \
      -O packageName=com.google.android.GoogleCamera.gallery \
      -O updatePermissions=true \
      -O updateProviders=true \
    --exclusive \
    --out=./work/patched \
    --result-file=./work/result.json \
    ./work/stock/base.apk
```

Flags worth knowing (all confirmed from `patch --help`):

| Flag | Meaning |
|---|---|
| `-e, --enable=<name>` / `-d, --disable=<name>` | select patches by name |
| `--exclusive` | disable everything except what you enabled — use it |
| `-O, --options=<key=value>` | patch option values |
| `-o, --out=<path>` | output path |
| `-i, --install[=<serial>]` | install straight to an adb device after patching |
| `-r, --result-file=<path>` | JSON report of the run — useful for triage |
| `--keystore=<path>`, `--keystore-entry-alias` (default `Morphe`) | signing |
| `-f, --force` | skip the APK version-compatibility check |
| `--striplibs=arm64-v8a` | drop other ABIs (Pixel Camera is arm64-only already) |

### Patch selection

This project's patches have no options:

| Patch | Enable when |
|---|---|
| `Use third-party gallery` | always — this is the patch you want |
| `Run Add Me without the EdgeTPU` | whenever you rename the package, which you must |
| `Use third-party gallery on lock screen` | only if you accept the lock-screen exposure described in §2 |

So the usual selection is:

```
--patches=./patches/build/libs/<this-bundle>.mpp \
  -e "Use third-party gallery" \
  -e "Run Add Me without the EdgeTPU"
```

The lock-screen patch depends on the base patch, so enabling it alone still
pulls the base patch in.

### Rename options

Confirmed from `list-patches --with-options` on the official 1.37.0 bundle. The
patch is **disabled by default**, and its default `packageName` value simply
appends `.morphe`:

| Option | Value | Why |
|---|---|---|
| `packageName` | e.g. `com.google.android.GoogleCamera.gallery` | must differ from the stock package; leaving it `Default` yields `…GoogleCamera.morphe`, which also works |
| `updatePermissions` | **true** | avoids `INSTALL_FAILED_DUPLICATE_PERMISSION` from `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` |
| `updateProviders` | **true** | avoids `INSTALL_FAILED_CONFLICTING_PROVIDER`; note `SpecialTypesProvider`'s authority is not package-prefixed |

The official bundle's own description of the rename patch is a fair warning:
*"Changing the package name of the app can lead to unexpected issues."*

### Splits: build a `.apkm` first (verified)

Morphe Desktop **accepts a `.apkm` and merges the splits into one universal
APK** before patching. A *directory* of APKs is rejected.

This matters: the `split_*.apk` manifests declare the same `package` as the
base, so renaming only `base.apk` would break `adb install-multiple` with a
package mismatch. Merging removes the problem — you install a single APK with
plain `adb install`.

A `.apkm` is just a zip of the parts, so build one from what you pulled:

```bash
python - <<'EOF'
import os, zipfile
src, out = 'work/stock', 'work/PixelCamera.apkm'
with zipfile.ZipFile(out, 'w', zipfile.ZIP_STORED, allowZip64=True) as z:
    for p in sorted(f for f in os.listdir(src) if f.endswith('.apk')):
        z.write(os.path.join(src, p), p)
print('wrote', out)
EOF
```

Then pass `work/PixelCamera.apkm` as the `<apk>` argument. Expect ~1.2 GB in and
~1.2 GB out.

> **Note.** In the verified run, `-O packageName=<value>` placed before its
> `-e "Change package name"` was *not* picked up — the result file recorded
> `packageName=Default`, and the output package was
> `com.google.android.GoogleCamera.morphe` (the patch's default `.morphe`
> suffix). That is a perfectly good package name, so this was left alone. If you
> need a specific name, check the option actually applied by reading the
> `--result-file` JSON before installing.

---

## 7. Installing

```powershell
.\tools\Install-Patched.ps1 -ApkDirectory .\work\patched
```

This uses `adb install-multiple`, which is mandatory for a split app. The script
triages the common failures. In short:

| Error | Cause |
|---|---|
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | package name still matches the Google-signed stock app |
| `INSTALL_FAILED_DUPLICATE_PERMISSION` | enable `updatePermissions` |
| `INSTALL_FAILED_CONFLICTING_PROVIDER` | enable `updateProviders` |
| `INSTALL_PARSE_FAILED_NO_CERTIFICATES` | output was not signed |

Grant permissions up front if you want to skip the prompts:

```bash
for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION READ_MEDIA_IMAGES READ_MEDIA_VIDEO; do
  adb shell pm grant <your.package.name> android.permission.$p
done
```

The stock Pixel Camera stays installed and untouched.

---

## 8. Testing

See **[TESTING.md](TESTING.md)** for the full matrix. The one test that decides
whether any of this works:

```powershell
.\tools\Watch-GalleryLaunch.ps1 -Clear
```

Take a photo, tap the thumbnail, and look for:

```
ActivityTaskManager: START u0 {act=android.intent.action.VIEW
    dat=content://media/external/images/media/NNNN typ=image/jpeg flg=0x1 ...}
```

`act=` must be `android.intent.action.VIEW` and **`typ=` must be present**. An
untyped implicit VIEW does not match a gallery's `image/*` filter and is the
most likely cause of the wrong app opening.

---

## 9. Known limitations

* **Lock-screen capture is not redirected** unless the separate
  "Use third-party gallery on lock screen" patch is enabled, and enabling it may
  expose your library above the lock screen.
* **The renamed app will not be the lock-screen / power-button camera.** Those
  shortcuts resolve to the system camera app, which the patched build is not.
* **Feature modules must be installed manually.** Play will not update the
  splits of a renamed package.
* **When Google Photos is enabled it becomes one candidate among many**, not the
  forced target. Set it as your default handler if you want it back.
* **RAW/DNG and other exotic types** resolve to whatever handles them; if
  nothing does, the app cancels cleanly and the camera keeps working.
* **The gate fingerprint matches one English log string.** If Google reworks
  that message the patch fails loudly and needs a fingerprint update.
* **Not a Google Photos replacement.** Only the thumbnail handoff changes;
  nothing else in Pixel Camera is altered.

---

## 10. Maintaining across Pixel Camera updates

When a new Pixel Camera ships:

```powershell
.\tools\Pull-PixelCamera.ps1 -OutputDirectory .\work\stock-new
```
```bash
python tools/verify_fingerprints.py work/stock-new/base.apk
```

* **`RESULT: PASS`** — add the version to `Constants.kt` and
  [COMPATIBILITY.md](COMPATIBILITY.md). Nothing else to do.
* **`0 match(es)`** — the structure moved. Re-run the sweep:

  ```bash
  python tools/dexscan.py hunt work/stock-new/base.apk --out findings.json
  python tools/dexscan.py xref work/stock-new/base.apk \
      --string "com.google.android.apps.photos" --context 8
  python tools/dexscan.py dump work/stock-new/base.apk --class '^L<class>;$'
  ```

  Then adjust the filters in `Fingerprints.kt` — never add a defining class or
  method name, which change every release.
* **`2+ match(es)`** — ambiguous. Tighten with an extra structural filter before
  trusting it.

---

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

This repository contains **no** Google code and **no** Pixel Camera binary. It
contains a patch description that is applied locally, by you, to a copy of the
app you already have on your own device.
