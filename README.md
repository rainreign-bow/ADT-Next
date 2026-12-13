# ADT Next 0.6 documentation

Dec 13, 2026 · @rainreign-bow

## Overview

ADT Next is a lightweight Eclipse plugin for building Android apps in Java and XML. Its build engine runs on Apache Ant, without Gradle, and uses the official Android tools.

A build runs in this order:

1. Collect libraries from `libs/` and Apache Ivy.
2. Merge manifests and process resources with `aapt2`.
3. Compile Java with `javac` (Java 8 language level).
4. Convert classes to DEX with `d8`.
5. Package, align with `zipalign` and sign with `apksigner` (debug key).
6. Install and launch on a physical device with `adb`.

| Requirement | Version or note |
| --- | --- |
| Operating system | Windows 10 or 11 |
| IDE | Eclipse 2024-06 (baseline) with Java development tools |
| Java | JDK 17 |
| Build tool | Apache Ant 1.10.x |
| Android platform | Any installed `android-N` |
| Build-Tools | 28 or newer (must include `d8`) |
| Command-line Tools | Needed by the SDK Manager |
| Platform-Tools | 30 or newer for Wi-Fi debugging |

There is no emulator, Kotlin or Jetpack Compose support. Builds work offline once the SDK and libraries are on disk.

## Installation and first setup

1. Install JDK 17 and Apache Ant 1.10.x.
2. Install the Android Command-line Tools into `<sdk>\cmdline-tools\latest`.
3. Optional first-time SDK download: set `ANDROID_HOME` and run `scripts\setup-sdk.bat`.
4. Close Eclipse and remove any older ADT Next jar from its `dropins` folder.
5. Copy `dist\com.adtnext.eclipse_0.6.0.jar` into `dropins`.
6. Start Eclipse once with `eclipse.exe -clean`.
7. Open **Window > Preferences > ADT Next** and fill in the fields below.

| Preference | What to choose |
| --- | --- |
| Android SDK | The SDK root folder |
| Apache Ant | The Ant root folder (contains `lib\ant-launcher.jar`) |
| JDK 17 | The JDK root folder, not its `bin` folder |
| Mode offline | Stops Ivy from downloading |

Defaults come from `ANDROID_HOME`, `ANT_HOME` and `JAVA_HOME`.

The plugin interface is currently in Indonesian. This document quotes labels as they appear on screen.

## Creating and opening projects

### New project

Choose **File > New > Project > Android (ADT Next) > Android Project**.

- Set the project name, package and app name.
- Choose **Compile SDK**, **Minimum SDK** and **Target SDK**. An **SDK Manager...** button installs missing platforms.
- Optionally tick **AndroidX AppCompat**, which is downloaded through Ivy. It needs minimum SDK 21 and compile SDK 34 or newer.

### Existing old-ADT project

Old ADT projects run without conversion.

1. Choose **File > Import > General > Existing Projects into Workspace**.
2. Import its library projects too, such as `appcompat_v7`.
3. Right-click the project and choose **ADT Next > Sync (R.java dan Library)**.
4. Choose **Run As > Android Application**.

Source files, the manifest and properties are not modified. ADT Next writes only to `gen/` and `build/`. In the build copy of the manifest it fills in a missing `android:exported`. It also raises an old manifest target SDK below 24, unless you set the target yourself.

After changing resources in a project that was not converted, run Sync again. **ADT Next > Convert to ADT Next Project** is optional and adds automatic resource building.

## Building, running and debugging on a device

One click builds the APK, installs or updates it, and opens the app.

| Action | How | Result |
| --- | --- | --- |
| Run | **Run Android** button, `Ctrl+Alt+R`, or Run As > Android Application | Build, install, launch |
| Build APK only | ADT Next > Build Debug APK | `build/<project>-debug.apk` |
| Clean | ADT Next > Clean Android Build | Removes `build/` |
| Logs | ADT Next > Logcat | App log in the Console; stop it in the Progress view |

If several devices are connected, ADT Next asks which one to use.

### USB

Enable **Developer options > USB debugging**, connect the cable and accept the prompt on the phone. Some Windows PCs also need the manufacturer's USB driver.

### Wi-Fi

Open **ADT Next > Perangkat Wi-Fi**, or the **Wi-Fi** toolbar button. The phone and PC must be on the same network.

