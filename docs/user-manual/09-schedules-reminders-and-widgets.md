# Chapter 9: Schedules, Reminders, and Widgets

OpenGenesis can pre-warm your cabin automatically on a timer or calendar schedule, warn you if you left your car unlocked or unplugged, and display your vehicle's status and quick actions on your Android home screen.

> **Important distinction — Reminders vs. Remote Commands:**
> - **Reminders (Notifications & Guards)** check Genesis's **cached** status in the background (0 vehicle wakes) and show a phone notification. They do **not** lock, unlock, or start your car automatically. The only exception is if you unlock your phone and explicitly tap **Lock Now** on a Walk-Away notification.
> - **Operations that send commands to your car automatically** are **Pre-Warm** timers, **Pre-Warm** weekly schedules, **+10m / 20 min · Extended** climate continuations, and **Trip Boost**'s 6:00 AM AC limit restore. Only features you explicitly turn on can run while your phone is locked.

---

## Requirements for background automation and widgets

Before setting up schedules, guards, or widgets, verify these requirements:

1. **Saved login (**Use Biometrics**):** Required on **Android 11 or newer** with a secure screen lock. Without a saved login, **Pre-Warm**, **Walk-Away**, **Evening Plug-In**, and **widget commands** stay unavailable.
2. **Android Notifications permission:** Allow notifications for **Open Genesis** in **Phone settings → Apps → Open Genesis → Notifications** so you see reminders and schedule results.
3. **Android Battery optimization (Unrestricted):** Android's Doze mode can delay background alarms and jobs. If a **Pre-Warm** timer or schedule is delayed by more than **15 minutes**, OpenGenesis skips it safely (`Pre-Warm skipped — Scheduled start window expired.`). In **Phone settings → Apps → Open Genesis → App battery usage**, choose **Unrestricted** if you rely on timed starts.
4. **Bluetooth permission (`Nearby devices`, Android 12+):** Required for automatic **Walk-Away** detection when your phone disconnects from your car's Bluetooth.
5. **Strong biometrics:** Required for every **widget command** (a phone PIN alone cannot approve widget actions).

---

## Setting up Pre-Warm timers and weekly schedules

