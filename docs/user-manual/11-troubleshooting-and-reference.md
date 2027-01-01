# Chapter 11: Troubleshooting and Reference

Use this chapter when something does not look or behave as expected. Problems are organized by **what you see on screen**, followed by a glossary, icon key, FAQ, and a safe bug-report template.

---

## Troubleshooting by symptom

### Sign-in and access problems

| What you see | Likely cause | What to try |
| --- | --- | --- |
| **Sign in** button stays grayed out | Email, Password, or a full 4-digit PIN is missing | Check that all three fields are filled and the PIN has exactly 4 digits. |
| **Connection stopped:** `Check the email format.` | Missing `@` or invalid character in Email | Tap **Return** and correct your email address. |
| **Connection stopped:** `Access refused. Do not retry.` or `Account verification stopped. Do not retry.` | Wrong password/PIN, locked PIN, or Genesis account check required | **Stop retrying in OpenGenesis.** Sign in to the official Genesis app or website to verify your account and PIN first. |
| **Connection stopped:** `Rate limited. Stop testing.` | Too many recent requests to Genesis | Wait several minutes before trying once more. |
| **Use Biometrics** checkbox is missing on **Sign in** | Phone runs Android 8–10, or has no screen lock set | Set a PIN, pattern, or password in **Phone settings → Security** (requires Android 11+ for saved credentials). |
| Schedules, Trip Boost, `+10m` extend, or Walk-Away say they require a saved login | You left **Use Biometrics** unchecked when signing in (**Save Login** only saves your email) | Sign out (**Settings → Sign out**), then sign back in with **Use Biometrics** checked. |
| Only two cars named **Silver** and **Black** appear | You installed the **offline demo** (`org.opengenesis.app`) instead of the connected app | Install the connected **Open Genesis** APK (`org.opengenesis.owner`) once published. |

### Unavailable, hidden, or disabled controls

If you see only a VIN, open **My Garage → Configure**. If you cannot continue after choosing the year, check for a powertrain list. To restore a hidden control, review **Edit vehicle → Features & equipment** and save. If the service does not support the command, the control stays unavailable.

| What you see | Likely cause | What to try |
| --- | --- | --- |
| Heated seats do not appear in **Cabin Climate** | Your vehicle is a Gen 2 EV (such as a 2025 Electrified GV70) or its enrollment does not advertise remote seat heating | This is intentional — Genesis rejects remote seat-heat commands on those vehicles. Changing silhouette or paint will not enable it. |
| **Unlock** button is disabled or says strong biometric required | Phone is Android 8–10, locked, or has no enrolled strong biometric (fingerprint / Class 3 face) | On Android 11+, enroll a fingerprint or Class 3 face in **Phone settings**. A phone PIN alone cannot approve door unlock. |
| **Charging** screen does not open (range bar opens **Fuel & Efficiency**) | Your vehicle is a gasoline (ICE) model or enrollment does not report EV charging | Gas models use **Fuel & Efficiency** instead of Charging. |
| **Start Charging** says `Charge limit reached` or `Plug in to charge` | Battery is already at/above your active AC/DC target, or car reports unplugged | Raise your AC/DC limit (or enable **Trip Boost · 100%**), or check that the charge cable is securely latched and tap **Live sync**. |
| A command button (**Lock**, **Start**, etc.) stays grayed out after tapping once | Safety lock prevents double-sending while outcome is confirmed or unknown | Wait for confirmation or run **Live sync** on **Home**; the button re-enables once the opposite vehicle state is observed. |

### Stale reports and interrupted commands

| What you see | Likely cause | What to try |
| --- | --- | --- |
| Old door lock or battery reading (`5h · Cached`) | App loaded Genesis's cached cloud status to save 12V battery | Tap the **Live sync** icon in the top-right corner of **Home**. |
| `Vehicle didn't wake in time (HTTP 502/504)` or `Vehicle status timed out.` | Weak cellular signal where the car is parked (e.g., concrete garage) | Wait a moment and tap **Live sync** once more, or check the car directly. |
| `[Action] unconfirmed. Sync live to verify.` or `Outcome unknown. Sync live to verify.` | Polling timed out or dropped before Genesis returned a final result | **Never assume it failed or succeeded.** Tap **Live sync** or inspect the car physically before sending another command. |
| Red/accent **Diagnostic card** (`HTTP 400 / 500 / Code ...`) | Genesis or the car rejected the command | Read the plain explanation on the card (check closed doors/hood/tailgate, ignition off, Park gear), tap **Clear**, fix the issue, and retry. |
| Climate `+10m` extension never started a second 10-minute run | Car was already started/driven, EV battery was below 20%, phone had no internet, or Genesis rejected continuation | Check **Home** with **Live sync**. Extensions are a separate request and abort automatically when driving or below 20% SoC. |

