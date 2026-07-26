# Third-party gallery for Pixel Camera

Tap the photo thumbnail in Pixel Camera and it opens **your** gallery instead of
demanding Google Photos.

It names no particular app. The thumbnail just fires a normal Android "view this
image" request, so whichever gallery you've installed picks it up — the same way
opening a photo from your file manager does. Tested with Immich; anything that
registers as an image or video viewer should work.

If you have Google Photos disabled, stock Pixel Camera refuses to open the
thumbnail at all and nags you to re-enable it. This fixes that.

Verified end to end on a stock, unrooted **Pixel 10 Pro XL** (Android 17,
Pixel Camera 10.4.117.936816638.14).

---

## Read this first

**This does not replace your Pixel Camera. It installs a second copy alongside
it.**

Pixel Camera is baked into the system partition and signed by Google. A modified
copy can't be installed over it on an unrooted phone — Android rejects the
signature and there's no way around that without root. So the patched build
installs under its own name (`com.google.android.GoogleCamera.morphe`) and shows
up as a second camera icon. Your original stays exactly where it is, untouched.

That has consequences worth knowing before you start:

- **The lock-screen and power-button-double-press shortcuts still open the
  stock camera.** Those are wired to the system camera app, which this isn't.
  You launch the patched one from its icon.
- **It won't update itself.** Google Play only updates the real package. When
  Pixel Camera updates, you redo this (about four minutes — see
  [Keeping it up to date](#keeping-it-up-to-date)).
- **Add Me needs an extra patch** and runs slower. Details below.
- **Everything else works**, including all lenses, Night Sight, Portrait, video
  and RAW.

---

## What you need

| | |
|---|---|
| A Pixel | tested on Pixel 10 Pro XL, Android 17 |
| A computer with `adb` | [Android platform-tools](https://developer.android.com/tools/releases/platform-tools) |
| Java 21 or newer | to run the patching tool |
| USB debugging enabled | Settings → System → Developer options |
| ~4 GB free disk | Pixel Camera is a 1.2 GB app |

You do **not** need root, a custom ROM, or Android Studio.

---

## Install

### 1. Build the patch bundle

There's no published release yet, so build it once — see
[BUILDING.md](BUILDING.md). It needs a JDK, an Android SDK and a free GitHub
token, and produces `patches/build/libs/patches-1.0.0.mpp`.

Everything after this step uses that file.

### 2. Get the tools

```bash
curl -fL -o morphe-desktop-all.jar \
  https://github.com/MorpheApp/morphe-desktop/releases/download/v1.12.0/morphe-desktop-1.12.0-all.jar

curl -fL -o patches-1.37.0.mpp \
  https://github.com/MorpheApp/morphe-patches/releases/download/v1.37.0/patches-1.37.0.mpp
```

The second one is the official Morphe patch collection. You need it for its
"Change package name" patch, which is what makes the install possible at all.

### 3. Copy Pixel Camera off your own phone

**Don't download Pixel Camera from a file-sharing site.** The real, current,
untampered app is already on your phone. Copy it from there:

```powershell
.\tools\Pull-PixelCamera.ps1 -OutputDirectory .\work\stock
```

This pulls the base app plus its ~19 feature modules, about 1.2 GB.

Check it's genuine before patching it — this should print Google's signing
certificate, `f0fd6c5b…60db83`:

```bash
python tools/apksigcert.py work/stock/base.apk
```

### 4. Bundle the parts into one file

Pixel Camera ships as a base app plus feature modules. The patcher wants them in
a single `.apkm`, which is just a zip:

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

### 5. Patch it

```bash
java -jar morphe-desktop-all.jar patch \
    --patches=./patches/build/libs/patches-1.0.0.mpp \
      -e "Use third-party gallery" \
      -e "Run Add Me without the EdgeTPU" \
    --patches=./patches-1.37.0.mpp \
      -O updatePermissions=true \
      -O updateProviders=true \
      -e "Change package name" \
    --exclusive \
    --out=./work/PixelCamera-patched.apk \
    --result-file=./work/result.json \
    ./work/PixelCamera.apkm
```

Takes a couple of minutes. When it finishes, `work/result.json` should end with
`"failedPatches":[]`.

Those two `-O` options matter: without them the install fails, because the app
declares a permission and a content provider that would collide with the stock
copy.

### 6. Install it

```bash
adb install -r work/PixelCamera-patched.apk
```

About a minute for 1.2 GB. Then grant its permissions so it doesn't prompt on
first launch:

```bash
for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION READ_MEDIA_IMAGES READ_MEDIA_VIDEO; do
  adb shell pm grant com.google.android.GoogleCamera.morphe android.permission.$p
done
```

You'll now have two camera icons. The patched one is the second.

---

## Using it

Take a photo, tap the thumbnail. If you have more than one gallery installed,
Android shows its usual "Open with" chooser — pick yours and hit **Always** to
make it the default from then on.

That's it. There are no settings and nothing to configure.

If you later re-enable Google Photos it becomes just another option in that
chooser rather than the forced one.

---

## The patches

Three, and you pick them at step 5:

| Patch | Use it? | What it does |
|---|---|---|
| **Use third-party gallery** | Always | The actual feature. |
| **Run Add Me without the EdgeTPU** | Yes, if you want Add Me | Without it, Add Me crashes the app instantly. See below. |
| **Use third-party gallery on lock screen** | Probably not | Read the warning below first. |

### Add Me

Add Me normally runs on the Tensor chip's AI accelerator, which is locked to
Google-signed apps. A renamed copy gets refused, and the app aborts rather than
coping — so tapping Add Me kills it.

Pixel Camera happens to ship a second, non-accelerated set of Add Me models. The
patch makes it load those instead. Add Me then works normally, just slower.

### Lock screen — read before enabling

When you shoot from the lock screen, Pixel Camera normally hands the photo to a
viewer under a rule that says *show only what was just taken, nothing else*.

Third-party galleries don't implement that rule. Turn this patch on and your
gallery may display **your entire photo library above the lock screen, without
unlocking**. It's off by default for that reason. Only enable it if that's
genuinely fine with you.

---

## If something goes wrong

| What you see | What it means |
|---|---|
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | The "Change package name" patch wasn't applied. Redo step 5. |
| `INSTALL_FAILED_DUPLICATE_PERMISSION` | Missing `-O updatePermissions=true`. |
| `INSTALL_FAILED_CONFLICTING_PROVIDER` | Missing `-O updateProviders=true`. |
| Thumbnail opens Messages, or the wrong app | Clear your default: `adb shell pm clear-package-preferred-activities <gallery package>`, then pick again. |
| Thumbnail does nothing, photo bounces back | Nothing installed can open that file type. Normal for RAW/DNG if you have no DNG viewer. The camera keeps working. |
| The app closes when you tap Add Me | The Add Me patch wasn't applied. Redo step 5 with `-e "Run Add Me without the EdgeTPU"`. |
| Patching fails with `401 Unauthorized` | Only happens when *building* the bundle yourself. See [BUILDING.md](BUILDING.md). |

To watch what's actually happening when you tap the thumbnail:

```powershell
.\tools\Watch-GalleryLaunch.ps1 -Clear
```

A working tap looks like this — action `VIEW`, a `typ=`, and no `pkg=`:

```
ActivityTaskManager: START u0 {act=android.intent.action.VIEW
    dat=content://media/external/images/media/1234 typ=image/jpeg flg=0x1 ...}
```

---

## Keeping it up to date

When Pixel Camera updates, the patched copy stays on the old version until you
redo it. Repeat steps 3–6, roughly four minutes.

First, check the patches still fit the new version:

```bash
python tools/verify_fingerprints.py work/stock/base.apk
```

`RESULT: PASS` means go ahead. Anything else means Google moved the code and the
patches need updating — see [BUILDING.md](BUILDING.md).

---

## Known limitations

- Lock-screen and power-button camera shortcuts open the stock app, not this one.
- No automatic updates.
- Add Me is slower than stock.
- Some Google-server-backed extras may not work, because Google's services only
  serve configuration to apps signed by Google. Photo and video capture,
  all lenses, Night Sight, Portrait, Panorama, Long Exposure and RAW were all
  verified working.
- Only tested on a Pixel 10 Pro XL. Other Pixels will probably work; nobody has
  checked.

---

## Uninstalling

```bash
adb uninstall com.google.android.GoogleCamera.morphe
```

Or long-press the icon and uninstall. Your original Pixel Camera is unaffected —
it was never modified.

---

## More detail

| | |
|---|---|
| [BUILDING.md](BUILDING.md) | Building the patch bundle from source |
| [FINDINGS.md](FINDINGS.md) | How the app was reverse-engineered, with the evidence |
| [COMPATIBILITY.md](COMPATIBILITY.md) | Which versions are verified, and the test results |
| [TESTING.md](TESTING.md) | The test procedure |

---

## Licence

GPL-3.0-or-later. See [LICENSE](LICENSE).

This project contains no Google code and no part of Pixel Camera. It's a
description of changes, applied by you, on your own machine, to a copy of an app
already on your own phone.
