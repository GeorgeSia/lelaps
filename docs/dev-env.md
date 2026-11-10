# Developer environment

This machine also hosts an old setup (JDK 8, Android Studio 4.2) for another project. Lelaps uses a separate, isolated setup. Nothing global changes.

## Isolated setup

Folder: `C:\Users\giorg\lelaps-env`

| Part | Path |
|---|---|
| JDK 21 (Temurin) | `jdk-21` |
| Android SDK | `android-sdk` |
| Gradle cache + machine settings | `gradle-home` (`gradle.properties` sets `org.gradle.java.home`) |
| AVDs, adb keys | `android-user` |
| Android Studio (portable) | `android-studio` (own config in `studio-data`) |

Not changed: system `PATH`, `JAVA_HOME`, `~/.gradle`, `~/.android`, `%LOCALAPPDATA%\Android\Sdk`, Android Studio 4.2.

adb for Lelaps uses port 5038, so it does not stop the old adb server (port 5037).

## Use

Bash:

```bash
source /c/Users/giorg/lelaps-env/env.sh
```

PowerShell:

```powershell
. C:\Users\giorg\lelaps-env\env.ps1
```

Then use `./gradlew`, `adb`, `emulator`, `sdkmanager`. The env lasts only for that shell window.

Android Studio: run `C:\Users\giorg\lelaps-env\studio.cmd`.

## Note: Avast HTTPS scanning

Avast scans HTTPS traffic with its own certificate. Java does not trust it. The env sets `-Djavax.net.ssl.trustStoreType=Windows-ROOT` for this JDK only, so Java uses the Windows certificate store.

## Emulators

| Name | API | Use |
|---|---|---|
| `lelaps_api29` | 29 (Android 10) | Lowest supported version |
| `lelaps_api36` | 36 | Target version |

Start: `emulator -avd lelaps_api36`
