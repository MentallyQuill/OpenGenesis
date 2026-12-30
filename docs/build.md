# Build your own OpenGenesis APK

An APK is the installer for an Android app. Start with the demo to check your setup. The connected build adds a second module, a pinned adapter and Python dependencies. Neither build requires a vehicle account to compile.

## Set up once

1. Install [Android Studio](https://developer.android.com/studio), JDK 17 and Git. Install the [GitHub CLI](https://cli.github.com/) if cloning from the terminal. Run `gh auth login` if needed.
2. In Android Studio’s SDK Manager, install Android SDK Platform 35. Under SDK Tools, show package details and select Build Tools 34.0.0 and 35.0.0 plus Platform Tools.
3. Run the following commands, or open an existing checkout at the directory containing `settings.gradle`. For a published version, select the corresponding release tag before building.

~~~sh
gh repo clone MentallyQuill/OpenGenesis
cd OpenGenesis
~~~

Open the folder in Android Studio and allow Gradle to sync. Choose JDK 17 for Gradle. For terminal builds set JAVA_HOME to that JDK and ANDROID_HOME to your SDK directory. Verify with `java -version` and `./gradlew --version`. On Windows PowerShell use `.\gradlew.bat` wherever this guide says `./gradlew`. Use the checked-in wrapper. The first build needs internet access.

## Using Codex, Claude Code or Antigravity

Open the checkout as the workspace in Codex or Antigravity, or start Claude Code from its root. Paste this request into the coding assistant.

> Read README.md, docs/build.md and SECURITY.md. Build the offline demo locally using the repository wrapper. Check the JDK and Android SDK first. Run the listed tests and lint. Show the exact commands, failures, absolute APK path and SHA-256. Keep source files and dependency verification unchanged. Do not install, publish, sign with production keys or contact a vehicle.

For connected development append this instruction.

> After the demo passes, build the private owner debug APK too. Verify Python 3.14, the pinned adapter revision and checksums. Run owner tests, lint and the merged manifest check. Stop on a mismatch. Never request account credentials or signing secrets.

Review requests to install tools or fetch dependencies. A successful demo build alone cannot produce the connected app. Check the output filename below before transferring it.

## Offline demo

In Android Studio select the **app** configuration, choose an Android 8+ emulator or test device and press Run. To create a shareable local test file, use the project terminal.

~~~sh
./gradlew :core:test :app:assembleDebug :app:lintDebug
~~~

Find `app/build/outputs/apk/debug/app-debug.apk`. The package ID is `org.opengenesis.app.demo`. No internet permission is expected in this APK.

## Connected owner build

Use a 64-bit ARM device or x86_64 emulator. Install Python 3.14 with pip and verify `python --version` and `python -m pip --version`. The build invokes the executable named `python`. Use an activated virtual environment if your system only provides python3.

From the project root, prepare the adapter once. Skip cloning if the directory already exists. First check for local changes with `git -C .tools/ha-usa status --short` and preserve any edits.

~~~sh
gh repo clone MarcusTaz/ha_kia_hyundai_USA .tools/ha-usa -- --no-checkout
git -C .tools/ha-usa -c core.autocrlf=false checkout --detach 5ace3720a006276732336eb31724bd69b5a35555
./gradlew -Powner :owner:verifyAdapter :owner:assembleDebug :owner:testDebugUnitTest :owner:lintDebug
python tools/check_owner_manifest.py
~~~

Find `owner/build/outputs/apk/debug/owner-debug.apk` with ID `org.opengenesis.owner`. The debug variant deliberately disables debugging. The adapter and Python wheels are verified separately. Gradle offline mode does not stop pip downloads.

For IDE access enable the Gradle project property `owner=true` in your personal Gradle properties, then sync. Remove it after testing to return to the demo-only configuration. The command-line flag above avoids changing global settings.

[Install and verify](install.md) · [Troubleshooting](faq.md) · [Additional Python checks](../SECURITY.md#building-and-reviewing-updates)
