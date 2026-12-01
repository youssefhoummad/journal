<p align="center">
  <img src="docs/store/icon-512.png" width="128" alt="Journal app icon">
</p>

<h1 align="center">Journal (يوميات)</h1>

<p align="center">A private, offline journal for Android, in Arabic and English.</p>

<table align="center">
  <tr>
    <td><img src="docs/store/screenshots/03-home.jpg" width="220" alt="Home with recent entries"></td>
    <td><img src="docs/store/screenshots/02-calendar.jpg" width="220" alt="Calendar with mood markers"></td>
    <td><img src="docs/store/screenshots/01-editor.jpg" width="220" alt="Entry editor with the add sheet"></td>
  </tr>
</table>

The screenshots use invented sample entries.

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