Check the active vehicle on **Home** before opening **Pre-Warm**. Use [Cabin Climate](04-climate.md#start-climate-later) for a one-time start with the current comfort settings, a [delayed preset](04-climate.md#creating-editing-and-pinning-presets) for a reusable wait, or a schedule for specific days and times. Check for an existing timer before arming another for the same car.

**Starting screen:** **Home** → tap the **Pre-Warm** row at the bottom (shows **`Pre-Warm · Off`** or your next upcoming start).

### One-time countdown timer (`Timer` tab)

1. Tap **Timer** on the segmented bar at the top of **Pre-Warm**.
2. Choose how many minutes from now climate should start: **10m**, **15m**, **20m**, **30m**, **45m**, or **60m**. Look at the clock time shown underneath the big number to verify the exact local start time.
3. Select which saved **Climate Preset** to run.
4. Tap **Start · [X]m**.

**How to tell it worked:** The button changes to **Cancel timer**, and **Home** displays **`Timer · In Xm · [Preset]`** in the Pre-Warm row.

**To cancel a timer:** Open **Pre-Warm → Timer** and tap **Cancel timer** (or, if armed from a delayed preset card on **Home**, tap **`×`** on that preset card).

> **Remember:** A `20m` timer means climate will attempt to **start** 20 minutes from now — not that it will run for 20 minutes. Runtime (`10 min` vs `20 min · Extended`) comes from the preset you selected.

### Choosing a start time and repeat pattern

1. Open **Pre-Warm → Schedule** and tap **+**.
2. Scroll the hour, minute and AM/PM wheels to the local start time.
3. Under **Repeat**, tap or drag across days to select them. Use **Undo** to reverse a stroke or **Clear** to start over.
   - **Weekly** repeats the same weekdays every week.
   - For alternating weeks, check the labels for this week and next week. Select each row separately. The cycle continues across month boundaries.
   - **Monthly** can follow weekdays by week or specific dates. Week one starts on the first Sunday. Short months skip missing dates. Choose **Last day of the month** for a run every month, even in February.
   - For a single start, choose **Run once at the selected time**.
4. Use the month arrows to check upcoming runs. Tap or drag across calendar dates to add or skip individual starts. For example, set Monday through Friday, then skip a holiday without changing the weekly pattern.
5. Select which **Climate Preset** to run.
6. Tap **Save**.

**How to tell it worked:** Your new schedule appears on **Pre-Warm → Schedule** with its toggle switch turned on, and **Home** updates the Pre-Warm row with the next scheduled start (for example, `Weekdays 7:15 AM · Heat-Up`).

Schedules show the next start first, with paused entries last. Check the next run after changing a pattern.

### Editing, disabling, or deleting a schedule

- **Disable / re-enable:** On **Pre-Warm → Schedule**, flip the toggle switch on the right side of the schedule row.
- **Edit:** Tap the time/days area of the schedule row, make changes, and tap **Save**.
- **Delete:** Tap the schedule row to open **Schedule**, then tap the **trash icon** in the top-right corner.

### What happens after a phone restart or travel across time zones

OpenGenesis listens for Android boot (`BOOT_COMPLETED`), clock changes (`TIME_SET`), and time-zone changes (`TIMEZONE_CHANGED`) and automatically re-arms your enabled schedules and timers in your phone's **current local time zone** and refreshes widgets. After traveling to a new time zone or rebooting, open **Pre-Warm** once to verify your next scheduled time looks right.

---

## Configuring Reminders and Guards

**Starting screen:** **Home → Settings → Notifications & Guards**.

![Set a one-time delay for climate. Choose which alerts appear.](../media/0.8.1/timer.jpg)
*Set a one-time delay for climate. Choose which alerts appear. Sample data.*

All Walk-Away and Evening Plug-In guards read **cached** vehicle status only (0 vehicle wakes). Tap **Reset** in the top-right corner anytime to restore default alert settings.

### 1. Security & Walk-Away

- **Doors left unlocked** *(on by default when saved login is enabled)*: Checks cached status after your phone disconnects from car Bluetooth (or after you remotely **Unlock** in OpenGenesis).
  - Choose **Reminder interval** (`10m`, `20m`, `30m`, `60m`) and **Notify once** or **Repeat · up to 3×**.
  - When unlocked doors are detected, the notification offers **Lock Now** (requires an unlocked phone; sends a Lock command) and **Ignore** (stops further repeats for this parking session).
  - Reconnecting to your car's Bluetooth or locking the doors cancels pending checks automatically.
- **Windows & openings left open** *(on by default)*: Alerts if windows, tailgate, hood, or ajar doors remain open after leaving.
  - Set its own **Reminder interval** (`10m`–`60m`) and **Notify once** / **Repeat · up to 3×**.
  - Filter with **Windows open** (`Incl. vented`) and **Tailgate & hood** (`Incl. ajar doors`).
- **Paired car Bluetooth:** Shown when any Walk-Away alert is enabled. Defaults to **Auto-match Genesis vehicle** (only auto-matches when you have 1 vehicle in Garage). With multiple vehicles — or if your car's Bluetooth has a custom name — tap **Paired car Bluetooth**, allow **Nearby devices** if prompted, and pick your car's exact Bluetooth entry.
- **Low battery on park / Low fuel on park** *(off by default)*: Sends one reminder after you walk away if the car is parked below **20%**.

> **Important:** A Walk-Away reminder is based on a cached report and Bluetooth disconnect. Silence from a reminder never proves your vehicle is locked or closed.

### 2. Evening Plug-In *(EV only)*

- **Evening Plug-In Guard** *(off by default)*: Runs one daily cached check at your chosen **Check time** (`5:00 PM` to `11:30 PM` in 15-minute steps).
- Set **Alert threshold** (`Below 20%` through `Below 90%` in 5% steps, or slide all the way right to **`Any unplugged`**).
- Notifies **`Plug in reminder · X%`** if the car is unplugged and below your threshold.

### 3. Climate & Schedules

- **Schedule & timer alerts** *(on by default)*: Notifies you when a Pre-Warm timer or calendar schedule confirms, submits, fails, or is skipped.

### 4. Vehicle Health *(passive — checked during existing syncs and guards; 0 extra wakes)*

- **12V Auxiliary Battery Guard** *(on by default)*: Alerts (at most once every 12 hours) if 12V battery drops below your **Alert below** slider (`50%`–`75%`, default `65%`).
  - **Auto-pause background guards** *(on by default)*: Automatically pauses Walk-Away and Evening Plug-In checks while your 12V battery is below the threshold to protect the 12V battery.
- **Tire pressure warning** *(on by default)*: Alerts (24-hour cooldown) when a report flags a TPMS warning lamp.
- **Key fob & fluids low** *(off by default)*: Alerts (24-hour cooldown) for low washer fluid, brake fluid warning, or low smart-key battery.

### 5. Widgets

- **Widget confirmations** *(off by default)*: Posts a confirmation notification after widget **Lock** or **Climate** commands succeed.

---

## Adding and using home-screen widgets

OpenGenesis provides three dark-surface Android home-screen widgets:

| Widget name in Android picker | Size | What it displays | Action buttons |
| --- | --- | --- | --- |
| **Open Genesis · 4×2** | 4×2 | Vehicle name, range, `%`, lock/climate/charging line, twin bars, vehicle silhouette | **Lock**, **Climate** (`Stop` when on), **Warm-up** |
| **Open Genesis · 2×2** | 2×2 | Vehicle name, range, `%`, twin bars, vehicle silhouette | **Lock**, **Climate** |
| **Open Genesis · 2×1** | 2×1 | Vehicle name, range, twin bars, `% · Locked/Open` | **Lock**, **Climate** |

> **Security design:** Widgets intentionally do **not** include an **Unlock** button. Every widget command requires an unlocked phone, a saved login (**Use Biometrics**), and a fresh **strong biometric** prompt (fingerprint or Class 3 face) — a phone PIN cannot approve widget commands. Also note that widgets are visible to anyone looking at your unlocked home screen.

### Place a widget and assign its vehicle

**Prerequisites:** Sign in to OpenGenesis at least once first (if you add a widget before signing in, **Widget vehicle** displays `Sign in to OpenGenesis before adding a widget.`).

**Starting point:** Your Android home screen.

1. Press and hold an empty space on your Android home screen.
2. Tap **Widgets**, then find **Open Genesis**.
3. Drag **Open Genesis · 4×2**, **2×2**, or **2×1** onto your home screen.
4. On the **Widget vehicle** screen, choose either a specific car from your Garage or **Follow active vehicle** (automatically tracks whichever car you last opened in OpenGenesis).
5. *(Recommended safety test)* Tap **Lock** on the new widget, verify the biometric prompt shows the **correct vehicle name**, and tap **Cancel** on the prompt to confirm the binding without sending a command.

![Choose a vehicle for each widget or follow the active vehicle.](../media/0.8.1/widgets.jpg)
*Choose a vehicle for each widget or follow the active vehicle. Sample data.*

### Changing a widget's vehicle assignment later

- From **Home**, tap the vehicle name. Open **… → Assign widgets** on the desired car, choose the widget and select **Pin here** or **Follow active vehicle**.
- **From your Android launcher:** Long-press the widget and tap its reconfigure / edit icon (on launchers that support reconfigurable widgets).

### Which preset does the widget Climate / Warm-up button use?

Tapping **Warm-up** on the 4×2 widget (or tapping **Climate** when climate is off on any widget) runs the **first preset** in your vehicle's **ALL PRESETS** list (by default, **Heat-Up**). Tapping **Climate** / **Stop** while climate is already active stops cabin climate.

### Understanding stale widget readings and reboot recovery

- Widgets do **not** poll your car on a background timer (this saves 12V battery and prevents unintended API traffic). They update whenever you refresh in OpenGenesis, run a widget or background action, change units/garage settings, or restart your phone.
- If a report omits a field (for example, missing lock or climate flag), OpenGenesis preserves the widget's previous reading for that field rather than wiping it out.
- Because widgets do not show an observation timestamp, **open OpenGenesis and check the report age (or run Live sync)** whenever you need to be certain of your vehicle's current state.
- If you remove a vehicle from Garage or sign out, its widget displays **`Assign vehicle`** until you sign back in and rebind it.

---

**Next:** [Chapter 10: Updates, Account, and Privacy](10-updates-account-and-privacy.md)
