# Chapter 1: Getting Started

Welcome to the **OpenGenesis User Manual**. This chapter explains what OpenGenesis does, what you need before you begin, and how to install or upgrade the app safely on your Android phone.

---

## What OpenGenesis does

OpenGenesis lets you check a vehicle and send supported commands from an Android phone. It connects to US Genesis Connected Services, Hyundai Bluelink or Kia Connect. Hyundai and Kia access is experimental.

With OpenGenesis, you can:

- Check your remaining range, battery or fuel level, and whether the doors are locked.
- Start, stop, schedule, or extend cabin climate from your phone.
- View and change AC and DC charging limits or use a one-time 100% Trip Boost on eligible electric vehicles.
- Track real-world driving efficiency over time using your car's odometer and energy readings.
- Check tire pressures, open windows or doors, 12V battery level, vehicle location, and Surround View cameras where supported.
- Manage more than one vehicle, customize your dashboard, set walk-away or plug-in reminders, and add Android home-screen widgets.

### Independent, direct connection

OpenGenesis is an **independent open-source project**. It is not made, endorsed, or supported by Genesis Motor America or Hyundai Motor Group.

Your phone contacts the connected service for the account you choose. OpenGenesis has no separate login server.

### Connected app versus offline demo

OpenGenesis has two separate Android builds:

- **Connected app** (`org.opengenesis.owner`) appears as **Open Genesis**. This manual covers that app.
- **Offline demo (`org.opengenesis.app`)** — A separate practice build with two simulated vehicles (`Silver` and `Black`) and no internet permission. Signing in to the offline demo cannot connect to a real car.

---

## What you need before installing

### Account and region

- A US account with an enrolled vehicle and active remote services. Use **Genesis Connected Services**, **Hyundai Bluelink** or **Kia Connect**.
- Have your email and password ready. Genesis and Hyundai also ask for a four-digit service PIN. Kia may send a one-time verification code.
- **Region:** Only **United States** accounts are supported. Accounts in Canada, Europe, Korea, or other regions are untested and unsupported.

### Supported vehicles

Check that you can see your vehicle in the manufacturer's app. A model in the artwork catalog does not guarantee remote access. Your account, subscription and vehicle determine which commands can run. The equipment you select in **My Garage** can hide controls you do not use.

If you only want to see the interface, choose **Explore vehicles** in the account area. Preview vehicles cannot send commands.
- **Older 2017–2019 vehicles:** Some models lost connected services after the US 3G cellular shutdown and cannot be controlled remotely.

### Android phone requirements

| Requirement | Minimum | Recommended |
| --- | --- | --- |
| Android version | **Android 8.0** (API 26) | **Android 11 or newer** (API 30+) |
| Phone processor | **64-bit** (`ARM64` or `x86_64`) | Modern 64-bit Android phone |
| Screen lock | Any | PIN, pattern, or password + **strong biometrics** (fingerprint or Class 3 face unlock) |

> **Important limitations on Android 8, 9, and 10:** On phones running Android 10 or older — or on any phone without a secure screen lock — you must type your password and any required PIN every time you open the app. Remote door **Unlock**, **Location**, **Surround View**, **Pre-Warm** schedules, delayed presets, climate **+10m** extensions, **Trip Boost**, background reminders, and home-screen **widget commands** require **Android 11 or newer** with a secure screen lock (and **strong biometrics** for door unlock and widget commands).

---

## Downloading and verifying the APK

An **APK** (Android Package) is an installer file for Android apps distributed outside the Google Play Store.

[Open the 0.9.0 Alpha 2 release](https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-alpha.2). This testing version installs over a compatible signed copy. Returning to an older version normally requires uninstalling and erases local data. Download the matching `.sha256` file along with the APK.

**Starting point:** A computer or phone with a web browser.

1. Open the official **OpenGenesis Releases** page at `https://github.com/MentallyQuill/OpenGenesis/releases`.
2. Open the **v0.9.0-alpha.2** release and read the compatibility and upgrade notes.
3. Download the connected APK asset (for example, `OpenGenesis-0.9.0-alpha.2.apk`). Do **not** download a GitHub "Source code" ZIP or TAR file — source archives are not installers.
4. Check the file's **SHA-256 checksum** (a unique digital fingerprint that confirms the file was not corrupted or altered) against the SHA-256 listed on the release page:
   - **Windows (PowerShell):** run `Get-FileHash -Algorithm SHA256 .\OpenGenesis-0.9.0-alpha.2.apk`
   - **macOS (Terminal):** run `shasum -a 256 OpenGenesis-0.9.0-alpha.2.apk`
   - **Linux (Terminal):** run `sha256sum OpenGenesis-0.9.0-alpha.2.apk`
