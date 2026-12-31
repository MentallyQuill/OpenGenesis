# Chapter 10: Updates, Account, and Privacy

This chapter explains how update checks work, what data stays on your phone, how **Lock app** differs from **Sign out**, and how to move safely to a new phone without leaving charge limits or credentials behind.

---

## Checking for updates

By default, OpenGenesis checks GitHub for official releases in the afternoon. A dot on the Settings icon indicates an available update. Open **Settings → About OpenGenesis** for release notes and download options. Downloads and installation always require your action.

- **Update notifications** is on by default. Android can show one silent notification per release between 2 PM and 5 PM in your phone's local time zone. Tap it to open the official release page. Dismissing it stops reminders for that version.
- OpenGenesis defers the check while you use the app or run a vehicle command. If the afternoon window passes, it waits until the next afternoon. Android notification permissions and background restrictions can prevent delivery.
- Turn off **Update notifications** to keep just the in-app indicator. Turn off **Automatic update checks** to check manually only. Both settings apply to all vehicles on this phone.

![See the installed version and check GitHub for a newer release.](../media/0.8.1/about.jpg)
*See the installed version and check GitHub for a newer release. Sample data.*

**Starting screen:** **Home → Settings → About OpenGenesis**.

1. Check your installed version under **Version** (for this manual, **`v0.8.1`**) and license (**`Open Source · AGPLv3`**).
2. Tap **Check for Updates**.
3. Wait a few seconds while OpenGenesis queries GitHub's official release feed (`api.github.com/repos/MentallyQuill/OpenGenesis/releases/latest`, 8-second timeout).
4. Read the result:
   - **`Up to date · v0.8.1`** — Either you already have the newest published stable release, **or** no public GitHub Release has been published yet (GitHub HTTP 404 is treated cleanly as up to date). Tap again anytime to recheck.
   - **`Update available`** (with tag badge, summary notes, **Download vX.Y.Z**, and **Recheck**) — A newer stable release is published. Tap **Download vX.Y.Z** to open the official GitHub download link in your browser, then verify the SHA-256 and install it as described in [Chapter 1](01-getting-started.md#downloading-and-verifying-the-apk).
   - **`Couldn't check for updates`**:
     - `Couldn't reach GitHub. Check signal and tap to retry.` — Your phone is offline or the connection timed out.
     - `GitHub rate limit reached. Try again later.` — Too many public GitHub API requests from your network; wait and try later.
     - `GitHub unavailable (HTTP ...). Tap to retry.` — Temporary GitHub outage.
5. You can also tap **View on GitHub** at the bottom of **About** to open the repository in your browser.

---

## What data is stored on your phone and what leaves it

### Network traffic

- **US Genesis Connected Services (`api.telematics.hyundaiusa.com`):** Receives your sign-in, vehicle status requests, and remote commands directly over verified HTTPS (TLS). OpenGenesis never uses an intermediate OpenGenesis server.
- **GitHub (`api.github.com` / `github.com`):** Used for automatic and manual release checks, release notes and downloads. Update checks include the installed version. They do not send vehicle data or account credentials.
- **Your Maps app:** Receives your vehicle's exact latitude and longitude **only** after two authenticated taps on the **LOCATION** card in **Vehicle Status**.
- **No analytics, ads, or crash trackers:** OpenGenesis has zero analytics SDKs and zero background tracking.

### Local storage on your phone

- **Encrypted credentials (`owner_credentials_v2` + Android Keystore AES-256-GCM):** Stored **only** if you check **Use Biometrics** when signing in. Never written in plaintext.
- **Local app data:** Garage nicknames, silhouettes, paint choices, custom image links, Home Controls, climate presets, Pre-Warm schedules/timers, Notification & Guard preferences, last widget snapshot, Appearance theme, Units, and per-vehicle Efficiency samples/overrides/capacity.
- **Surround View photos:** Kept in **RAM only** and wiped when leaving the app or signing out, unless you explicitly tap **Save** (which writes a JPEG to `Pictures/OpenGenesis`).
- **Android protections:** Cloud backup (`allowBackup="false"`) and unencrypted HTTP (`usesCleartextTraffic="false"`) are disabled. On Android 13+, recent-app switcher previews are disabled (`setRecentsScreenshotEnabled(false)`).

---

## Locking, signing out, and moving to a new phone

In **Settings**, two buttons sit side by side: **Lock app** and **Sign out**. Know the difference before tapping!

| Action | Keeps saved logins & schedules? | Keeps Garage & presets? | Keeps Efficiency history & Appearance? | Recalls commands already sent? |
| --- | --- | --- | --- | --- |
| **Lock app** (or switching away / locking phone) | **Yes** | **Yes** | **Yes** | **No** |
| **Sign out** (**Sign out of all vehicles?**) | **No** (deletes all Keystore keys & credentials, cancels all alarms & notifications) | **No** (clears local garage, schedules, presets, widget links) | **Yes** *(Efficiency samples/capacity and Appearance stay on device until cleared explicitly)* | **No** |
| **Remove from Garage** (single vehicle) | **No** (for that vehicle only) | **No** (for that vehicle only) | **No** for Efficiency (wiped for that vehicle); Appearance stays | **No** |
| **Phone settings → Clear storage / Uninstall** | **No** | **No** | **No** (erases everything locally) | **No** |

> **Warning — Before signing out, switching phones, or uninstalling:**
> 1. Confirm your car's doors are locked and no remote command is in flight.
> 2. If **Trip Boost · 100%** is active, turn it off in **Charging** (or verify your AC limit directly in **Settings in the car**). Signing out stops the 6:00 AM automatic revert!
> 3. Note down any custom presets or weekly schedules you want to recreate (never write down your password or PIN).
> 4. Check that you still know your Genesis email, password, and 4-digit PIN.

### Lock the app (keep automation active)

1. Open **Settings**.
2. Tap **Lock app**.
3. OpenGenesis closes your foreground session and returns to the Biometric lock screen (or **Sign in** if credentials are not saved). Enabled schedules and guards remain active.

### Sign out of all vehicles

1. Complete the warning checklist above (especially turning off **Trip Boost**).
2. Open **Settings** and tap **Sign out** (or tap **Sign out** at the bottom of the Biometric lock screen or **Select vehicle** screen).
3. Read the confirmation popup (**`Sign out of all vehicles?`** — *"This removes saved logins, local vehicles, schedules and presets. Pending charge limit resets will stop. Check charge limits directly before continuing."*).
4. Tap **Sign out**.

**How to tell it worked:** OpenGenesis returns to the **Sign in** screen, cancels active notifications, and resets home-screen widgets to **`Assign vehicle`**.

### Safely transferring to a new phone (or selling/recycling your old phone)

1. On your **old phone**, finish or cancel any pending commands and turn off **Trip Boost · 100%** if active.
2. *(Optional)* If you want to wipe Efficiency logs before signing out, open **Efficiency** for each vehicle and tap **Clear efficiency history** → **Clear History**.
3. Tap **Settings → Sign out** → **Sign out**.
4. Remove any **Open Genesis** widgets from your old phone's home screen.
5. Open **Phone settings → Apps → Open Genesis → Storage & cache → Clear storage**, then **Uninstall** the app.
6. Also delete any saved Surround View photos in **`Pictures/OpenGenesis`** if you do not want them on the old phone.
7. On your **new phone**, install the verified `0.8.1` APK ([Chapter 1](01-getting-started.md)), sign in ([Chapter 2](02-first-sign-in.md)), verify your vehicle's live status and charge limits, and recreate your presets, schedules, guards, and widgets.

> **Note:** Signing out or uninstalling OpenGenesis does **not** delete your Genesis Connected Services account, vehicle enrollment, or Maps app location history. Manage those services separately.

---

**Next:** [Chapter 11: Troubleshooting and Reference](11-troubleshooting-and-reference.md)
