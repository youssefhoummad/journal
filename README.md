# Journal (يوميات)

An offline Android journal app. Package `com.temzit.journal`, Arabic (RTL) and English (LTR) UI, phone and tablet layouts.

- No internet permission. Data never leaves the device.
- Text, checklists, photos, voice recordings and drawings in an entry; calendar, search, tags, moods, people; app lock; Markdown export and import.
- Phones are portrait only. Tablets rotate and use a centred column, two-column lists and a two-pane calendar in landscape.

## Build

```
gradle assembleDebug          # debug APK
gradle testDebugUnitTest      # JVM + Robolectric tests
```

Release signing reads `keystore.properties` (not in the repo). CI writes it from encrypted repository secrets.

## Releases

Pushing a tag `vX.Y` runs `.github/workflows/release.yml`: unit tests, emulator checks (phone and tablet, Arabic and English, screenshots uploaded as artifacts), then the signed APK is published on the Releases page after the signature, package, version and permissions are verified.
