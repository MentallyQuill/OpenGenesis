# Chapter 2: First Sign-In

Use the account that owns or shares the vehicle. You can connect multiple accounts and give each one a nickname.

---

## Before you sign in

Enter credentials only in the verified Android app. Keep passwords, PINs and verification codes private.

- Use the email and password for the selected US service.
- For Genesis or Hyundai, have your four-digit service PIN ready.
- A working mobile data or Wi-Fi connection.
- *(Recommended, Android 11+)* A screen lock and strong biometric (fingerprint or Class 3 face unlock) set up in **Phone settings → Security & privacy → Device unlock**.

---

## Save Login versus Use Biometrics

On the **Sign in** screen, you will see up to two checkboxes below the login fields. They do very different things:

| Checkbox | Default | What it actually saves | Features unlocked |
| --- | --- | --- | --- |
| **Save Login** | Checked | Saves **only your email address** so it is pre-filled next time. Does **not** save your password or PIN. | Faster email typing only. You must re-enter password and any required PIN every time you reopen or switch away from the app. |
| **Use Biometrics** *(Android 11+ with screen lock only)* | Unchecked | Saves your **email, password and any required PIN encrypted in Android Keystore** on your phone. | Biometric/device-lock sign-in on return, **Pre-Warm** timers and calendar schedules, delayed presets, **+10m** / **20 min · Extended** climate, **Trip Boost · 100%**, **Walk-Away** & **Evening Plug-In** guards, and **home-screen widget commands**. |

> **Important:** Leaving **Save Login** checked by itself does **not** save your full login or enable schedules, Trip Boost, climate extensions, or widgets. If you want those features and understand that enabled automation can run while your phone is locked, you must check **Use Biometrics**.

### How saved access is protected

- Credentials are encrypted on your phone with **Android Keystore (AES-256-GCM)** and excluded from Android cloud backups.
- Leaving OpenGenesis or turning off your screen immediately closes the foreground session; reopening requires your fingerprint, face, or device PIN/pattern/password.
- Scheduled automation you explicitly enable (such as a morning Pre-Warm schedule or Trip Boost 6:00 AM reset) can run while your phone is locked.
- Interactive commands from notifications require an unlocked phone. Every **Unlock** doors command and every **widget command** additionally requires a fresh **strong biometric** — a phone PIN alone cannot approve them.

---

## Sign in with your connected service

1. Choose **Genesis Connected Services**, **Hyundai Bluelink** or **Kia Connect**. To add an account from Home, tap the vehicle name, then **Accounts & Services**. Choose the service under **Connect a US account**.
2. Enter **Email** and **Password**. Enter your **4-digit PIN** if the field appears.
3. Choose **Save Login** for email convenience. Use **Use Biometrics** on a compatible phone if you want encrypted access for timers, schedules or widgets.
4. Tap **Sign in**. If **Verify Kia Connect** opens, choose a delivery method and enter the one-time code. If verification fails, check the account in the manufacturer's app before retrying.

Look for your enrolled vehicles in **My Garage**. A previously selected vehicle may open directly.

**If sign-in did not work:** OpenGenesis stops immediately on error and displays **Connection stopped** with a plain explanation and a **Return** button. **Do not retry repeatedly** if you see an authentication or PIN refusal — repeated failed attempts can lock your service account.

| Message on **Connection stopped** | What it means | What to do |
| --- | --- | --- |
| `Check the email format.` | The email address is missing `@` or has an invalid character (checked locally before contacting Genesis). | Tap **Return** and fix the email spelling. |
| `Incomplete credentials.` | Password is empty or PIN is not 4 digits. | Tap **Return** and re-enter both fields. |
| `Network unavailable. No automatic retry.` | Your phone could not reach the internet or the request timed out. | Check Wi-Fi or mobile signal, tap **Return**, and try once when connected. |
| `Access refused. Do not retry.` or `Account verification stopped. Do not retry.` | The service refused your email, password, or PIN, or your PIN is locked. | **Stop trying in OpenGenesis.** Verify your login and PIN in the official vehicle service app or website first. |
| `Rate limited. Stop testing.` | The service temporarily limited requests from your account. | Wait several minutes before trying again. |
| `No active vehicles found.` | Your account signed in, but the service returned no active enrolled vehicles. | Check your enrollment status in your connected service account. |