- **Android 11 or newer:** turn on Wireless debugging, click **Pair dengan QR** and scan the code from the phone. Pairing is needed once.
- **If the QR code is not detected:** use **Pair dengan kode** and enter the address and 6-digit code shown on the phone.
- **Android 10 or older:** connect USB once, click **USB ke Wi-Fi**, then unplug. Repeat after the phone restarts.
- Run reconnects known devices automatically. **Cari dan sambungkan** does it on demand and **Putuskan** disconnects.

"Debugging" here means running, installing and reading logs. There is no breakpoint debugger.

## SDK Manager and project properties

No SDK version is locked: you choose what to install and what each project uses.

### SDK Manager

Open **ADT Next > SDK Manager** or the toolbar button.

- **Muat daftar online** loads the available packages. A filter box narrows the list.
- Tick packages, then **Pasang / perbarui** (install or update) or **Hapus** (remove).
- Licences are shown to you and are never accepted automatically.
- Without Command-line Tools, only installed packages are listed.

### Properties > Android

Right-click a project and choose **Properties > Android**.

| Setting | Effect |
| --- | --- |
| Compile dengan (build target) | Platform used to compile, or the newest installed |
| Minimum SDK | Oldest Android version the app supports |
| Target SDK | Behaviour level the app is built for |
| Build-Tools | A specific version, or automatic |
| Is Library | Marks a library project |
| Library project | Add or remove references |

Values are saved to `project.properties`. Choosing **(ikuti manifest)** takes the SDK level from `AndroidManifest.xml`.

A minimum SDK below 21 works while the app stays under 64K methods. A target SDK below 24 is kept if you choose it, but Android 15 and newer refuse to install it.

## Libraries: JAR, AAR, Apache Ivy, library projects

ADT Next accepts local files, online dependencies and Eclipse library projects, and shows their classes in the Java editor.

- **JAR and AAR:** copy into `libs/`, then run Sync.
- **Apache Ivy:** create `ivy.xml` in the project root, then run Sync.
- **Library projects:** add them in Properties > Android. A library may have its own `libs/` and `ivy.xml`.

Ivy searches `%USERPROFILE%\.adtnext\repo` (Maven layout), then Google, then Maven Central. An `ivysettings.xml` in the project root replaces this order. Downloads are cached in `%USERPROFILE%\.adtnext\ivy-cache`, so one online Sync is enough for later offline builds.

Example `ivy.xml` with AppCompat and Biometric:

```xml
<ivy-module version="2.0">
  <info organisation="app" module="app"/>
  <configurations><conf name="default"/></configurations>
  <dependencies>
    <dependency org="androidx.appcompat" name="appcompat" rev="1.7.0" conf="default->default"/>
    <dependency org="androidx.biometric" name="biometric" rev="1.1.0" conf="default->default"/>
    <override org="org.jetbrains.kotlin" rev="1.8.22"/>
  </dependencies>
</ivy-module>
```

The `override` line prevents duplicate Kotlin classes. AndroidX and `android.support.*` cannot be mixed in one project.

## Editing tools: XML wizard and layout preview

### New Android XML File

Press `Ctrl+Alt+N`, or choose **ADT Next > New Android XML File**. Pick a type, name the file and click Finish. The file is created in the right folder with a starting skeleton and opened.

| Type | Folder | Root elements offered |
| --- | --- | --- |
| Layout | `res/layout` | LinearLayout, RelativeLayout, FrameLayout, ScrollView, ConstraintLayout, RecyclerView |
| Values | `res/values` | resources |
| Drawable shape, selector, vector | `res/drawable` | shape, selector, vector |
| Menu | `res/menu` | menu |
| Animation | `res/anim` | set, alpha, translate, scale, rotate |
| Color state list | `res/color` | selector |
| XML | `res/xml` | PreferenceScreen, paths, network-security-config |

An optional qualifier such as `land`, `night` or `v31` creates the matching folder. ConstraintLayout and RecyclerView need their AndroidX libraries.

### Layout preview

Open **Window > Show View > Other > ADT Next Preview**. The preview is approximate: themes, styles, PNG images and custom views are not reproduced. Vector drawables are drawn.

### Resource building

For converted and new projects, `R.java` and `BuildConfig.java` update when resources or the manifest change. `aapt2` errors appear in the Problems view.

## Command line and project.properties reference

