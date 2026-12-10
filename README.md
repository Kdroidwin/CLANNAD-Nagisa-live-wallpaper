# CLANNAD「古河渚」ライブ壁紙: Android 17対応

This project rebuilds the supplied APK's application code for `compileSdk 37` and `targetSdk 37`. It retains the original APK's compiled resources, image/XML assets, settings screens, and Google Play LVL classes, then merges the new Java classes into the original DEX so the APK keeps its original `minSdk 7` compatibility. The original Java/Kotlin source was not available; this repository contains the reconstructed Java implementation and build tooling.

## Build

Use JDK 17, Android SDK Platform 37, and Build Tools 36.0.0. Create an untracked `local.properties` file with `sdk.dir` set to your Android SDK path, then place the original `jp.co.prot.wallpaper.nagisa.apk` at the project root. The APK is required by the packaging task to preserve the original compiled resources and license library; it is intentionally excluded from this public source repository. With those inputs available, run:

```sh
./gradlew buildLegacyDebug
```

The installable debug APK is written to `app/build/outputs/apk/debug/nagisa-api37-debug.apk`. The packaging step combines the new Manifest and classes with the original compiled resources and DEX, then aligns and signs the APK with a generated local debug key.

The debug APK can be installed as a fresh install. Android will reject it as an update over an original signed release because the original developer signing key was not supplied.

## App-internal home screen

The launcher opens the app-only Canvas screen. Its `WallpaperRenderer` also serves the registered live wallpaper. Both paths read the legacy default SharedPreferences keys for clock type, color, second hand, city and deep-night character display; the new character, background, scale and position controls are saved to the same preferences used by both renderer entry points. Selecting “ライブ壁紙” opens Android's wallpaper picker. The app does not call `WallpaperManager.setResource`, `setBitmap` or `setStream`.

## Verification limits

The original Java/Kotlin project was not present beside the supplied APK. The new source reuses its XML, bitmap, compiled resources and DEX library. The original black preview and the first reconstructed build's AssetManager startup crash were reproduced and fixed. The fixed bytecode was run on an Android 17/API 37 Xperia: the in-app home and standard wallpaper preview displayed the scene. The preview was closed without setting it as the system wallpaper. The final APK uses a local debug key and cannot update an install signed by the original developer key. See [ANDROID17_TEST_REPORT.md](ANDROID17_TEST_REPORT.md) for test details and remaining runtime checks.