---

## Choosing your vehicle

Compare the last four digits of the vehicle identification number (VIN) against the car or its registration. Use the account name and mileage to distinguish entries. Do not guess based on the order of the list.

1. Under **Awaiting setup**, tap **Configure** for the matching VIN.
2. Choose the make, model, year and powertrain. Review equipment and appearance, then tap **Save vehicle**. See [Set up a vehicle](08-garage-and-personalization.md#set-up-a-vehicle).
3. Open the saved vehicle and check the name before refreshing or sending a command.

**Skip for now** leaves the VIN available for later. Choose **Open vehicle** if offered. To find a missing vehicle, use **Refresh enrolled vehicles** or **Accounts & Services → Refresh / reconnect**.
---

## Understanding Android permissions

OpenGenesis does **not** demand all permissions up front on first launch. Instead, Android asks for each optional permission only when you turn on or use a feature that needs it.

| Android permission | When OpenGenesis asks | What it enables | What still works if you decline |
| --- | --- | --- | --- |
| **Notifications** *(Android 13+)* | Starting or extending climate, enabling Trip Boost, saving a schedule, or arming a delayed timer | Walk-away alerts, schedule/timer alerts, Trip Boost reset notices, and passive 12V/TPMS/fluids alerts | All dashboard controls, live sync, schedules, and Trip Boost still work — you just won't receive notification alerts. |
| **Location** *(Precise / Approximate)* | Unlocking the **LOCATION** card in **Vehicle Status**, or tapping **Settings → Live GPS Compass** | Live walking distance and the 3D pointing compass arrow using your phone's GPS and heading | You can still authenticate to reveal your car's coordinates and tap again to open its pin in your Maps app. |
| **Nearby devices / Bluetooth** *(Android 12+)* | Turning on Walk-Away alerts in **Notifications & Guards** or opening **Paired car Bluetooth** | Detecting when your phone disconnects from your car's Bluetooth to trigger Walk-Away checks | All dashboard controls, remote-unlock door reminders, Evening Plug-In Guard, and passive 12V/TPMS/fluids checks still work. |

You can review or change any Android permission at any time in **Phone settings → Apps → Open Genesis → Permissions**.

---

## Running your first live refresh

When **Home** opens for the first time after sign-in, it displays the last **Cached** report held by Genesis Connected Services. Check the subtitle under your vehicle name at the top-left: it shows the report age and `Cached` (for example, `2h · Cached`).

1. Compare the vehicle name, battery or fuel reading, and door status (`Locked` or `Unlocked`) with what you know about your car.
2. Tap the **Live sync** icon (two curved arrows) in the top-right corner of **Home**.
3. Wait while the status line beneath the car shows **Syncing live…** (waking a parked vehicle can take 15–45 seconds).
4. Check the subtitle beneath the vehicle name at top-left.

**How to tell it worked:** The subtitle updates to **`Now · Live`** (or a fresh minute count with `Live`), and your range, battery/fuel percentage, and lock status reflect the vehicle's current reading.

**If it did not work:** If the car is parked in an underground garage or weak-signal area, you may see `Vehicle didn't wake in time (HTTP 502/504). Tap sync to retry.` or `Vehicle status timed out.`. Your previous cached report stays on screen safely — wait until the car has cellular signal and tap **Live sync** again.

---

## Unlocking when you return

Whenever you switch to another app, press Home, or lock your phone, OpenGenesis closes the active foreground session to protect your vehicle.

- **If you enabled Use Biometrics:** Reopening OpenGenesis shows the biometric lock screen with a round fingerprint button. Tap it and verify with your fingerprint, face, or device PIN/pattern/password to sign back in automatically.
- **If you did not enable Use Biometrics:** Reopening OpenGenesis returns you to the **Sign in** screen (with your email pre-filled if **Save Login** was checked).

> **Caution about "Sign out" on the lock screen:** Tapping **Sign out** at the bottom of the biometric lock screen does **not** just switch to typing a password — it opens **Sign out of all vehicles?**, which deletes all saved logins, local vehicles, schedules, and presets on your phone. Cancel the dialog if you did not mean to clear your garage.

---

**Next:** [Chapter 3: Home and Everyday Controls](03-home-and-everyday-controls.md)
