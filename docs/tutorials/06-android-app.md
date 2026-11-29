# 6. Build the Android app

The Android app is a thin native shell (Java, no external libraries) around a WebView that renders the same UI as the web version. The package is `hu.codelayer.foresthome`, min SDK 26, target SDK 35.

## Option A — Android Studio

1. Install Android SDK 35 and JDK 17.
2. Open the repository directory in Android Studio and sync Gradle (Android Gradle Plugin 8.7.3).
3. Run the `app` configuration on a device or emulator.

From the command line, after setting `ANDROID_HOME`:

```sh
gradle assembleDebug
```

## Option B — manual build, no Gradle

`build-manual.sh` calls the SDK tools directly (aapt2, javac, d8, zipalign, apksigner).

```sh
ANDROID_SDK_ROOT=/path/to/sdk ./build-manual.sh
```

Requirements: platform **36** (`platforms/android-36/android.jar`), build-tools **36.0.0**, a Java runtime that includes the `jdk.compiler` module, and `keytool` (a debug keystore is generated). The script compiles, dexes, signs and verifies the APK, then writes `app/build/outputs/apk/debug/ErdoOtthon-<version>-debug.apk`.

!!! note
    The manual build has produced a signed APK and verified its archive contents. Launch and network behaviour on a physical phone has not been tested in the build environment — if something breaks, see below.

## Install and first run

1. Install the APK (`adb install -r <apk>` or copy it to the phone).
2. Open **ErdőOtthon**. On the first launch it seeds the built-in sources and starts a refresh. Allow notifications when asked (Android 13+).
3. A periodic job then refreshes enabled sources roughly every six hours, subject to battery and connectivity. The **↻** button refreshes immediately.
4. To import a post: in a browser or Facebook, use **Share → ErdőOtthon**; the URL and text land in the import form.

## If it crashes

The app has an in-app diagnostic screen that shows startup failures and WebView errors — copy or screenshot the stack trace. For crashes that close the app before that screen can appear:

```sh
adb logcat -d -b crash -v time
```

or filter Android Studio Logcat on `hu.codelayer.foresthome`.

## Next

[Publish the Pages snapshot →](07-publish-pages.md) · or read [Android internals](../theory/android.md)