### Schedules, reminders, and widgets

| What you see | Likely cause | What to try |
| --- | --- | --- |
| `Pre-Warm skipped — Scheduled start window expired.` | Android Doze/battery optimization delayed the alarm by more than 15 minutes | Open **Phone settings → Apps → Open Genesis → App battery usage** and set to **Unrestricted**. |
| Walk-Away reminders never fire when leaving the car | Missing Bluetooth permission, wrong car Bluetooth selected, 12V Auto-pause active, or no saved login | Open **Settings → Notifications & Guards**, verify **Paired car Bluetooth** matches your car, grant **Nearby devices** permission, and check 12V battery `%`. |
| Widget shows `Assign vehicle` | Vehicle was removed from Garage or you signed out | Sign in to OpenGenesis, then rebind the widget under **My Garage → … → Assign widgets** (or remove and re-add the widget). |
| Widget button does nothing or shows toast about Android 11 / strong biometric | Phone is locked, lacks strong biometric, or is Android 8–10 | Unlock your phone and enroll a strong biometric in **Phone settings** (Android 11+ required). |
| Widget numbers look outdated | Widgets do not poll in the background (`updatePeriodMillis="0"`) | Open OpenGenesis and tap **Live sync** on **Home**; widgets update immediately afterward. |

### Installation errors