5. Confirm every character of the SHA-256 matches the published release record. If even one character differs, delete the file and do not install it.

**How to tell it worked:** Your downloaded file's SHA-256 matches the official release checksum exactly.

**If it did not work:** Re-download the APK from the official release page over a stable connection. If the hash still does not match, stop and report the issue without installing the file.

---

## Installing OpenGenesis on your phone

> **Security reminder:** Keep Google Play Protect / Android security scanning enabled. Never turn off device protections permanently. Only allow installation from your file manager for this one install, then turn that permission back off.

**Starting point:** The verified `OpenGenesis-0.9.0-alpha.2.apk` file is saved in your phone's **Downloads** folder (transferred by USB from your computer or downloaded directly).

1. Open your phone's **Files** app (or **My Files** on Samsung devices).
2. Open the **Downloads** folder and tap the verified **OpenGenesis** APK file.
3. If Android displays a security prompt saying your file manager is not allowed to install unknown apps, tap **Settings** on the prompt.
4. In **Phone settings**, turn on **Allow from this source** for your file manager, then tap Back.
5. Tap **Install** and wait for Android to finish.
6. Tap **Done** (or **Open**).
7. Immediately restore your phone's protection: open **Phone settings → Apps → Special app access → Install unknown apps**, select your file manager, and turn **Allow from this source** **off**.

**How to tell it worked:** The **Open Genesis** icon appears in your Android app drawer.

**If Android says "App not installed":**

- Check that your phone has free storage space and runs **Android 8.0 or newer** on a **64-bit** processor.
- Check whether an older build signed with a different key is already installed (see [Upgrading from an earlier version](#upgrading-from-an-earlier-version) below).
- See [Chapter 11: Troubleshooting and Reference](11-troubleshooting-and-reference.md#installation-errors) for step-by-step recovery.

---

## Upgrading from an earlier version

Android only lets a new APK update an existing app in place if both builds were signed with the **same signing key** and the new build has a higher build number (`0.9.0-alpha.2` is build `15`).

- **Official 0.8.1 or 0.9.0 Alpha 1** uses the same signing key. Install the newer APK over your existing copy to retain local data. Review vehicle profiles and schedules afterward.
- **Upgrading from an earlier debug or preview build (0.7.3-owner or older) or a self-built APK:** These use a different signing key and **cannot** update in place. You must uninstall the old build first.

> **Warning — Uninstalling erases all local app data:** Uninstalling deletes saved logins, garage nicknames and paint choices, climate presets, schedules, efficiency history, and widget links on this phone. It cannot cancel a command already sent to your car, and it stops scheduled automatic reverts (such as Trip Boost).

Before uninstalling an old build:

1. Open the old app and confirm your car's doors are locked and no command is in progress.
2. If **Trip Boost · 100%** is active, turn it off or verify your AC charge target directly in the car.
3. Write down any custom climate presets and weekly schedule times you want to recreate (never write down passwords or PINs).
4. Disable any active schedules.
5. Open **Settings** inside OpenGenesis and tap **Sign out**, then confirm **Sign out of all vehicles?**.
6. Uninstall the old app from Android, install the verified `0.9.0-alpha.2` APK, sign in again, and recreate your presets, schedules, and widgets.

---

## First launch

**Starting point:** Your Android home screen or app drawer.

1. Tap **Open Genesis** in your app drawer.
2. Wait for startup to finish. Choose your connected service if prompted.
3. Check the service name before entering your credentials. If you already saved access, you may see an unlock prompt or **My Garage** instead.

**If you see "Client unavailable.":** The on-device connection module failed its startup self-check (for example, an incompatible processor or a damaged installation). Uninstall the app, verify your phone is 64-bit Android 8.0+, re-verify the APK checksum, and reinstall.

---

**Next:** [Chapter 2: First Sign-In](02-first-sign-in.md)