The same engine builds projects without Eclipse. A project's `build.xml` imports `dist/engine/build-android.xml`, as `samples/HelloWorld` shows.

| Command | Result |
| --- | --- |
| `ant resources` | Generate `R.java` and the library list |
| `ant debug` | Signed debug APK |
| `ant install` | Build and install |
| `ant run` | Build, install and launch |
| `ant clean` | Remove `build/` |

| Ant property | Meaning |
| --- | --- |
| `sdk.dir` | SDK location (default `ANDROID_HOME`, or `local.properties`) |
| `adb.device` | Device serial; without it only a USB device is used |
| `offline` | `true` stops Ivy downloads |
| `zipalign.page` | Overrides the automatic page-alignment option |

| `project.properties` key | Meaning |
| --- | --- |
| `target` | Compile platform, such as `android-34` |
| `min.sdk`, `target.sdk` | Override the manifest values |
| `build.tools` | Fixed Build-Tools version |
| `android.library` | `true` for a library project |
| `android.library.reference.N` | Relative path of a library project |

The debug keystore is created at `%USERPROFILE%\.adtnext\debug.keystore`.

To rebuild the plugin:

```
ant -f build-plugin.xml -Declipse.home=C:\eclipse -Divy.jar=C:\ivy\ivy-2.5.x.jar
```

## Troubleshooting

Start with the **ADT Next** Console, which shows the full build output.

| Problem | What to do |
| --- | --- |
| Preferences cannot be applied | Point each field to the root folder; read the message at the top of the page |
| AndroidX types unresolved in the editor | Run Sync, then check `build/adtnext/classpath.txt` lists the library |
| `Unhandled exception type IOException` after moving to a newer compile SDK | From API 33, `MediaMetadataRetriever.release()` declares it; wrap it in `try` / `catch (Exception e)` or compile with API 32 |
| Phone not detected over USB | Check the data cable, USB debugging, driver and on-phone prompt |
| QR pairing times out | Allow `adb` in the firewall, or pair with the code |
| Install fails with `UPDATE_INCOMPATIBLE` | Uninstall the old app first; its data is lost |
| Ivy cannot find a library offline | Sync once while online |

## Version history and feature list

ADT Next grew from a command-line build engine into a full Eclipse plugin. Newest first:

| Version | Added or fixed |
| --- | --- |
| 0.6 | Wi-Fi devices: QR pairing, code pairing, USB to Wi-Fi, automatic reconnect |
| 0.5 | AndroidX and AAR types resolved in the editor; library projects with their own `ivy.xml`; New Android XML File wizard; Target SDK in the new project wizard |
| 0.4 | SDK Manager; Properties > Android page; compile platform choice in the wizard; SDK version limits removed |
| 0.3 | JAR and AAR libraries; Apache Ivy with offline mode; manifest merging; old ADT projects without conversion; library projects; layout preview; Logcat |
| 0.2.1 | Fixed Preferences values that could not be applied; path checks with clear messages |
| 0.2 | First Eclipse plugin: new project wizard, project conversion, Run / Build / Clean, resource builder with error markers, Android classpath, preferences |
| M0 | Ant build engine from the command line: resources, compile, DEX, align, sign, install, launch; SDK setup script; HelloWorld sample |

A separate sample app, PocketNotes (Java, XML, SQLite), was made to try the plugin.

## Limitations and testing status

Version 0.6 has been tested only on Linux with stand-in Android tools, not yet on Windows or a real phone.

**Not available yet:** release builds, breakpoint debugger, NDK builds, data binding, view binding and annotation processors. The manifest merger is ADT Next's own and simpler than Google's.

| Area | How it was tested |
| --- | --- |
| Build engine | API 23 `android.jar`, `dx` in place of `d8` |
| Plugin | Eclipse 4.26 libraries under a virtual display; selected dialogs checked by screenshot |
| AndroidX and AAR | Stand-in libraries with a similar dependency chain |
| SDK Manager | Stand-in `sdkmanager` |
| Wi-Fi debugging | Stand-in `adb`; generated QR codes read back with a QR reader |

**Still to verify:** Windows 10 and 11, Eclipse 2024-06, menus and Logcat in daily use, online downloads, real AndroidX and `appcompat_v7`, newer platforms, real `d8`, `zipalign -P 16`, `setup-sdk.bat`, and a physical device.

**Third-party component:** Apache Ivy 2.5.0, Apache License 2.0.