| What you see | Likely cause | What to try |
| --- | --- | --- |
| Android says **"App not installed"** | Conflicting signing key from an older preview/self-built APK, low storage, or 32-bit/Android <8 device | Follow the uninstall-and-migrate checklist in [Chapter 1](01-getting-started.md#upgrading-from-an-earlier-version), confirm 64-bit Android 8.0+, and verify the APK SHA-256. |
| **"Client unavailable."** on first launch | On-device Python/TLS startup check failed | Re-verify the APK checksum and install the official build matching your phone's 64-bit architecture (`arm64-v8a` or `x86_64`). |

---

## Glossary

| Term | Plain-language meaning |
| --- | --- |
| **AC / DC charging** | **AC** is everyday home or Level 2 charging (slower, gentler on battery). **DC** is high-speed public fast charging. EVs keep separate target percentages for each. |
| **APK** | Android Package — the installer file used to install Android apps directly from GitHub Releases. |
| **Cached report** | The most recent vehicle status already stored on Genesis servers. Fast and uses **0 vehicle wakes**, but may be older. |
| **Live sync** | Asks Genesis to wake your car's cellular modem and report its current state right now. Uses a small amount of 12V battery. |
| **Observation time** | The time your **car** actually recorded a status report (shown as `Now`, `14m`, `3h`, etc. under the vehicle name). |
| **Perimeter snake** | The moving accent highlight tracing the border of an action button while a remote command is in flight. |
| **Strong biometric** | Android Class 3 biometric hardware (typically fingerprint or secure 3D face unlock). Stronger than a phone PIN or basic 2D face unlock. |
| **SHA-256** | A 64-character digital fingerprint of a file used to confirm your downloaded APK matches the official release bit for bit. |
| **SoC (State of Charge)** | Your EV traction battery percentage (`0%–100%`). |
| **SVM (Surround View Monitor)** | Your vehicle's 360° exterior camera system (where equipped and enrolled). |
| **TPMS** | Tire Pressure Monitoring System — reports individual tire pressures or low-pressure warning lamps. |

---

## Icon key

| Icon / Cue | Where it appears | Meaning |
| --- | --- | --- |
| **Circular arrows** (`↻`) | Top-right of **Home** & **Vehicle Status** | **Live sync** — wakes the vehicle for a fresh status report (spins while syncing). |
| **Gear** (`⚙`) | Top-right of **Home** | Opens **Settings**. |
| **Down chevron** (`⌄`) next to car name | Top-left of **Home** | Opens **MY GARAGE** vehicle switcher dropdown. |
| **Twin parallel lines** | **Home**, **Charging**, **Fuel & Efficiency**, **Widgets** | Battery or fuel level (and AC limit tick on EVs). Animates right when charging, left when draining. |
| **Breathing dot + text** | Below car silhouette on **Home** & **Surround View** | Active vehicle caution (e.g., low tire, open window, open door). Tap to inspect **Vehicle Status**. |
| **Moving button border** | Any in-flight command tile | Command is pending confirmation from Genesis / vehicle. |
| **Spinning fan** | **Home** & **Cabin Climate** | Cabin climate is confirmed active (or starting). |
| **Lock / Open lock** | **Home Controls** & **Widgets** | Lock doors / Unlock doors. |
| **Headlight beams / Horn** | **Home Controls** & **Vehicle Status** | **Flash Lights** (silent) / **Horn & Lights** (audible, confirms first). |
| **Lightning bolt** (`⚡`) | **Home**, **Charging**, **Home Controls** | EV charging active, Trip Boost, or Charge shortcut. |
| **Clock** (`🕒`) | **Pre-Warm** row & delayed presets | Scheduled pre-warm or delayed preset timer. |
| **3-bar signal + 3D arrow** | **Vehicle Status → LOCATION** | Phone GPS + vehicle report freshness (`3` = high, `2` = approx `~`, `1` = low `Est.`) and direction to your car. |
| **Camera (`360°`)** | **Vehicle Status → Surround View** | Opens 360° exterior camera viewer. |
| **Grip dots (`⋮⋮`)** | **Presets** library | Drag handle to pin a preset into Home slots 1–4. |

---

## Frequently asked questions

**Why does my app screen look different from promotional images online?**
The gallery shows sample vehicles. Your account, model and service plan determine which controls appear.

**Does OpenGenesis use a server or collect my data?**
No. The connected app runs its community adapter directly on your phone and talks directly to the selected US vehicle service over HTTPS. There is no OpenGenesis cloud account, login broker, or analytics tracker.

**Will OpenGenesis drain my car's 12V battery?**
Cached checks (initial open, Walk-Away guards, Evening Plug-In Guard, and **Telemetry → Cached refresh**) read Genesis cloud data and wake the car **zero times**. Only **Live sync**, remote commands, explicit **Locate**, and **Capture New 360°** wake the vehicle. The built-in **12V Auxiliary Battery Guard** can also auto-pause background guards if your 12V battery drops below your chosen threshold (default `65%`).

**Can I use OpenGenesis outside the United States?**
Use a US account with Genesis Connected Services, Hyundai Bluelink or Kia Connect. Hyundai and Kia access is experimental. Changing units does not change regions.

**Does Sign out delete my Efficiency chart history?**
No — **Sign out** clears saved logins, garage entries, schedules, and presets, while preserving local Efficiency history. To erase Efficiency history, tap **Clear efficiency history** inside **Efficiency**, or clear app storage in **Phone settings**.

---

## Reporting a bug safely (fictional example)

> **Never share private information in public issues or chats:** Never include your email, password, PIN, VIN, license plate, home address, GPS coordinates, Surround View photos, real-account screenshots, or raw API responses. For security vulnerabilities, use **GitHub private vulnerability reporting** (`https://github.com/MentallyQuill/OpenGenesis/security/advisories/new`).

### Safe public bug-report example (using fictional details)

```text
App version: OpenGenesis 0.9.0-alpha.2 (build 19)
Phone & Android: Pixel 6, Android 15
Vehicle: US 2025 Electrified GV70 (EV, Gen 2) — fictional example
Region: United States

What happened:
1. Opened Home and confirmed active vehicle and report age ("12m · Cached").
2. Tapped Live sync in the top-right corner.
3. After ~45 seconds, the status line showed:
   "Vehicle didn't wake in time (HTTP 504). Tap sync to retry."
4. Previous cached report stayed on screen; no retry was sent automatically.

Expected behavior:
Wanted to confirm whether HTTP 504 after 45s is expected in a low-signal parking structure.

Sanitization check:
No email, PIN, VIN, coordinates, camera image, or real screenshot attached.
```

---

**Back to start:** [OpenGenesis User Manual Index](../guide.md)
