# Pharaoh Ghost — Phase 16.2 download fixes + Pirate Phantom default

Version: 0.1.0-phase16.2-download-fixes (versionCode 23), installs
over 16.1 with the same trial signing certificate and keeps all
data. No new permissions. Phase 17 was not started.

## Owner-reported defects fixed

1. "HTTP 403: probe failed" (Niagara Launcher download): the engine
   probed Range support with a one-byte request and failed the whole
   download when a CDN refused that probe. Now a refused probe
   (400/403/405/406) falls back automatically to a plain GET with no
   Range header; a refused resume Range restarts as a plain GET from
   zero. Only a refused plain GET fails, with an owner-readable
   Arabic/English message instead of the raw "probe failed" label.
   Resume, segmented download, same-origin cookies, the
   pre-download confirmation and dangerous-file warnings are kept.
2. APKs named ".bin" ("Niagara Launcher v1.bin"): the file name is
   now corrected from the mime type (application/vnd.android.
   package-archive -> .apk) before confirmation, and after download
   from the file's own signature before the final save/list (ZIP
   containing AndroidManifest.xml -> .apk; clear zip/pdf/png/jpg/
   gif/webp signatures likewise). A known extension is never
   renamed, a genuine .bin stays .bin, dangerous-file warnings stay,
   and APKs are never auto-installed.

## Approved theme change

- Pirate Phantom is the default theme on a brand-new install only;
  its portrait/landscape images (plus welcome thumbnails) are
  bundled in the APK so it works from the first open offline.
  APK size grew by about 1.2 MB vs 16.1 for this. An existing
  install updating keeps its current theme (or none) untouched.
- The welcome flow gained a theme step (5 steps total): Pirate
  Phantom marked recommended and pre-selected, thumbnail cards with
  a live background preview, "No theme" option, and skip applies
  the recommended theme. Other welcome themes download from the
  existing store catalog after welcome; the store is unchanged.

## Verification

- 228/228 tests (unit + Robolectric Compose UI + Roborazzi goldens;
  new phone/tablet welcome-theme goldens recorded for this approved
  design change), including regressions: Range-refusing server
  (403 on Range, 200 on plain GET) completes byte-exact; APK content
  named .bin becomes .apk while a genuine .bin and a real .apk stay;
  fresh-install default vs existing-install theme preservation;
  welcome theme step pre-selects Pirate Phantom and skip applies it.
- Android Lint (release): 0 errors, 77 warnings, 1 hint.
- APK inspected: package com.pharaohghost.browser, versionCode 23,
  minSdk 26, targetSdk 36, icon identical to 16.1, same signing
  certificate as 16.1, no new permissions, bundled theme assets
  present, no keystore/secret in the source package.
- Not tested on a real device: the exact Niagara link/server, real
  MediaStore naming, and a true fresh-install welcome. Owner device
  confirmation is still pending.
