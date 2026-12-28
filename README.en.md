# GS Control

An English and Vietnamese Android app for the **FIIL GS** open-ear earbuds (the Chinese-market model). [Tiếng Việt](README.md)

The international FIIL app does not recognise these earbuds, and the one that does, `fiil+`, is in Chinese only. GS Control does the everyday controls without ads, an account or internet access.

> This is a personal project. It is not made, approved or supported by FIIL. "FIIL" and the product design belong to their owner.

| Earbuds | Sound | Controls |
|---|---|---|
| ![Battery of both earbuds and the case, sound in use, quick switches](docs/images/en-home.webp) | ![Ten-band equalizer](docs/images/en-sound.webp) | ![Touch controls](docs/images/en-control.webp) |

## What it does

- Battery of the left earbud, right earbud and case
- FIIL's 3 sound modes and 12 presets
- A 10-band equalizer: try it while music plays, or save it in the earbuds so that it works with every device
- Touch controls for each earbud: single, double and triple tap, and hold
- Two devices at once, low latency, prompt volume, factory reset
- Light and dark theme, English and Vietnamese

It does not update firmware and does not unlock LDAC.

## Install

1. Pair the earbuds in Android's Bluetooth settings.
2. Download `GS-Control.apk` from [Releases](../../releases) and open it on the phone (Android 8 or newer).
3. Open GS Control and allow the Bluetooth permission.

`fiil+` and GS Control cannot use the earbuds at the same time. If GS Control says the earbuds are busy, close `fiil+`.

## Before you save an equalizer

Saving writes to the earbuds' own memory. The app writes only the slot that the custom equalizer uses, reads it back from both earbuds, and puts the old content back if something does not match. It stops without writing if the memory does not look as expected.

It has been tested on one pair of FIIL GS with one phone. Factory reset has not been tested. Use it at your own risk.

After saving here, `fiil+` still shows the slider positions that were last saved in `fiil+`, although the earbuds play the new sound.

## Build

You need Windows, a JDK, and the Android SDK with platform `android-37.0` and build-tools `37.0.0`. There is no Gradle project.

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

This runs the tests, builds the app and writes `dist/GS-Control.apk`. The first build creates your own signing key in `signing/`. Keep that folder private, and keep a copy: Android accepts an update only if the same key signed it.

| Folder | Content |
|---|---|
| `app/src/.../proto` | Messages, equalizer maths and safe saving. Plain Java, no Android |
| `app/src/.../link` | Bluetooth connection |
| `app/src/.../ui` | Screens |
| `test` | Tests, with data recorded from real earbuds |

## License

[MIT](LICENSE) for the code and the icons. The license does not cover the pictures of the earbuds and the case (`app/res/drawable-nodpi`, also visible in the screenshots): those come from FIIL product photos and belong to FIIL.
